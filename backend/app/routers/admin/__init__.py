"""管理后台路由"""
from fastapi import APIRouter

from app.routers.admin.auth import router as auth_router
from app.routers.admin.dashboard import router as dashboard_router
from app.routers.admin.users import router as users_router
from app.routers.admin.events import router as events_router

# 创建管理后台主路由
admin_router = APIRouter(prefix="/admin", tags=["管理后台"])

# 注册子路由
admin_router.include_router(auth_router)
admin_router.include_router(dashboard_router)
admin_router.include_router(users_router)
admin_router.include_router(events_router)

__all__ = ["admin_router"]
