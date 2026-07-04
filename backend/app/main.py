"""ZzzSweet Backend API"""
import logging
import os
from contextlib import asynccontextmanager
from datetime import datetime, date, timedelta

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from sqlalchemy import text
from apscheduler.schedulers.asyncio import AsyncIOScheduler

from app.config import get_settings
from app.database import init_db, async_session

settings = get_settings()
logger = logging.getLogger(__name__)

# 全局调度器
scheduler = AsyncIOScheduler()


async def aggregate_website_today_task():
    """定时任务：聚合今日官网自建统计（website_events → website_daily_stats）"""
    try:
        from app.services.website_tracking import WebsiteTrackingService, cn_today
        async with async_session() as db:
            service = WebsiteTrackingService(db)
            await service.aggregate_day(cn_today())
            await db.commit()
    except Exception as e:
        logger.error(f"官网今日统计聚合任务失败: {e}")


async def finalize_website_yesterday_task():
    """定时任务：终算昨日官网统计 + 清理过期原始事件（凌晨执行）"""
    try:
        from app.services.website_tracking import WebsiteTrackingService, cn_today
        async with async_session() as db:
            service = WebsiteTrackingService(db)
            await service.aggregate_day(cn_today() - timedelta(days=1))
            removed = await service.cleanup_old_events()
            await db.commit()
            if removed:
                logger.info(f"官网原始事件清理: 删除 {removed} 条过期记录")
    except Exception as e:
        logger.error(f"官网昨日统计终算任务失败: {e}")


async def update_app_daily_stats_task():
    """定时任务：聚合昨日应用事件统计（analytics_daily_stats）"""
    try:
        from app.services.analytics import AnalyticsService
        async with async_session() as db:
            service = AnalyticsService(db)
            # update_daily_stats 内部只 flush，须由调用方 commit
            await service.update_daily_stats(date.today() - timedelta(days=1))
            await db.commit()
    except Exception as e:
        logger.error(f"应用日统计聚合任务失败: {e}")


@asynccontextmanager
async def lifespan(app: FastAPI):
    """应用生命周期"""
    # 启动时初始化数据库
    await init_db()

    # 启动定时任务
    # 每 10 分钟聚合一次今日官网自建统计
    scheduler.add_job(
        aggregate_website_today_task,
        'interval',
        minutes=10,
        id='website_self_today',
        replace_existing=True,
    )
    # 每天凌晨 2:10 终算昨日官网统计 + 清理过期原始事件
    scheduler.add_job(
        finalize_website_yesterday_task,
        'cron',
        hour=2,
        minute=10,
        id='website_self_finalize',
        replace_existing=True,
    )
    # 每天凌晨 2:30 聚合昨日应用事件统计
    scheduler.add_job(
        update_app_daily_stats_task,
        'cron',
        hour=2,
        minute=30,
        id='app_daily_stats',
        replace_existing=True,
    )
    scheduler.start()
    logger.info("定时任务调度器已启动")

    # 启动时立即聚合一次今日官网统计
    await aggregate_website_today_task()

    yield

    # 关闭时清理
    if scheduler.running:
        scheduler.shutdown()


# 根据环境配置 docs
docs_url = "/docs" if settings.debug else None
redoc_url = "/redoc" if settings.debug else None

app = FastAPI(
    title="ZzzSweet API",
    description="ZzzSweet 睡了么 - 帮助您养成健康的睡眠习惯",
    version="0.1.0",
    lifespan=lifespan,
    docs_url=docs_url,
    redoc_url=redoc_url,
)

# CORS 配置（从环境变量 CORS_ORIGINS 读取，逗号分隔）
allowed_origins = [o.strip() for o in settings.cors_origins.split(",") if o.strip()]
if settings.debug:
    allowed_origins.append("*")

app.add_middleware(
    CORSMiddleware,
    allow_origins=allowed_origins,
    allow_credentials=True,
    allow_methods=["GET", "POST", "PUT", "DELETE", "OPTIONS"],
    allow_headers=["*"],
)

# 静态托管上传文件（日记图片）。makedirs/check_dir 容错，避免 CI/本地无 /app 写权限时启动失败
try:
    os.makedirs(settings.upload_dir, exist_ok=True)
except OSError as e:
    logger.warning(f"创建上传目录失败（不影响启动）: {e}")
app.mount("/uploads", StaticFiles(directory=settings.upload_dir, check_dir=False), name="uploads")

# 延迟导入避免循环依赖
from app.routers import auth_router, settings_router, password_router, diary_router, analytics_router, admin_router, device_router, track_router

# 注册路由
app.include_router(auth_router, prefix="/api/v1")
app.include_router(settings_router, prefix="/api/v1")
app.include_router(password_router, prefix="/api/v1")
app.include_router(diary_router, prefix="/api/v1")
app.include_router(analytics_router, prefix="/api/v1")
app.include_router(admin_router, prefix="/api/v1")
app.include_router(device_router, prefix="/api/v1")
app.include_router(track_router, prefix="/api/v1")


@app.get("/")
async def root():
    """根路径"""
    return {
        "name": settings.app_name,
        "version": "0.1.0",
        "status": "running",
    }


@app.get("/health")
async def health_check():
    """健康检查"""
    health = {
        "status": "healthy",
        "timestamp": datetime.utcnow().isoformat(),
        "checks": {}
    }

    # 检查数据库连接
    try:
        async with async_session() as session:
            await session.execute(text("SELECT 1"))
        health["checks"]["database"] = "ok"
    except Exception as e:
        health["status"] = "unhealthy"
        health["checks"]["database"] = f"error: {str(e)}"

    return health
