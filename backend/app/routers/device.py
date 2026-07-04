"""设备路由（卸载防护）

安卓端卸载防护：与解锁密码同一套「他律」逻辑——卸载前必须凭信任人邮箱里的
授权码才能放行。复用现有验证码体系（AuthService.create_verification_code /
verify_code）与信任邮箱字段（UserSettings.trusted_email）。
"""
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.models import User, UserSettings
from app.schemas import APIResponse, UninstallVerifyRequest
from app.services.auth import AuthService
from app.services.email import EmailService
from app.routers.deps import get_current_user

router = APIRouter(prefix="/device", tags=["设备"])


@router.post("/uninstall/request-code", response_model=APIResponse[dict])
async def request_uninstall_code(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """请求卸载授权码（发送到信任邮箱）

    卸载 ZzzSweet 会让定时锁屏彻底失效，因此授权码始终发往信任邮箱，
    用户本人无法自助批准。未设置信任邮箱时拒绝。
    """
    result = await db.execute(
        select(UserSettings).where(UserSettings.user_id == current_user.id)
    )
    settings = result.scalar_one_or_none()

    if not settings or not settings.trusted_email:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="请先设置信任邮箱",
        )

    auth_service = AuthService(db)
    code = await auth_service.create_verification_code(
        current_user.id,
        "uninstall",
        expires_minutes=10,
    )

    email_service = EmailService()
    sent = await email_service.send_uninstall_code(
        to_email=settings.trusted_email,
        code=code,
        user_email=current_user.email,
    )
    if not sent:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="授权码邮件发送失败，请稍后重试",
        )

    return APIResponse(data={"message": "授权码已发送", "sent_to": settings.trusted_email})


@router.post("/uninstall/verify", response_model=APIResponse[dict])
async def verify_uninstall_code(
    request: UninstallVerifyRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """校验卸载授权码"""
    auth_service = AuthService(db)
    valid = await auth_service.verify_code(
        current_user.id,
        request.code,
        "uninstall",
    )
    if not valid:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="授权码错误或已过期",
        )

    return APIResponse(data={"message": "校验通过"})
