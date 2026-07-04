"""官网统计数据模型"""
from datetime import datetime, date
from decimal import Decimal

from sqlalchemy import String, DateTime, Date, Integer, Numeric, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column
from sqlalchemy.dialects.postgresql import JSONB

from app.database import Base


class WebsiteDailyStat(Base):
    """官网每日统计表 - 存储从 GA4 和百度统计拉取的数据"""
    __tablename__ = "website_daily_stats"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)

    # 日期和来源
    stat_date: Mapped[date] = mapped_column(Date, nullable=False, index=True)
    source: Mapped[str] = mapped_column(String(20), nullable=False)  # 'ga4' / 'baidu'

    # 流量数据
    page_views: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 页面浏览量
    unique_visitors: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 独立访客
    sessions: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 会话数
    bounce_rate: Mapped[Decimal | None] = mapped_column(Numeric(5, 2), nullable=True)  # 跳出率 (%)
    avg_session_duration: Mapped[int | None] = mapped_column(Integer, nullable=True)  # 平均会话时长 (秒)

    # 下载数据
    download_clicks: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # 下载点击总数
    download_intel: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # Intel 芯片下载
    download_arm: Mapped[int] = mapped_column(Integer, nullable=False, default=0)  # ARM 芯片下载

    # 来源分布 (JSONB)
    traffic_sources: Mapped[dict | None] = mapped_column(JSONB, nullable=True)
    # 示例: {"direct": 100, "organic_search": 50, "referral": 30, "social": 20}

    # 页面分布 (JSONB)
    page_stats: Mapped[dict | None] = mapped_column(JSONB, nullable=True)
    # 示例: {"index": 500, "index-zh": 300, "privacy": 50, ...}

    # 地理分布 (JSONB)
    geo_stats: Mapped[dict | None] = mapped_column(JSONB, nullable=True)
    # 示例: {"CN": 300, "US": 100, "JP": 50, ...}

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

    # 唯一约束：同一天同一来源只能有一条记录
    __table_args__ = (
        UniqueConstraint('stat_date', 'source', name='uq_website_stats_date_source'),
    )
