"""管理后台 - 仪表板路由"""
from datetime import date
from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.database import get_db
from app.schemas.common import APIResponse
from app.schemas.analytics import (
    DashboardOverview,
    TrendsData,
    WebsiteOverview,
    WebsiteTrendsData,
    WebsiteSyncResult,
)
from app.services.analytics import AnalyticsService
from app.services.website_analytics import WebsiteAnalyticsService
from app.routers.admin.auth import require_admin

router = APIRouter(prefix="/dashboard", tags=["仪表板"])


@router.get("/overview", response_model=APIResponse[DashboardOverview])
async def get_dashboard_overview(
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取仪表板概览数据

    包含 DAU、MAU、新用户数、邮箱验证率等核心指标。
    """
    analytics_service = AnalyticsService(db)
    data = await analytics_service.get_dashboard_overview()
    return APIResponse(data=DashboardOverview(**data))


@router.get("/trends", response_model=APIResponse[TrendsData])
async def get_dashboard_trends(
    days: int = 30,
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取趋势数据

    返回指定天数内的 DAU 趋势。
    """
    if days < 1 or days > 90:
        days = 30

    analytics_service = AnalyticsService(db)
    data = await analytics_service.get_trends(days)
    return APIResponse(data=TrendsData(**data))


# ========== 官网数据接口 ==========


@router.get("/website/overview", response_model=APIResponse[WebsiteOverview])
async def get_website_overview(
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取官网数据概览

    包含今日 UV、PV、下载点击数等核心指标。
    """
    service = WebsiteAnalyticsService(db)
    data = await service.get_website_overview()
    return APIResponse(data=WebsiteOverview(**data))


@router.get("/website/trends", response_model=APIResponse[WebsiteTrendsData])
async def get_website_trends(
    days: int = Query(default=30, ge=1, le=90, description="天数"),
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    获取官网趋势数据

    返回指定天数内的 UV、PV、下载点击趋势。
    """
    service = WebsiteAnalyticsService(db)
    data = await service.get_website_trends(days)
    return APIResponse(data=WebsiteTrendsData(**data))


@router.post("/website/sync", response_model=APIResponse[WebsiteSyncResult])
async def sync_website_data(
    db: AsyncSession = Depends(get_db),
    admin_email: str = Depends(require_admin),
):
    """
    手动聚合今日官网统计

    立即从 website_events 原始事件重算今日自建统计（平时由定时任务每 10 分钟自动跑）。
    """
    from app.services.website_tracking import WebsiteTrackingService, cn_today

    service = WebsiteTrackingService(db)
    stat = await service.aggregate_day(cn_today())
    await db.commit()

    result = {"stats": None}
    if stat:
        result["stats"] = {
            "uv": stat.unique_visitors,
            "pv": stat.page_views,
            "downloads": stat.download_clicks,
        }

    return APIResponse(data=WebsiteSyncResult(**result))
