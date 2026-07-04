"""设置路由"""
from datetime import time

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.models import User, UserSettings
from app.schemas import (
    SettingsResponse,
    SettingsUpdate,
    RequestCodeRequest,
    APIResponse,
)
from app.services.auth import AuthService
from app.services.email import EmailService
from app.services.analytics import AnalyticsService
from app.routers.deps import get_current_user

router = APIRouter(prefix="/settings", tags=["设置"])


def time_to_str(t: time) -> str:
    """将 time 对象转换为字符串"""
    return t.strftime("%H:%M")


def str_to_time(s: str) -> time:
    """将字符串转换为 time 对象"""
    parts = s.split(":")
    return time(int(parts[0]), int(parts[1]))


@router.get("", response_model=APIResponse[SettingsResponse])
async def get_settings(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """获取用户设置"""
    result = await db.execute(
        select(UserSettings).where(UserSettings.user_id == current_user.id)
    )
    settings = result.scalar_one_or_none()

    if not settings:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="设置不存在",
        )

    return APIResponse(data=SettingsResponse(
        lock_start_time=time_to_str(settings.lock_start_time),
        lock_end_time=time_to_str(settings.lock_end_time),
        enabled=settings.enabled,
        trusted_email=settings.trusted_email,
        timezone=settings.timezone,
        motivational_quotes=settings.motivational_quotes or [],
    ))


@router.put("", response_model=APIResponse[SettingsResponse])
async def update_settings(
    settings_data: SettingsUpdate,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """更新用户设置"""
    result = await db.execute(
        select(UserSettings).where(UserSettings.user_id == current_user.id)
    )
    settings = result.scalar_one_or_none()

    if not settings:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="设置不存在",
        )

    # 检查是否需要验证码：
    # - 修改信任邮箱：始终需要验证码
    # - 修改锁定时间：仅当用户当前已设过信任邮箱时才需要（首次配置不需要授权）
    needs_verification = False
    if settings_data.trusted_email is not None:
        needs_verification = True
    elif settings_data.lock_start_time is not None or settings_data.lock_end_time is not None:
        if settings.trusted_email:
            needs_verification = True

    # 如果传了验证码，必须验证（支持纯验证场景，如两步验证的第一步）
    if settings_data.verification_code:
        auth_service = AuthService(db)
        valid = await auth_service.verify_code(
            current_user.id,
            settings_data.verification_code,
            "settings_change",
        )
        if not valid:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="验证码错误或已过期",
            )
    elif needs_verification:
        # 需要验证但没提供验证码
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="修改关键设置需要验证码",
        )

    # 记录设置变更事件
    analytics_service = AnalyticsService(db)

    # 更新设置并记录变更
    if settings_data.lock_start_time is not None or settings_data.lock_end_time is not None:
        await analytics_service.track_event(
            event_name="settings.lock_time_changed",
            event_category="user_behavior",
            user_id=current_user.id,
            properties={
                "lock_start_time": settings_data.lock_start_time,
                "lock_end_time": settings_data.lock_end_time,
            },
        )

    if settings_data.trusted_email is not None:
        await analytics_service.track_event(
            event_name="settings.trusted_email_changed",
            event_category="user_behavior",
            user_id=current_user.id,
        )

    if settings_data.enabled is not None:
        await analytics_service.track_event(
            event_name="settings.enabled_toggled",
            event_category="user_behavior",
            user_id=current_user.id,
            properties={"enabled": settings_data.enabled},
        )

    # 更新设置
    if settings_data.lock_start_time is not None:
        settings.lock_start_time = str_to_time(settings_data.lock_start_time)
    if settings_data.lock_end_time is not None:
        settings.lock_end_time = str_to_time(settings_data.lock_end_time)
    if settings_data.enabled is not None:
        settings.enabled = settings_data.enabled
    if settings_data.trusted_email is not None:
        settings.trusted_email = settings_data.trusted_email
    if settings_data.timezone is not None:
        settings.timezone = settings_data.timezone
    if settings_data.motivational_quotes is not None:
        settings.motivational_quotes = settings_data.motivational_quotes

    await db.commit()
    await db.refresh(settings)

    return APIResponse(data=SettingsResponse(
        lock_start_time=time_to_str(settings.lock_start_time),
        lock_end_time=time_to_str(settings.lock_end_time),
        enabled=settings.enabled,
        trusted_email=settings.trusted_email,
        timezone=settings.timezone,
        motivational_quotes=settings.motivational_quotes or [],
    ))


@router.post("/request-code", response_model=APIResponse[dict])
async def request_verification_code(
    request: RequestCodeRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """请求设置修改验证码

    - 如果提供了 target_email：发送到目标邮箱（用于首次设置信任邮箱）
    - 如果未提供 target_email：
      - 如果已有信任邮箱：发送到信任邮箱（用于授权修改）
      - 如果没有信任邮箱：发送到用户邮箱
    """
    auth_service = AuthService(db)
    email_service = EmailService()

    code = await auth_service.create_verification_code(
        current_user.id,
        request.type,
        expires_minutes=60,
    )

    # 确定发送目标邮箱
    if request.target_email:
        # 首次设置：发送到新的信任邮箱
        to_email = request.target_email
        purpose = "信任邮箱验证"
    else:
        # 获取当前信任邮箱
        result = await db.execute(
            select(UserSettings).where(UserSettings.user_id == current_user.id)
        )
        settings = result.scalar_one_or_none()

        if settings and settings.trusted_email:
            # 修改设置：发送到当前信任邮箱
            to_email = settings.trusted_email
            purpose = "设置修改授权"
        else:
            # 没有信任邮箱：发送到用户自己邮箱
            to_email = current_user.email
            purpose = "设置修改"

    sent = await email_service.send_verification_code(to_email, code, purpose)
    if not sent:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="验证码邮件发送失败，请稍后重试",
        )

    return APIResponse(data={"message": "验证码已发送", "sent_to": to_email})
