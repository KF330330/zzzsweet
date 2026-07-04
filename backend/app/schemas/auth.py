"""认证相关 Schema"""
from datetime import datetime
from typing import Optional

from pydantic import BaseModel, EmailStr, Field


class UserCreate(BaseModel):
    """用户注册请求"""
    email: EmailStr
    password: str = Field(..., min_length=6, max_length=128)


class UserLogin(BaseModel):
    """用户登录请求"""
    email: EmailStr
    password: str


class UserResponse(BaseModel):
    """用户信息响应"""
    id: str
    email: str
    email_verified: bool
    created_at: datetime

    class Config:
        from_attributes = True


class TokenResponse(BaseModel):
    """Token 响应"""
    access_token: str
    refresh_token: str
    token_type: str = "bearer"
    expires_in: int  # 秒


class RefreshTokenRequest(BaseModel):
    """刷新 Token 请求"""
    refresh_token: str


class VerifyEmailRequest(BaseModel):
    """邮箱验证请求"""
    code: str = Field(..., min_length=6, max_length=6)


class ResendVerifyRequest(BaseModel):
    """重发验证邮件请求"""
    email: EmailStr


class ForgotPasswordRequest(BaseModel):
    """忘记密码请求"""
    email: EmailStr


class ResetPasswordRequest(BaseModel):
    """重置密码请求"""
    email: EmailStr
    code: str = Field(..., min_length=6, max_length=6)
    new_password: str = Field(..., min_length=6, max_length=128)


class LogoutChallengeRequest(BaseModel):
    """登录态恢复授权码 - 申请：客户端 token 失效时无鉴权调用，让信任邮箱收到一个 6 位授权码"""
    email: EmailStr


class LogoutVerifyRequest(BaseModel):
    """登录态恢复授权码 - 验证：信任人提供码后，用户凭码换回新 token，绕过完整重新登录"""
    email: EmailStr
    code: str = Field(..., min_length=6, max_length=6)
