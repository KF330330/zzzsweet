"""事件上报路由"""
from fastapi import APIRouter, Depends, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.schemas.common import APIResponse
from app.schemas.analytics import EventsBatchRequest, EventsBatchResponse
from app.services.analytics import AnalyticsService
from app.routers.deps import get_current_user
from app.models import User

router = APIRouter(prefix="/analytics", tags=["数据分析"])


@router.post(
    "/events",
    response_model=APIResponse[EventsBatchResponse],
    status_code=status.HTTP_202_ACCEPTED,
)
async def track_events(
    request: EventsBatchRequest,
    db: AsyncSession = Depends(get_db),
    current_user: User = Depends(get_current_user),
):
    """
    批量上报事件

    客户端调用此接口上报用户行为事件。
    - 每次最多上报 100 条事件
    - 事件会关联到当前登录用户
    """
    analytics_service = AnalyticsService(db)

    # 转换事件数据
    events_data = [
        {
            "event_name": e.event_name,
            "event_category": e.event_category,
            "timestamp": e.timestamp,
            "session_id": e.session_id,
            "device_id": e.device_id,
            "device_type": e.device_type,
            "app_version": e.app_version,
            "properties": e.properties or {},
            "source": "client",
        }
        for e in request.events
    ]

    accepted = await analytics_service.track_events_batch(events_data, user_id=current_user.id)
    await db.commit()

    return APIResponse(data=EventsBatchResponse(accepted=accepted))
