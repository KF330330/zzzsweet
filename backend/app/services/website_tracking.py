"""官网第一方统计：事件入库 + 按天聚合

数据流：官网 JS sendBeacon → POST /api/v1/track/web → website_events（原始）
       → 聚合任务按中国时区自然日汇总 → website_daily_stats(source='self')

聚合是"从原始事件全量重算当天"，幂等，可随时重跑。
"""
import re
from datetime import date, datetime, time, timedelta
from typing import Optional
from urllib.parse import urlparse
import logging

from sqlalchemy import select, and_, func, delete
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.website_event import WebsiteEvent
from app.models.website_stats import WebsiteDailyStat

logger = logging.getLogger(__name__)

# 事件白名单（与官网 JS 对齐）
ALLOWED_EVENTS = {
    "page_view",
    "download_click",
    "cta_click",
    "scroll_depth",
    "outbound_click",
    "language_switch",
}

# 爬虫/工具 UA 过滤
_BOT_UA_RE = re.compile(
    r"bot|spider|crawl|slurp|curl|wget|python-requests|httpclient|headless|phantom|selenium|scrapy",
    re.IGNORECASE,
)

# 搜索引擎 / 社交平台域名分类
_SEARCH_HOSTS = (
    "google.", "bing.", "baidu.", "sogou.", "so.com", "sm.cn",
    "duckduckgo.", "yandex.", "search.yahoo.",
)
_SOCIAL_HOSTS = (
    "twitter.", "x.com", "t.co", "facebook.", "weibo.", "zhihu.",
    "xiaohongshu.", "bilibili.", "juejin.", "v2ex.", "reddit.",
    "producthunt.", "news.ycombinator.com", "github.", "linkedin.",
    "douyin.", "sspai.", "appinn.",
)

# 中国时区偏移（官网受众以国内为主，统计口径用北京时间自然日）
_CN_UTC_OFFSET = timedelta(hours=8)

# geoip2fast 惰性单例（数据文件加载一次进内存）
_geoip = None
_geoip_failed = False


def _get_geoip():
    global _geoip, _geoip_failed
    if _geoip is None and not _geoip_failed:
        try:
            from geoip2fast import GeoIP2Fast
            _geoip = GeoIP2Fast()
        except Exception as e:
            _geoip_failed = True
            logger.warning(f"geoip2fast 初始化失败，地理维度降级为空: {e}")
    return _geoip


def is_bot(user_agent: str) -> bool:
    """空 UA 或命中爬虫特征 → 丢弃"""
    if not user_agent:
        return True
    return bool(_BOT_UA_RE.search(user_agent))


def lookup_country(ip: str) -> Optional[str]:
    """IP → ISO 国家代码；内网/未知返回 None"""
    g = _get_geoip()
    if not g or not ip:
        return None
    try:
        code = g.lookup(ip).country_code
        return code if code and code != "--" else None
    except Exception:
        return None


def classify_referrer(referrer: Optional[str]) -> tuple[Optional[str], str]:
    """referrer URL → (来源域名, 分类桶 direct/organic_search/social/referral)"""
    if not referrer:
        return None, "direct"
    try:
        host = (urlparse(referrer).hostname or "").lower()
    except Exception:
        return None, "direct"
    if not host or host in ("zzzsweet.com", "www.zzzsweet.com"):
        # 站内跳转不算外部来源
        return None, "direct"
    if any(h in host for h in _SEARCH_HOSTS):
        return host, "organic_search"
    if any(h in host for h in _SOCIAL_HOSTS):
        return host, "social"
    return host, "referral"


def cn_today() -> date:
    """当前北京时间对应的日期"""
    return (datetime.utcnow() + _CN_UTC_OFFSET).date()


def _cn_day_window_utc(target_date: date) -> tuple[datetime, datetime]:
    """北京时间自然日 → UTC 时间窗口 [start, end)"""
    start = datetime.combine(target_date, time.min) - _CN_UTC_OFFSET
    return start, start + timedelta(hours=24)


class WebsiteTrackingService:
    """官网第一方统计服务"""

    def __init__(self, db: AsyncSession):
        self.db = db

    def add_event(
        self,
        event_name: str,
        page: Optional[str],
        visitor_id: Optional[str],
        session_id: Optional[str],
        referrer: Optional[str],
        props: Optional[dict],
        client_ip: str,
    ) -> None:
        """入库一条原始事件（调用方负责 commit）"""
        referrer_host, source_bucket = classify_referrer(referrer)
        self.db.add(
            WebsiteEvent(
                event_name=event_name,
                page=(page or "")[:255] or None,
                visitor_id=(visitor_id or "")[:64] or None,
                session_id=(session_id or "")[:64] or None,
                referrer_host=referrer_host[:255] if referrer_host else None,
                source_bucket=source_bucket,
                country=lookup_country(client_ip),
                props=props or {},
            )
        )

    # ==================== 按天聚合 ====================

    async def aggregate_day(self, target_date: date) -> Optional[WebsiteDailyStat]:
        """从原始事件全量重算某个自然日（北京时间），upsert 到 website_daily_stats(source='self')"""
        start_utc, end_utc = _cn_day_window_utc(target_date)
        in_window = and_(
            WebsiteEvent.created_at >= start_utc,
            WebsiteEvent.created_at < end_utc,
        )
        is_pv = and_(in_window, WebsiteEvent.event_name == "page_view")
        is_dl = and_(in_window, WebsiteEvent.event_name == "download_click")

        page_views = (await self.db.execute(
            select(func.count()).select_from(WebsiteEvent).where(is_pv)
        )).scalar() or 0

        unique_visitors = (await self.db.execute(
            select(func.count(func.distinct(WebsiteEvent.visitor_id)))
            .where(and_(in_window, WebsiteEvent.visitor_id.is_not(None)))
        )).scalar() or 0

        sessions = (await self.db.execute(
            select(func.count(func.distinct(WebsiteEvent.session_id)))
            .where(and_(in_window, WebsiteEvent.session_id.is_not(None)))
        )).scalar() or 0

        download_clicks = (await self.db.execute(
            select(func.count()).select_from(WebsiteEvent).where(is_dl)
        )).scalar() or 0

        # 芯片分布（props->>'chip_type'）
        chip_rows = (await self.db.execute(
            select(WebsiteEvent.props.op("->>")("chip_type"), func.count())
            .where(is_dl)
            .group_by(WebsiteEvent.props.op("->>")("chip_type"))
        )).all()
        download_arm = sum(c for chip, c in chip_rows if chip == "arm64")
        download_intel = sum(c for chip, c in chip_rows if chip == "intel")

        # 来源分布（按 page_view）
        source_rows = (await self.db.execute(
            select(WebsiteEvent.source_bucket, func.count())
            .where(is_pv)
            .group_by(WebsiteEvent.source_bucket)
        )).all()
        traffic_sources = {bucket or "direct": c for bucket, c in source_rows}

        # 页面分布（按 page_view）
        page_rows = (await self.db.execute(
            select(WebsiteEvent.page, func.count())
            .where(is_pv)
            .group_by(WebsiteEvent.page)
            .order_by(func.count().desc())
            .limit(30)
        )).all()
        page_stats = {p or "unknown": c for p, c in page_rows}

        # 地理分布（按 page_view）
        geo_rows = (await self.db.execute(
            select(WebsiteEvent.country, func.count())
            .where(and_(is_pv, WebsiteEvent.country.is_not(None)))
            .group_by(WebsiteEvent.country)
            .order_by(func.count().desc())
            .limit(50)
        )).all()
        geo_stats = {country: c for country, c in geo_rows}

        # upsert
        result = await self.db.execute(
            select(WebsiteDailyStat).where(
                and_(
                    WebsiteDailyStat.stat_date == target_date,
                    WebsiteDailyStat.source == "self",
                )
            )
        )
        stat = result.scalar_one_or_none()
        if not stat:
            if page_views == 0 and unique_visitors == 0 and download_clicks == 0:
                return None  # 当天无数据且无历史记录，不落空行
            stat = WebsiteDailyStat(stat_date=target_date, source="self")
            self.db.add(stat)

        stat.page_views = page_views
        stat.unique_visitors = unique_visitors
        stat.sessions = sessions
        stat.download_clicks = download_clicks
        stat.download_intel = download_intel
        stat.download_arm = download_arm
        stat.traffic_sources = traffic_sources
        stat.page_stats = page_stats
        stat.geo_stats = geo_stats

        await self.db.flush()
        return stat

    async def cleanup_old_events(self, keep_days: int = 90) -> int:
        """删除超过保留期的原始事件（日聚合结果已固化在 website_daily_stats）"""
        cutoff = datetime.utcnow() - timedelta(days=keep_days)
        result = await self.db.execute(
            delete(WebsiteEvent).where(WebsiteEvent.created_at < cutoff)
        )
        return result.rowcount or 0
