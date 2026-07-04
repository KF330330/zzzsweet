"""认证服务"""
from datetime import datetime, timedelta
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models import User, UserSettings, VerificationCode
from app.schemas.auth import UserCreate, TokenResponse
from app.utils.security import (
    hash_password,
    verify_password,
    create_access_token,
    create_refresh_token,
    decode_token,
    generate_verification_code,
)
from app.config import get_settings

settings = get_settings()

# 单个验证码允许的最大校验失败次数，达到后该码立即作废，须重新申请。
# 防止 6 位数字码（1e6 空间）被暴力枚举。
MAX_CODE_ATTEMPTS = 5


class AuthService:
    """认证服务"""

    def __init__(self, db: AsyncSession):
        self.db = db

    async def get_user_by_email(self, email: str) -> Optional[User]:
        """通过邮箱获取用户"""
        result = await self.db.execute(
            select(User).where(User.email == email)
        )
        return result.scalar_one_or_none()

    async def get_user_by_id(self, user_id: str) -> Optional[User]:
        """通过 ID 获取用户"""
        result = await self.db.execute(
            select(User).where(User.id == user_id)
        )
        return result.scalar_one_or_none()

    async def create_user(self, user_data: UserCreate) -> User:
        """创建用户"""
        # 创建用户
        user = User(
            email=user_data.email,
            password_hash=hash_password(user_data.password),
            email_verified=False,
        )
        self.db.add(user)
        await self.db.flush()

        # 创建默认设置（信任邮箱稍后在设置中配置）
        user_settings = UserSettings(
            user_id=user.id,
        )
        self.db.add(user_settings)

        await self.db.commit()
        await self.db.refresh(user)
        return user

    async def authenticate_user(self, email: str, password: str) -> Optional[User]:
        """验证用户登录"""
        user = await self.get_user_by_email(email)
        if not user:
            return None
        if not verify_password(password, user.password_hash):
            return None
        if not user.is_active:
            return None
        return user

    def create_tokens(self, user_id: str) -> TokenResponse:
        """创建访问令牌和刷新令牌"""
        access_token = create_access_token(data={"sub": user_id})
        refresh_token = create_refresh_token(data={"sub": user_id})
        return TokenResponse(
            access_token=access_token,
            refresh_token=refresh_token,
            expires_in=settings.access_token_expire_minutes * 60,
        )

    async def refresh_tokens(self, refresh_token: str) -> Optional[TokenResponse]:
        """刷新令牌"""
        payload = decode_token(refresh_token)
        if not payload:
            return None
        if payload.get("type") != "refresh":
            return None

        user_id = payload.get("sub")
        user = await self.get_user_by_id(user_id)
        if not user or not user.is_active:
            return None

        return self.create_tokens(user_id)

    async def create_verification_code(
        self,
        user_id: str,
        code_type: str,
        expires_minutes: int = 10
    ) -> str:
        """创建验证码"""
        code = generate_verification_code()
        verification = VerificationCode(
            user_id=user_id,
            code=code,
            type=code_type,
            expires_at=datetime.utcnow() + timedelta(minutes=expires_minutes),
        )
        self.db.add(verification)
        await self.db.commit()
        return code

    async def verify_code(self, user_id: str, code: str, code_type: str) -> bool:
        """验证验证码

        防暴力枚举：只校验该 (user_id, type) 下最近一条未使用、未过期的验证码，
        每次输错累加 failed_attempts；累计达 MAX_CODE_ATTEMPTS 即把该码作废
        （置 used_at），用户须重新申请新码。计数落库，多 worker / 重启均生效。
        """
        result = await self.db.execute(
            select(VerificationCode).where(
                VerificationCode.user_id == user_id,
                VerificationCode.type == code_type,
                VerificationCode.used_at.is_(None),
                VerificationCode.expires_at > datetime.utcnow(),
            ).order_by(VerificationCode.created_at.desc())
        )
        verification = result.scalars().first()

        if not verification:
            return False

        # 已达失败上限：作废该码，拒绝
        if verification.failed_attempts >= MAX_CODE_ATTEMPTS:
            verification.used_at = datetime.utcnow()
            await self.db.commit()
            return False

        # 码不匹配：累加失败次数，达上限则作废
        if verification.code != code:
            verification.failed_attempts += 1
            if verification.failed_attempts >= MAX_CODE_ATTEMPTS:
                verification.used_at = datetime.utcnow()
            await self.db.commit()
            return False

        # 校验成功，标记为已使用
        verification.used_at = datetime.utcnow()
        await self.db.commit()
        return True

    async def verify_email(self, user_id: str, code: str) -> bool:
        """验证邮箱"""
        if not await self.verify_code(user_id, code, "email_verify"):
            return False

        user = await self.get_user_by_id(user_id)
        if user:
            user.email_verified = True
            await self.db.commit()
            return True
        return False

    async def reset_password(self, email: str, code: str, new_password: str) -> bool:
        """重置密码"""
        user = await self.get_user_by_email(email)
        if not user:
            return False

        if not await self.verify_code(user.id, code, "password_reset"):
            return False

        user.password_hash = hash_password(new_password)
        await self.db.commit()
        return True
