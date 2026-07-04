"""数据分析模型"""
from datetime import datetime, date
from uuid import uuid4

from sqlalchemy import String, DateTime, Date, Integer, ForeignKey, Index
from sqlalchemy.orm import Mapped, mapped_column
from sqlalchemy.dialects.postgresql import UUID, JSONB

from app.database import Base


class AnalyticsEvent(Base):
    """事件日志表 - 记录用户行为、系统事件、错误事件"""
    __tablename__ = "analytics_events"

    id: Mapped[str] = mapped_column(
        UUID(as_uuid=False),
        primary_key=True,
        default=lambda: str(uuid4())
    )

    # 事件标识
    event_name: Mapped[str] = mapped_column(String(100), nullable=False, index=True)
    event_category: Mapped[str] = mapped_column(
        String(20),
        nullable=False,
        index=True
    )  # user_behavior, system_event, error_event

    # 时间
    timestamp: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=datetime.utcnow,
        index=True
    )

    # 关联（可选）
    user_id: Mapped[str | None] = mapped_column(
        UUID(as_uuid=False),
        ForeignKey("users.id", ondelete="SET NULL"),
        nullable=True,
        index=True
    )
    session_id: Mapped[str | None] = mapped_column(String(36), nullable=True)
    device_id: Mapped[str | None] = mapped_column(
        UUID(as_uuid=False),
        ForeignKey("devices.id", ondelete="SET NULL"),
        nullable=True
    )

    # 设备信息
    device_type: Mapped[str | None] = mapped_column(String(20), nullable=True)  # macos, windows, linux, web
    app_version: Mapped[str | None] = mapped_column(String(20), nullable=True)

    # 事件数据
    properties: Mapped[dict] = mapped_column(JSONB, nullable=False, default=dict)

    # 来源
    source: Mapped[str] = mapped_column(String(10), nullable=False)  # client, server

    # 元数据
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=datetime.utcnow
    )

    # 复合索引
    __table_args__ = (
        Index('idx_events_user_time', 'user_id', 'timestamp'),
    )


class AnalyticsDailyStat(Base):
    """日聚合统计表 - 按天聚合的关键指标"""
    __tablename__ = "analytics_daily_stats"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)

    # 日期
    stat_date: Mapped[date] = mapped_column(Date, nullable=False, unique=True, index=True)

    # 用户指标
    dau: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 日活跃用户
    new_users: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 新注册用户

    # 功能指标
    lock_triggered_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 锁屏触发次数
    unlock_success_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 解锁成功次数
    email_sent_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 邮件发送次数
    email_failed_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 邮件失败次数

    # 时间戳
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=datetime.utcnow
    )
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=datetime.utcnow,
        onupdate=datetime.utcnow
    )
