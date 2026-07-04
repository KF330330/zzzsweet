"""用户设置模型"""
from datetime import datetime, time
from typing import Optional
from uuid import uuid4

from sqlalchemy import String, Boolean, DateTime, Time, ForeignKey, JSON
from sqlalchemy.orm import Mapped, mapped_column, relationship
from sqlalchemy.dialects.postgresql import UUID

from app.database import Base


class UserSettings(Base):
    """用户设置表"""
    __tablename__ = "user_settings"

    id: Mapped[str] = mapped_column(
        UUID(as_uuid=False),
        primary_key=True,
        default=lambda: str(uuid4())
    )
    user_id: Mapped[str] = mapped_column(
        UUID(as_uuid=False),
        ForeignKey("users.id", ondelete="CASCADE"),
        unique=True,
        nullable=False
    )

    # 锁定时间配置
    lock_start_time: Mapped[time] = mapped_column(Time, default=time(23, 0))
    lock_end_time: Mapped[time] = mapped_column(Time, default=time(7, 0))
    enabled: Mapped[bool] = mapped_column(Boolean, default=True)

    # 信任邮箱（可选，稍后在设置中配置）
    trusted_email: Mapped[Optional[str]] = mapped_column(String(255), nullable=True)

    # 时区
    timezone: Mapped[str] = mapped_column(String(50), default="Asia/Shanghai")

    # 励志语
    motivational_quotes: Mapped[list] = mapped_column(
        JSON,
        default=lambda: [
            "早睡早起身体好",
            "放下手机，好好休息",
            "今天的疲惫，明天的精神",
            "好好睡觉，明天更好"
        ]
    )

    created_at: Mapped[datetime] = mapped_column(DateTime, default=datetime.utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime,
        default=datetime.utcnow,
        onupdate=datetime.utcnow
    )

    # Relationships
    user: Mapped["User"] = relationship("User", back_populates="settings")
