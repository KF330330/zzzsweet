"""官网第一方埋点上报路由（公开、无鉴权）

官网 JS 通过 navigator.sendBeacon 上报（body 为 JSON 字符串、Content-Type 是
text/plain 的"简单请求"，不触发 CORS 预检），因此这里手动解析 body 而不用
Pydantic body 模型。响应恒为 204（beacon 不读响应，不向外泄露过滤结果）。
"""
import json
import time as time_mod
import logging

from fastapi import APIRouter, Request, Response, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.services.website_tracking import WebsiteTrackingService, ALLOWED_EVENTS, is_bot

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/track", tags=["官网统计"])

# 进程内简易限流：每 IP 每分钟最多 120 条（与 password 路由的进程内计数风格一致）
_RATE_WINDOW_SECONDS = 60
_RATE_MAX_PER_WINDOW = 120
_rate: dict[str, tuple[float, int]] = {}


def _rate_limited(ip: str) -> bool:
    now = time_mod.monotonic()
    window_start, count = _rate.get(ip, (now, 0))
    if now - window_start >= _RATE_WINDOW_SECONDS:
        window_start, count = now, 0
    count += 1
    _rate[ip] = (window_start, count)
    # 防止字典无限增长
    if len(_rate) > 10000:
        cutoff = now - _RATE_WINDOW_SECONDS
        for k in [k for k, (ws, _) in _rate.items() if ws < cutoff]:
            _rate.pop(k, None)
    return count > _RATE_MAX_PER_WINDOW


def _client_ip(request: Request) -> str:
    forwarded = request.headers.get("x-forwarded-for")
    if forwarded:
        return forwarded.split(",")[0].strip()
    return request.client.host if request.client else ""


@router.post("/web", status_code=204)
async def track_web_event(
    request: Request,
    db: AsyncSession = Depends(get_db),
) -> Response:
    """接收官网页面事件（单条）。任何异常/被过滤都静默返回 204。"""
    try:
        ip = _client_ip(request)
        if _rate_limited(ip):
            return Response(status_code=204)
        if is_bot(request.headers.get("user-agent", "")):
            return Response(status_code=204)

        raw = await request.body()
        if not raw or len(raw) > 4096:
            return Response(status_code=204)
        payload = json.loads(raw)
        if not isinstance(payload, dict):
            return Response(status_code=204)

        event_name = payload.get("event_name")
        if event_name not in ALLOWED_EVENTS:
            return Response(status_code=204)

        props = payload.get("props")
        if not isinstance(props, dict):
            props = {}

        service = WebsiteTrackingService(db)
        service.add_event(
            event_name=event_name,
            page=payload.get("page"),
            visitor_id=payload.get("visitor_id"),
            session_id=payload.get("session_id"),
            referrer=payload.get("referrer"),
            props=props,
            client_ip=ip,
        )
        await db.commit()
    except Exception as e:
        logger.debug(f"track_web_event 丢弃异常请求: {e}")
    return Response(status_code=204)
