"""API 路由"""
from app.routers.auth import router as auth_router
from app.routers.settings import router as settings_router
from app.routers.password import router as password_router
from app.routers.diary import router as diary_router
from app.routers.analytics import router as analytics_router
from app.routers.admin import admin_router
from app.routers.device import router as device_router
from app.routers.track import router as track_router

__all__ = [
    "auth_router",
    "settings_router",
    "password_router",
    "diary_router",
    "analytics_router",
    "admin_router",
    "device_router",
    "track_router",
]
