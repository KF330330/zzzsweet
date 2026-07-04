"""每日密码模型"""
from datetime import datetime, date
from uuid import uuid4

from sqlalchemy import String, Integer, DateTime, Date, ForeignKey, Text, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column, relationship
from sqlalchemy.dialects.postgresql import UUID

from app.database import Base


class DailyPassword(Base):
    """每日密码表"""
    __tablename__ = "daily_passwords"
    __table_args__ = (
        UniqueConstraint("user_id", "password_date", name="uq_user_password_date"),
    )

    id: Mapped[str] = mapped_column(
        UUID(as_uuid=False),
        primary_key=True,
        default=lambda: str(uuid4())
    )
    user_id: Mapped[str] = mapped_column(
        UUID(as_uuid=False),
        ForeignKey("users.id", ondelete="CASCADE"),
        nullable=False,
        index=True
    )

    # 密码相关
    password_date: Mapped[date] = mapped_column(Date, nullable=False, index=True)
    password_hash: Mapped[str] = mapped_column(String(64), nullable=False)  # SHA256

    # 发送状态
    sent_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    retry_count: Mapped[int] = mapped_column(Integer, default=0)
    last_error: Mapped[str | None] = mapped_column(Text, nullable=True)

    # 验证状态
    failed_attempts: Mapped[int] = mapped_column(Integer, default=0)
    last_failed_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)

    created_at: Mapped[datetime] = mapped_column(DateTime, default=datetime.utcnow)

    # Relationships
    user: Mapped["User"] = relationship("User", back_populates="daily_passwords")
