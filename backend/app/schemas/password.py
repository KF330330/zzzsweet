"""密码相关 Schema"""
from datetime import datetime, date
from typing import Optional

from pydantic import BaseModel, Field


class PasswordStatusResponse(BaseModel):
    """密码状态响应"""
    date: str  # "2024-01-15" 格式
    is_sent: bool
    sent_at: Optional[datetime] = None
    retry_count: int
    can_retry: bool


class PasswordVerifyRequest(BaseModel):
    """密码验证请求"""
    password: str = Field(..., min_length=6, max_length=6, pattern=r"^\d{6}$")


class PasswordVerifyResponse(BaseModel):
    """密码验证响应"""
    success: bool
    message: str
    failed_attempts: int = 0
    is_locked: bool = False
    remaining_seconds: int = 0


class PasswordResendRequest(BaseModel):
    """重发密码请求"""
    pass  # 无需参数，使用当前日期
