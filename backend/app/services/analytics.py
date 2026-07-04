"""数据分析服务"""
from datetime import datetime, date, timedelta
from typing import Optional, List
from uuid import uuid4

from sqlalchemy import select, func, and_, distinct
from sqlalchemy.ext.asyncio import AsyncSession

from app.models import User
from app.models.analytics import AnalyticsEvent, AnalyticsDailyStat


class AnalyticsService:
    """数据分析服务"""

    def __init__(self, db: AsyncSession):
        self.db = db

    async def track_event(
        self,
        event_name: str,
        event_category: str,
        source: str = "server",
        user_id: Optional[str] = None,
        session_id: Optional[str] = None,
        device_id: Optional[str] = None,
        device_type: Optional[str] = None,
        app_version: Optional[str] = None,
        properties: Optional[dict] = None,
        timestamp: Optional[datetime] = None,
    ) -> AnalyticsEvent:
        """记录单个事件"""
        event = AnalyticsEvent(
            id=str(uuid4()),
            event_name=event_name,
            event_category=event_category,
            timestamp=timestamp or datetime.utcnow(),
            user_id=user_id,
            session_id=session_id,
            device_id=device_id,
            device_type=device_type,
            app_version=app_version,
            properties=properties or {},
            source=source,
        )
        self.db.add(event)
        await self.db.flush()
        return event

    async def track_events_batch(
        self,
        events: List[dict],
        user_id: Optional[str] = None,
    ) -> int:
        """批量记录事件"""
        count = 0
        for event_data in events:
            event = AnalyticsEvent(
                id=str(uuid4()),
                event_name=event_data.get("event_name"),
                event_category=event_data.get("event_category", "user_behavior"),
                timestamp=datetime.fromisoformat(event_data["timestamp"].replace("Z", "+00:00"))
                    if event_data.get("timestamp") else datetime.utcnow(),
                user_id=event_data.get("user_id") or user_id,
                session_id=event_data.get("session_id"),
                device_id=event_data.get("device_id"),
                device_type=event_data.get("device_type"),
                app_version=event_data.get("app_version"),
                properties=event_data.get("properties", {}),
                source=event_data.get("source", "client"),
            )
            self.db.add(event)
            count += 1

        await self.db.flush()
        return count

    async def get_dau(self, target_date: Optional[date] = None) -> int:
        """获取日活跃用户数"""
        target_date = target_date or date.today()
        start_dt = datetime.combine(target_date, datetime.min.time())
        end_dt = datetime.combine(target_date + timedelta(days=1), datetime.min.time())

        result = await self.db.execute(
            select(func.count(distinct(AnalyticsEvent.user_id))).where(
                and_(
                    AnalyticsEvent.timestamp >= start_dt,
                    AnalyticsEvent.timestamp < end_dt,
                    AnalyticsEvent.user_id.isnot(None),
                )
            )
        )
        return result.scalar() or 0

    async def get_mau(self, target_date: Optional[date] = None) -> int:
        """获取月活跃用户数"""
        target_date = target_date or date.today()
        start_dt = datetime.combine(target_date.replace(day=1), datetime.min.time())
        if target_date.month == 12:
            end_dt = datetime.combine(target_date.replace(year=target_date.year + 1, month=1, day=1), datetime.min.time())
        else:
            end_dt = datetime.combine(target_date.replace(month=target_date.month + 1, day=1), datetime.min.time())

        result = await self.db.execute(
            select(func.count(distinct(AnalyticsEvent.user_id))).where(
                and_(
                    AnalyticsEvent.timestamp >= start_dt,
                    AnalyticsEvent.timestamp < end_dt,
                    AnalyticsEvent.user_id.isnot(None),
                )
            )
        )
        return result.scalar() or 0

    async def get_new_users_count(self, target_date: Optional[date] = None) -> int:
        """获取新注册用户数"""
        target_date = target_date or date.today()
        start_dt = datetime.combine(target_date, datetime.min.time())
        end_dt = datetime.combine(target_date + timedelta(days=1), datetime.min.time())

        result = await self.db.execute(
            select(func.count(User.id)).where(
                and_(
                    User.created_at >= start_dt,
                    User.created_at < end_dt,
                )
            )
        )
        return result.scalar() or 0

    async def get_event_count(
        self,
        event_name: str,
        start_date: Optional[date] = None,
        end_date: Optional[date] = None,
    ) -> int:
        """获取事件数量"""
        start_date = start_date or date.today()
        end_date = end_date or date.today()
        start_dt = datetime.combine(start_date, datetime.min.time())
        end_dt = datetime.combine(end_date + timedelta(days=1), datetime.min.time())

        result = await self.db.execute(
            select(func.count(AnalyticsEvent.id)).where(
                and_(
                    AnalyticsEvent.event_name == event_name,
                    AnalyticsEvent.timestamp >= start_dt,
                    AnalyticsEvent.timestamp < end_dt,
                )
            )
        )
        return result.scalar() or 0

    async def get_events(
        self,
        event_name: Optional[str] = None,
        event_category: Optional[str] = None,
        user_id: Optional[str] = None,
        start_date: Optional[date] = None,
        end_date: Optional[date] = None,
        limit: int = 100,
        offset: int = 0,
    ) -> List[AnalyticsEvent]:
        """查询事件列表"""
        query = select(AnalyticsEvent)

        conditions = []
        if event_name:
            if event_name.endswith(".*"):
                prefix = event_name[:-2]
                conditions.append(AnalyticsEvent.event_name.like(f"{prefix}%"))
            else:
                conditions.append(AnalyticsEvent.event_name == event_name)

        if event_category:
            conditions.append(AnalyticsEvent.event_category == event_category)

        if user_id:
            conditions.append(AnalyticsEvent.user_id == user_id)

        if start_date:
            start_dt = datetime.combine(start_date, datetime.min.time())
            conditions.append(AnalyticsEvent.timestamp >= start_dt)

        if end_date:
            end_dt = datetime.combine(end_date + timedelta(days=1), datetime.min.time())
            conditions.append(AnalyticsEvent.timestamp < end_dt)

        if conditions:
            query = query.where(and_(*conditions))

        query = query.order_by(AnalyticsEvent.timestamp.desc()).limit(limit).offset(offset)

        result = await self.db.execute(query)
        return list(result.scalars().all())

    async def get_dashboard_overview(self) -> dict:
        """获取仪表板概览数据"""
        today = date.today()
        yesterday = today - timedelta(days=1)

        # 今日数据
        dau_today = await self.get_dau(today)
        dau_yesterday = await self.get_dau(yesterday)

        mau = await self.get_mau(today)

        new_users_today = await self.get_new_users_count(today)

        # 总用户数
        total_users_result = await self.db.execute(select(func.count(User.id)))
        total_users = total_users_result.scalar() or 0

        # 已验证邮箱的用户数
        verified_users_result = await self.db.execute(
            select(func.count(User.id)).where(User.email_verified == True)
        )
        verified_users = verified_users_result.scalar() or 0

        # 计算变化率
        dau_change = ((dau_today - dau_yesterday) / dau_yesterday * 100) if dau_yesterday > 0 else 0

        return {
            "dau": dau_today,
            "dau_change": round(dau_change, 2),
            "mau": mau,
            "new_users_today": new_users_today,
            "total_users": total_users,
            "verified_users": verified_users,
            "email_verification_rate": round(verified_users / total_users * 100, 2) if total_users > 0 else 0,
        }

    async def get_trends(self, days: int = 30) -> dict:
        """获取趋势数据"""
        today = date.today()
        dates = []
        dau_list = []

        for i in range(days - 1, -1, -1):
            target_date = today - timedelta(days=i)
            dates.append(target_date.isoformat())
            dau = await self.get_dau(target_date)
            dau_list.append(dau)

        return {
            "dates": dates,
            "dau": dau_list,
        }

    async def update_daily_stats(self, target_date: Optional[date] = None) -> AnalyticsDailyStat:
        """更新日聚合统计（定时任务调用）"""
        target_date = target_date or date.today()

        # 查找或创建记录
        result = await self.db.execute(
            select(AnalyticsDailyStat).where(AnalyticsDailyStat.stat_date == target_date)
        )
        stat = result.scalar_one_or_none()

        if not stat:
            stat = AnalyticsDailyStat(stat_date=target_date)
            self.db.add(stat)

        # 更新统计数据
        stat.dau = await self.get_dau(target_date)
        stat.new_users = await self.get_new_users_count(target_date)
        stat.lock_triggered_count = await self.get_event_count("scheduler.lock_triggered", target_date, target_date)
        stat.unlock_success_count = await self.get_event_count("lock.unlock_success", target_date, target_date)
        stat.email_sent_count = await self.get_event_count("email.password_sent", target_date, target_date)
        stat.email_failed_count = await self.get_event_count("email.password_failed", target_date, target_date)

        await self.db.flush()
        return stat
