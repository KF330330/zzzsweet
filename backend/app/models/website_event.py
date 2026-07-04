"""官网原始埋点事件模型（第一方自建统计）"""
from datetime import datetime

from sqlalchemy import String, DateTime, Integer, Index
from sqlalchemy.orm import Mapped, mapped_column
from sqlalchemy.dialects.postgresql import JSONB

from app.database import Base


class WebsiteEvent(Base):
    """官网原始事件表 - 官网页面直接上报，聚合任务按天汇总到 website_daily_stats(source='self')"""
    __tablename__ = "website_events"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)

    # 事件名（白名单：page_view / download_click / cta_click / scroll_depth / outbound_click / language_switch）
    event_name: Mapped[str] = mapped_column(String(50), nullable=False)

    # 页面路径（如 /index.html）
    page: Mapped[str | None] = mapped_column(String(255), nullable=True)

    # 匿名访客标识（前端 localStorage UUID）/ 会话标识（sessionStorage UUID）
    visitor_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    session_id: Mapped[str | None] = mapped_column(String(64), nullable=True)

    # 来源：referrer 域名 + 服务端分类桶（direct / organic_search / social / referral）
    referrer_host: Mapped[str | None] = mapped_column(String(255), nullable=True)
    source_bucket: Mapped[str | None] = mapped_column(String(20), nullable=True)

    # 地理：国家代码（ISO 3166-1 alpha-2，服务端按 IP 解析）
    country: Mapped[str | None] = mapped_column(String(8), nullable=True)

    # 事件附加属性（如 download_click 的 chip_type/os）
    props: Mapped[dict | None] = mapped_column(JSONB, nullable=True)

    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True),
        nullable=False,
        default=datetime.utcnow,
    )

    __table_args__ = (
        Index("ix_website_events_created_at", "created_at"),
        Index("ix_website_events_event_name", "event_name"),
    )
