"""密码服务"""
from datetime import datetime, date, timedelta
from typing import Optional

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models import DailyPassword, User, UserSettings
from app.utils.security import generate_daily_password, hash_daily_password, verify_daily_password
from app.services.email import EmailService
from app.config import get_settings

settings = get_settings()


class PasswordService:
    """每日密码服务"""

    def __init__(self, db: AsyncSession):
        self.db = db
        self.email_service = EmailService()

    async def get_or_create_daily_password(self, user_id: str, for_date: Optional[date] = None) -> tuple[DailyPassword, str]:
        """获取或创建每日密码，返回 (记录, 明文密码)"""
        if for_date is None:
            for_date = date.today()

        # 查找现有密码
        result = await self.db.execute(
            select(DailyPassword).where(
                DailyPassword.user_id == user_id,
                DailyPassword.password_date == for_date,
            )
        )
        daily_pwd = result.scalar_one_or_none()

        if daily_pwd:
            # 已存在，无法返回明文（安全考虑）
            return daily_pwd, ""

        # 生成新密码
        plain_password = generate_daily_password()
        daily_pwd = DailyPassword(
            user_id=user_id,
            password_date=for_date,
            password_hash=hash_daily_password(plain_password),
        )
        self.db.add(daily_pwd)
        await self.db.commit()
        await self.db.refresh(daily_pwd)

        return daily_pwd, plain_password

    async def get_daily_password(self, user_id: str, for_date: Optional[date] = None) -> Optional[DailyPassword]:
        """获取每日密码记录"""
        if for_date is None:
            for_date = date.today()

        result = await self.db.execute(
            select(DailyPassword).where(
                DailyPassword.user_id == user_id,
                DailyPassword.password_date == for_date,
            )
        )
        return result.scalar_one_or_none()

    async def verify_password(self, user_id: str, input_password: str, for_date: Optional[date] = None) -> dict:
        """
        验证密码

        Returns:
            {
                "success": bool,
                "message": str,
                "failed_attempts": int,
                "is_locked": bool,
                "remaining_seconds": int
            }
        """
        if for_date is None:
            for_date = date.today()

        daily_pwd = await self.get_daily_password(user_id, for_date)
        if not daily_pwd:
            return {
                "success": False,
                "message": "今日密码尚未生成",
                "failed_attempts": 0,
                "is_locked": False,
                "remaining_seconds": 0,
            }

        # 检查是否在锁定期
        if self._is_locked(daily_pwd):
            remaining = self._get_remaining_seconds(daily_pwd)
            return {
                "success": False,
                "message": f"密码错误次数过多，请等待 {remaining} 秒后重试",
                "failed_attempts": daily_pwd.failed_attempts,
                "is_locked": True,
                "remaining_seconds": remaining,
            }

        # 验证密码
        is_correct = verify_daily_password(input_password, daily_pwd.password_hash)

        if is_correct:
            # 重置失败计数
            daily_pwd.failed_attempts = 0
            daily_pwd.last_failed_at = None
            await self.db.commit()
            return {
                "success": True,
                "message": "密码正确",
                "failed_attempts": 0,
                "is_locked": False,
                "remaining_seconds": 0,
            }
        else:
            # 增加失败计数
            daily_pwd.failed_attempts += 1
            daily_pwd.last_failed_at = datetime.utcnow()
            await self.db.commit()

            is_locked = daily_pwd.failed_attempts >= settings.max_failed_attempts
            remaining = settings.delay_seconds if is_locked else 0

            return {
                "success": False,
                "message": "密码错误" if not is_locked else f"错误次数过多，请等待 {remaining} 秒",
                "failed_attempts": daily_pwd.failed_attempts,
                "is_locked": is_locked,
                "remaining_seconds": remaining,
            }

    def _is_locked(self, daily_pwd: DailyPassword) -> bool:
        """检查是否在锁定期"""
        if daily_pwd.failed_attempts < settings.max_failed_attempts:
            return False
        if daily_pwd.last_failed_at is None:
            return False

        elapsed = (datetime.utcnow() - daily_pwd.last_failed_at).total_seconds()
        return elapsed < settings.delay_seconds

    def _get_remaining_seconds(self, daily_pwd: DailyPassword) -> int:
        """获取剩余锁定秒数"""
        if not self._is_locked(daily_pwd):
            return 0

        elapsed = (datetime.utcnow() - daily_pwd.last_failed_at).total_seconds()
        return max(0, int(settings.delay_seconds - elapsed))

    async def send_daily_password(
        self,
        user_id: str,
        for_date: Optional[date] = None,
        purpose: str = "lock",
    ) -> dict:
        """
        生成并发送每日密码（每次生成新密码，旧密码失效）

        Args:
            user_id: 用户ID
            for_date: 日期（默认今天）
            purpose: "lock" 锁屏解锁（默认） / "exit" 强制限制退出场景下的退出授权

        Returns:
            {"success": bool, "message": str}
        """
        if for_date is None:
            for_date = date.today()

        # 获取用户设置
        result = await self.db.execute(
            select(User, UserSettings).join(UserSettings).where(User.id == user_id)
        )
        row = result.one_or_none()
        if not row:
            return {"success": False, "message": "用户不存在"}

        user, user_settings = row

        # 检查是否设置了信任邮箱
        if not user_settings.trusted_email:
            return {"success": False, "message": "请先设置信任邮箱"}

        # 获取或创建密码记录
        daily_pwd, plain_password = await self.get_or_create_daily_password(user_id, for_date)

        # 每次都生成新密码
        plain_password = generate_daily_password()
        daily_pwd.password_hash = hash_daily_password(plain_password)

        # 发送邮件
        success = await self.email_service.send_daily_password(
            to_email=user_settings.trusted_email,
            password=plain_password,
            for_date=for_date,
            user_email=user.email,
            purpose=purpose,
        )

        if success:
            daily_pwd.sent_at = datetime.utcnow()
            daily_pwd.last_error = None
        else:
            daily_pwd.retry_count += 1
            daily_pwd.last_error = "邮件发送失败"

        await self.db.commit()

        return {
            "success": success,
            "message": "密码已发送" if success else "发送失败，请稍后重试",
        }

    async def get_password_status(self, user_id: str, for_date: Optional[date] = None) -> dict:
        """获取密码状态"""
        if for_date is None:
            for_date = date.today()

        daily_pwd = await self.get_daily_password(user_id, for_date)

        if not daily_pwd:
            return {
                "date": for_date.isoformat(),
                "is_sent": False,
                "sent_at": None,
                "retry_count": 0,
                "can_retry": True,
            }

        return {
            "date": for_date.isoformat(),
            "is_sent": daily_pwd.sent_at is not None,
            "sent_at": daily_pwd.sent_at,
            "retry_count": daily_pwd.retry_count,
            "can_retry": daily_pwd.retry_count < 3,
        }
