"""认证路由"""
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.schemas import (
    UserCreate,
    UserLogin,
    UserResponse,
    TokenResponse,
    RefreshTokenRequest,
    VerifyEmailRequest,
    ForgotPasswordRequest,
    ResetPasswordRequest,
    LogoutChallengeRequest,
    LogoutVerifyRequest,
    APIResponse,
)
from app.services.auth import AuthService
from app.services.email import EmailService
from app.services.analytics import AnalyticsService
from app.routers.deps import get_current_user
from app.models import User, UserSettings

router = APIRouter(prefix="/auth", tags=["认证"])


@router.post("/register", response_model=APIResponse[UserResponse])
async def register(
    user_data: UserCreate,
    db: AsyncSession = Depends(get_db),
):
    """用户注册"""
    auth_service = AuthService(db)
    email_service = EmailService()

    # 检查邮箱是否已注册
    existing_user = await auth_service.get_user_by_email(user_data.email)
    if existing_user:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="邮箱已注册",
        )

    # 创建用户
    user = await auth_service.create_user(user_data)

    # 记录注册事件
    analytics_service = AnalyticsService(db)
    await analytics_service.track_event(
        event_name="auth.register",
        event_category="user_behavior",
        user_id=user.id,
    )

    # 发送邮箱验证码
    code = await auth_service.create_verification_code(user.id, "email_verify")
    sent = await email_service.send_verification_code(user.email, code, "邮箱验证")
    if not sent:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="验证码邮件发送失败，请稍后重试",
        )

    return APIResponse(data=UserResponse.model_validate(user))


@router.post("/login", response_model=APIResponse[TokenResponse])
async def login(
    login_data: UserLogin,
    db: AsyncSession = Depends(get_db),
):
    """用户登录"""
    auth_service = AuthService(db)

    user = await auth_service.authenticate_user(login_data.email, login_data.password)
    if not user:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="邮箱或密码错误",
        )

    # 记录登录事件
    analytics_service = AnalyticsService(db)
    await analytics_service.track_event(
        event_name="auth.login",
        event_category="user_behavior",
        user_id=user.id,
    )

    tokens = auth_service.create_tokens(user.id)
    return APIResponse(data=tokens)


@router.post("/refresh", response_model=APIResponse[TokenResponse])
async def refresh_token(
    request: RefreshTokenRequest,
    db: AsyncSession = Depends(get_db),
):
    """刷新访问令牌"""
    auth_service = AuthService(db)

    tokens = await auth_service.refresh_tokens(request.refresh_token)
    if not tokens:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="无效的刷新令牌",
        )

    return APIResponse(data=tokens)


@router.post("/verify-email", response_model=APIResponse[dict])
async def verify_email(
    request: VerifyEmailRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """验证邮箱"""
    auth_service = AuthService(db)

    success = await auth_service.verify_email(current_user.id, request.code)
    if not success:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="验证码错误或已过期",
        )

    # 记录邮箱验证事件
    analytics_service = AnalyticsService(db)
    await analytics_service.track_event(
        event_name="auth.email_verified",
        event_category="user_behavior",
        user_id=current_user.id,
    )

    return APIResponse(data={"message": "邮箱验证成功"})


@router.post("/resend-verify", response_model=APIResponse[dict])
async def resend_verification(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """重新发送验证邮件"""
    if current_user.email_verified:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="邮箱已验证",
        )

    auth_service = AuthService(db)
    email_service = EmailService()

    code = await auth_service.create_verification_code(current_user.id, "email_verify")
    sent = await email_service.send_verification_code(current_user.email, code, "邮箱验证")
    if not sent:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="验证码邮件发送失败，请稍后重试",
        )

    return APIResponse(data={"message": "验证邮件已发送"})


@router.post("/forgot-password", response_model=APIResponse[dict])
async def forgot_password(
    request: ForgotPasswordRequest,
    db: AsyncSession = Depends(get_db),
):
    """忘记密码"""
    auth_service = AuthService(db)
    email_service = EmailService()

    user = await auth_service.get_user_by_email(request.email)
    if user:
        code = await auth_service.create_verification_code(user.id, "password_reset")
        await email_service.send_verification_code(user.email, code, "密码重置")

    # 无论用户是否存在都返回成功（防止枚举攻击）
    return APIResponse(data={"message": "如果邮箱已注册，重置邮件已发送"})


@router.post("/reset-password", response_model=APIResponse[dict])
async def reset_password(
    request: ResetPasswordRequest,
    db: AsyncSession = Depends(get_db),
):
    """重置密码"""
    auth_service = AuthService(db)

    success = await auth_service.reset_password(
        request.email,
        request.code,
        request.new_password,
    )
    if not success:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="验证码错误或已过期",
        )

    return APIResponse(data={"message": "密码重置成功"})


@router.get("/me", response_model=APIResponse[UserResponse])
async def get_current_user_info(
    current_user: User = Depends(get_current_user),
):
    """获取当前用户信息"""
    return APIResponse(data=UserResponse.model_validate(current_user))


@router.post("/logout-challenge", response_model=APIResponse[dict])
async def logout_challenge(
    request: LogoutChallengeRequest,
    db: AsyncSession = Depends(get_db),
):
    """
    登录态恢复 - 申请授权码（无鉴权）

    用户的客户端 token 完全失效时调用：根据 email 找到用户，向其 trusted_email 发送 6 位授权码。
    无论账号是否存在 / 是否有信任邮箱，都返回相同消息（防枚举）。
    """
    auth_service = AuthService(db)
    email_service = EmailService()

    user = await auth_service.get_user_by_email(request.email)
    if user:
        result = await db.execute(
            select(UserSettings).where(UserSettings.user_id == user.id)
        )
        user_settings = result.scalar_one_or_none()
        trusted_email = user_settings.trusted_email if user_settings else None
        if trusted_email:
            code = await auth_service.create_verification_code(
                user.id, "session_recover", expires_minutes=10
            )
            await email_service.send_session_recover_code(
                to_email=trusted_email,
                user_email=user.email,
                code=code,
            )

    return APIResponse(data={"message": "如果账号存在且已设置信任邮箱，授权码已发送至信任邮箱"})


@router.post("/logout-verify", response_model=APIResponse[TokenResponse])
async def logout_verify(
    request: LogoutVerifyRequest,
    db: AsyncSession = Depends(get_db),
):
    """
    登录态恢复 - 验证授权码并重新签发 token（无鉴权）

    凭信任邮箱收到的 6 位码换回新的 access + refresh token，绕过完整重新登录流程。
    """
    auth_service = AuthService(db)

    user = await auth_service.get_user_by_email(request.email)
    if not user:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="授权码无效或已过期",
        )

    success = await auth_service.verify_code(user.id, request.code, "session_recover")
    if not success:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="授权码无效或已过期",
        )

    tokens = auth_service.create_tokens(user.id)
    return APIResponse(data=tokens)
