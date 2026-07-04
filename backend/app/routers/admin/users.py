"""管理后台 - 用户管理路由"""
from typing import Optional

from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy import select, func, and_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.database import get_db
from app.schemas.common import APIResponse
from app.schemas.analytics import UsersListResponse, UserListItem, UserDetail, EventItem
from app.models import User, UserSettings, Device
from app.models.analytics import AnalyticsEvent
from app.services.analytics import AnalyticsService
from app.routers.admin.auth import require_admin

router = APIRouter(prefix="/users", tags=["用户管理"])


@router.get("", response_model=APIResponse[UsersListResponse])
async def list_users(
    page: int = Query(1, ge=1),
    limit: int = Query(20, ge=1, le=100),
    search: Optional[str] = None,
    verified: Optional[bool] = None,
    active: Optional[bool] = None,
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取用户列表

    支持分页和筛选：
    - search: 按邮箱模糊搜索
    - verified: 筛选邮箱验证状态
    - active: 筛选账户状态
    """
    # 构建查询条件
    conditions = []
    if search:
        conditions.append(User.email.ilike(f"%{search}%"))
    if verified is not None:
        conditions.append(User.email_verified == verified)
    if active is not None:
        conditions.append(User.is_active == active)

    # 计算总数
    count_query = select(func.count(User.id))
    if conditions:
        count_query = count_query.where(and_(*conditions))
    total_result = await db.execute(count_query)
    total = total_result.scalar() or 0

    # 查询用户
    query = select(User).options(selectinload(User.devices))
    if conditions:
        query = query.where(and_(*conditions))
    query = query.order_by(User.created_at.desc()).offset((page - 1) * limit).limit(limit)

    result = await db.execute(query)
    users = result.scalars().all()

    # 转换为响应格式
    user_items = []
    for user in users:
        # 获取最后活跃时间
        last_active_result = await db.execute(
            select(func.max(AnalyticsEvent.timestamp)).where(AnalyticsEvent.user_id == user.id)
        )
        last_active = last_active_result.scalar()

        user_items.append(UserListItem(
            id=user.id,
            email=user.email,
            email_verified=user.email_verified,
            is_active=user.is_active,
            created_at=user.created_at,
            last_active_at=last_active,
            device_count=len(user.devices),
        ))

    return APIResponse(data=UsersListResponse(
        users=user_items,
        total=total,
        page=page,
        limit=limit,
    ))


@router.get("/{user_id}", response_model=APIResponse[UserDetail])
async def get_user_detail(
    user_id: str,
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取用户详情

    包含用户基本信息、设置、设备列表和最近事件。
    """
    # 查询用户
    result = await db.execute(
        select(User)
        .options(selectinload(User.settings), selectinload(User.devices))
        .where(User.id == user_id)
    )
    user = result.scalar_one_or_none()

    if not user:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="用户不存在",
        )

    # 获取最近事件
    events_result = await db.execute(
        select(AnalyticsEvent)
        .where(AnalyticsEvent.user_id == user_id)
        .order_by(AnalyticsEvent.timestamp.desc())
        .limit(100)
    )
    events = events_result.scalars().all()

    # 转换事件
    recent_events = [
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

    # 转换设备
    devices = [
        {
            "id": d.id,
            "device_type": d.device_type,
            "device_name": d.device_name,
            "last_active_at": d.last_active_at.isoformat() if d.last_active_at else None,
        }
        for d in user.devices
    ]

    # 构建响应
    settings = user.settings
    return APIResponse(data=UserDetail(
        id=user.id,
        email=user.email,
        email_verified=user.email_verified,
        is_active=user.is_active,
        created_at=user.created_at,
        lock_start_time=settings.lock_start_time.isoformat() if settings and settings.lock_start_time else None,
        lock_end_time=settings.lock_end_time.isoformat() if settings and settings.lock_end_time else None,
        lock_enabled=settings.enabled if settings else False,
        trusted_email=settings.trusted_email if settings else None,
        timezone=settings.timezone if settings else "UTC",
        devices=devices,
        recent_events=recent_events,
    ))
