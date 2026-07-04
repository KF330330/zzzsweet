"""官网统计查询服务（仪表板用）

数据采集/聚合见 website_tracking.py（第一方自建统计，source='self'）。
历史上 GA4 同步写入的 source='ga4' / 'ga4_realtime' 行保留在库中，查询按日期跨 source 求和，
历史数据仍可见；GA4 采集链路已于 2026-07 下线。
"""
from datetime import date, timedelta
from typing import Optional, List
import logging

from sqlalchemy import select, and_
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.website_stats import WebsiteDailyStat
from app.services.website_tracking import cn_today

logger = logging.getLogger(__name__)


class WebsiteAnalyticsService:
    """官网统计查询服务"""

    def __init__(self, db: AsyncSession):
        self.db = db

    async def get_website_overview(self, target_date: Optional[date] = None) -> dict:
        """获取官网数据概览（用于仪表板）"""
        # 统计口径与聚合任务一致：北京时间自然日
        target_date = target_date or cn_today()
        yesterday = target_date - timedelta(days=1)

        # 获取今日数据
        today_result = await self.db.execute(
            select(WebsiteDailyStat).where(WebsiteDailyStat.stat_date == target_date)
        )
        today_stats = today_result.scalars().all()

        # 获取昨日数据
        yesterday_result = await self.db.execute(
            select(WebsiteDailyStat).where(WebsiteDailyStat.stat_date == yesterday)
        )
        yesterday_stats = yesterday_result.scalars().all()

        # 汇总
        def sum_stats(stats: List[WebsiteDailyStat]) -> dict:
            return {
                "uv": sum(s.unique_visitors for s in stats),
                "pv": sum(s.page_views for s in stats),
                "sessions": sum(s.sessions for s in stats),
                "downloads": sum(s.download_clicks for s in stats),
                "download_intel": sum(s.download_intel for s in stats),
                "download_arm": sum(s.download_arm for s in stats),
            }

        today = sum_stats(today_stats)
        yesterday_data = sum_stats(yesterday_stats)

        # 计算变化率
        def calc_change(today_val: int, yesterday_val: int) -> float:
            if yesterday_val == 0:
                return 0
            return round((today_val - yesterday_val) / yesterday_val * 100, 2)

        # 来源/地理分布来自自建统计行（source='self'，JSONB）
        self_row = next((s for s in today_stats if s.source == "self"), None)

        return {
            "date": target_date.isoformat(),
            "uv": today["uv"],
            "uv_change": calc_change(today["uv"], yesterday_data["uv"]),
            "pv": today["pv"],
            "pv_change": calc_change(today["pv"], yesterday_data["pv"]),
            "sessions": today["sessions"],
            "downloads": today["downloads"],
            "download_intel": today["download_intel"],
            "download_arm": today["download_arm"],
            "download_rate": round(today["downloads"] / today["uv"] * 100, 2) if today["uv"] > 0 else 0,
            "traffic_sources": (self_row.traffic_sources if self_row else None) or {},
            "geo_stats": (self_row.geo_stats if self_row else None) or {},
        }

    async def get_website_trends(self, days: int = 30) -> dict:
        """获取官网趋势数据"""
        today = cn_today()
        start_date = today - timedelta(days=days - 1)

        result = await self.db.execute(
            select(WebsiteDailyStat).where(
                and_(
                    WebsiteDailyStat.stat_date >= start_date,
                    WebsiteDailyStat.stat_date <= today,
                )
            ).order_by(WebsiteDailyStat.stat_date)
        )
        stats = result.scalars().all()

        # 按日期合并数据（self 与历史 ga4/ga4_realtime 合并）
        daily_data = {}
        for stat in stats:
            date_str = stat.stat_date.isoformat()
            if date_str not in daily_data:
                daily_data[date_str] = {"uv": 0, "pv": 0, "downloads": 0}
            daily_data[date_str]["uv"] += stat.unique_visitors
            daily_data[date_str]["pv"] += stat.page_views
            daily_data[date_str]["downloads"] += stat.download_clicks

        dates = []
        uv_list = []
        pv_list = []
        downloads_list = []

        current = start_date
        while current <= today:
            date_str = current.isoformat()
            dates.append(date_str)
            data = daily_data.get(date_str, {"uv": 0, "pv": 0, "downloads": 0})
            uv_list.append(data["uv"])
            pv_list.append(data["pv"])
            downloads_list.append(data["downloads"])
            current += timedelta(days=1)

        return {
            "dates": dates,
            "uv": uv_list,
            "pv": pv_list,
            "downloads": downloads_list,
        }
