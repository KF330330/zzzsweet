"""管理员认证路由"""
from datetime import datetime, timedelta
from typing import Optional

from fastapi import APIRouter, HTTPException, status, Depends
from pydantic import BaseModel, EmailStr
import jwt

from app.config import get_settings
from app.utils.security import verify_password

settings = get_settings()

router = APIRouter(tags=["管理员认证"])


class AdminLoginRequest(BaseModel):
    """管理员登录请求"""
    email: EmailStr
    password: str


class AdminTokenResponse(BaseModel):
    """管理员 Token 响应"""
    access_token: str
    token_type: str = "bearer"
    expires_in: int


def create_admin_token(email: str) -> str:
    """创建管理员 JWT Token"""
    expire = datetime.utcnow() + timedelta(hours=24)
    payload = {
        "sub": email,
        "type": "admin",
        "exp": expire,
    }
    return jwt.encode(payload, settings.jwt_secret_key, algorithm=settings.jwt_algorithm)


def verify_admin_token(token: str) -> Optional[str]:
    """验证管理员 Token"""
    try:
        payload = jwt.decode(token, settings.jwt_secret_key, algorithms=[settings.jwt_algorithm])
        if payload.get("type") != "admin":
            return None
        return payload.get("sub")
    except jwt.PyJWTError:
        return None


async def get_admin_user(authorization: str = Depends(lambda: None)):
    """获取当前管理员（依赖注入）"""
    # 从 Header 中提取 Bearer token
    from fastapi import Request
    from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials

    security = HTTPBearer()

    async def _get_admin(credentials: HTTPAuthorizationCredentials = Depends(security)):
        token = credentials.credentials
        email = verify_admin_token(token)
        if not email:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="无效的管理员凭证",
            )
        # 验证是否是配置的管理员
        if email != settings.admin_email:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="无管理员权限",
            )
        return email

    return _get_admin


# 简化版：使用函数依赖
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials

security = HTTPBearer()


async def require_admin(credentials: HTTPAuthorizationCredentials = Depends(security)) -> str:
    """要求管理员权限"""
    token = credentials.credentials
    email = verify_admin_token(token)
    if not email:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="无效的管理员凭证",
        )
    # 验证是否是配置的管理员
    if email != settings.admin_email:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="无管理员权限",
        )
    return email


@router.post("/auth/login", response_model=AdminTokenResponse)
async def admin_login(request: AdminLoginRequest):
    """
    管理员登录

    使用配置的管理员邮箱和密码登录，获取管理后台访问 Token。
    """
    # 验证管理员凭证
    if request.email != settings.admin_email:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="邮箱或密码错误",
        )

    if not verify_password(request.password, settings.admin_password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="邮箱或密码错误",
        )

    # 创建 Token
    token = create_admin_token(request.email)

    return AdminTokenResponse(
        access_token=token,
        expires_in=86400,  # 24 小时
    )


@router.get("/auth/me")
async def admin_me(admin_email: str = Depends(require_admin)):
    """获取当前管理员信息"""
    return {
        "success": True,
        "data": {
            "email": admin_email,
            "role": "admin",
        }
    }
