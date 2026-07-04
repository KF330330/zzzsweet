"""管理后台 - 事件查询路由"""
from datetime import date
from typing import Optional

from fastapi import APIRouter, Depends, Query
from sqlalchemy import select, func, and_
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.schemas.common import APIResponse
from app.schemas.analytics import EventsListResponse, EventItem
from app.services.analytics import AnalyticsService
from app.routers.admin.auth import require_admin

router = APIRouter(prefix="/events", tags=["事件查询"])


@router.get("", response_model=APIResponse[EventsListResponse])
async def list_events(
    event_name: Optional[str] = Query(None, description="事件名称，支持通配符如 lock.*"),
    event_category: Optional[str] = Query(None, description="事件类别"),
    user_id: Optional[str] = Query(None, description="用户 ID"),
    start_date: Optional[date] = Query(None, description="开始日期"),
    end_date: Optional[date] = Query(None, description="结束日期"),
    limit: int = Query(100, ge=1, le=500),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    查询事件列表

    支持多种筛选条件：
    - event_name: 事件名称，支持 lock.* 形式的通配符
    - event_category: user_behavior / system_event / error_event
    - user_id: 按用户筛选
    - start_date / end_date: 时间范围
    """
    analytics_service = AnalyticsService(db)

    # 查询事件
    events = await analytics_service.get_events(
        event_name=event_name,
        event_category=event_category,
        user_id=user_id,
        start_date=start_date,
        end_date=end_date,
        limit=limit + 1,  # 多查一条判断是否有更多
        offset=offset,
    )

    # 判断是否有更多
    has_more = len(events) > limit
    if has_more:
        events = events[:limit]

    # 转换为响应格式
    event_items = [
        EventItem(
            id=e.id,
            event_name=e.event_name,
            event_category=e.event_category,
            timestamp=e.timestamp,
            user_id=e.user_id,
            device_type=e.device_type,
            app_version=e.app_version,
            properties=e.properties,
            source=e.source,
        )
        for e in events
    ]

    return APIResponse(data=EventsListResponse(
        events=event_items,
        total=len(event_items) + offset,  # 简化的 total
        has_more=has_more,
    ))


@router.get("/{event_id}")
async def get_event_detail(
    event_id: str,
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取事件详情

    返回单个事件的完整信息。
    """
    from app.models.analytics import AnalyticsEvent

    result = await db.execute(
        select(AnalyticsEvent).where(AnalyticsEvent.id == event_id)
    )
    event = result.scalar_one_or_none()

    if not event:
        from fastapi import HTTPException, status
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="事件不存在",
        )

    return APIResponse(data=EventItem(
        id=event.id,
        event_name=event.event_name,
        event_category=event.event_category,
        timestamp=event.timestamp,
        user_id=event.user_id,
        device_type=event.device_type,
        app_version=event.app_version,
        properties=event.properties,
        source=event.source,
    ))
