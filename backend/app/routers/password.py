"""密码路由"""
import time
from typing import Optional

from fastapi import APIRouter, Depends
from pydantic import BaseModel
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.models import User
from app.schemas import (
    PasswordStatusResponse,
    PasswordVerifyRequest,
    PasswordVerifyResponse,
    APIResponse,
)
from app.services.password import PasswordService
from app.services.analytics import AnalyticsService
from app.routers.deps import get_current_user

router = APIRouter(prefix="/password", tags=["密码"])

RESEND_COOLDOWN_SECONDS = 60
RESEND_PER_LOCK_LIMIT = 8

# 进程内记录每个用户上一次主动重发的 unix 时间戳。
# 仅约束 /password/resend 之间的间隔，不被 /password/send（系统自动发送）影响。
# 进程重启即清零；1 分钟冷却的弱限制可接受这种丢失。
_RESEND_LAST_TS: dict[str, float] = {}

# 进程内记录每个用户当前锁屏周期内已重发次数。
# 系统 /password/send 触发新锁屏 → 重置为 0；用户每次成功 /password/resend → +1。
# 进程重启即清零（用户失去当周期内已用次数信息，但获得 8 次额度，体验不差）。
_RESEND_COUNT: dict[str, int] = {}


class SendPasswordRequest(BaseModel):
    """/password/send 请求体（兼容旧客户端：参数全部可选）"""

    purpose: Optional[str] = "lock"  # "lock" | "exit"


@router.get("/status", response_model=APIResponse[PasswordStatusResponse])
async def get_password_status(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """获取今日密码状态"""
    password_service = PasswordService(db)
    status = await password_service.get_password_status(current_user.id)

    return APIResponse(data=PasswordStatusResponse(**status))


@router.post("/verify", response_model=APIResponse[PasswordVerifyResponse])
async def verify_password(
    request: PasswordVerifyRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """验证密码"""
    password_service = PasswordService(db)
    result = await password_service.verify_password(current_user.id, request.password)

    # 记录密码验证事件
    analytics_service = AnalyticsService(db)
    if result.get("success"):
        await analytics_service.track_event(
            event_name="password.verify_success",
            event_category="user_behavior",
            user_id=current_user.id,
        )
    else:
        await analytics_service.track_event(
            event_name="password.verify_failed",
            event_category="user_behavior",
            user_id=current_user.id,
        )

    return APIResponse(data=PasswordVerifyResponse(**result))


@router.post("/send", response_model=APIResponse[dict])
async def send_daily_password(
    payload: Optional[SendPasswordRequest] = None,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """发送今日密码（每次生成新密码）。

    - purpose=lock（默认）：系统触发的锁屏发送，视为新锁屏周期开始（重置重发计数）
    - purpose=exit：强制限制退出场景，邮件文案为「退出授权码」
    """
    purpose = (payload.purpose if payload and payload.purpose else "lock")
    password_service = PasswordService(db)
    result = await password_service.send_daily_password(current_user.id, purpose=purpose)

    # 记录密码发送事件
    analytics_service = AnalyticsService(db)
    if result.get("success"):
        # 仅锁屏触发的 send 视为新锁屏周期开始（exit 是退出授权场景，不重置）
        if purpose == "lock":
            _RESEND_COUNT[str(current_user.id)] = 0
        await analytics_service.track_event(
            event_name="password.sent",
            event_category="user_behavior",
            user_id=current_user.id,
        )

    return APIResponse(data=result)


@router.post("/resend", response_model=APIResponse[dict])
async def resend_daily_password(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """重新发送今日密码（1 分钟冷却 + 每锁屏周期最多 8 次）"""
    user_key = str(current_user.id)
    now = time.time()

    # 上限检查：本锁屏周期内已重发 >= 8 次则拒绝
    used = _RESEND_COUNT.get(user_key, 0)
    if used >= RESEND_PER_LOCK_LIMIT:
        return APIResponse(
            success=False,
            data={
                "success": False,
                "message": f"本次锁屏已重发 {used} 次，已达上限，请联系信任人查看邮箱",
                "limit_reached": True,
                "resend_used": used,
                "resend_limit": RESEND_PER_LOCK_LIMIT,
            },
        )

    # 冷却检查：基于上一次主动重发，不受系统 /send 影响
    last = _RESEND_LAST_TS.get(user_key)
    if last is not None:
        elapsed = now - last
        if elapsed < RESEND_COOLDOWN_SECONDS:
            remaining = int(RESEND_COOLDOWN_SECONDS - elapsed)
            return APIResponse(
                success=False,
                data={
                    "success": False,
                    "message": "请稍候再试",
                    "cooldown_remaining_seconds": remaining,
                    "resend_used": used,
                    "resend_limit": RESEND_PER_LOCK_LIMIT,
                },
            )

    password_service = PasswordService(db)
    result = await password_service.send_daily_password(current_user.id)

    if result.get("success"):
        _RESEND_LAST_TS[user_key] = now
        _RESEND_COUNT[user_key] = used + 1
        result["resend_used"] = used + 1
        result["resend_limit"] = RESEND_PER_LOCK_LIMIT
        analytics_service = AnalyticsService(db)
        await analytics_service.track_event(
            event_name="password.resent",
            event_category="user_behavior",
            user_id=current_user.id,
        )

    return APIResponse(data=result)
