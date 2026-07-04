"""设置相关 Schema"""
from datetime import time
from typing import Optional, List

from pydantic import BaseModel, EmailStr, Field


class SettingsResponse(BaseModel):
    """设置响应"""
    lock_start_time: str  # "23:00" 格式
    lock_end_time: str  # "07:00" 格式
    enabled: bool
    trusted_email: Optional[str] = None  # 可选，用户稍后配置
    timezone: str
    motivational_quotes: List[str]

    class Config:
        from_attributes = True


class SettingsUpdate(BaseModel):
    """设置更新请求"""
    lock_start_time: Optional[str] = Field(None, pattern=r"^\d{2}:\d{2}$")
    lock_end_time: Optional[str] = Field(None, pattern=r"^\d{2}:\d{2}$")
    enabled: Optional[bool] = None
    trusted_email: Optional[EmailStr] = None
    timezone: Optional[str] = None
    motivational_quotes: Optional[List[str]] = None

    # 验证码（修改关键设置时需要）
    verification_code: Optional[str] = Field(None, min_length=6, max_length=6)


class RequestCodeRequest(BaseModel):
    """请求验证码"""
    type: str = Field(..., pattern=r"^(settings_change|password_reset)$")
    # 目标邮箱（首次设置信任邮箱时，发送到新邮箱验证）
    target_email: Optional[EmailStr] = None


class VerifyCodeRequest(BaseModel):
    """验证验证码"""
    code: str = Field(..., min_length=6, max_length=6)
    type: str = Field(..., pattern=r"^(settings_change|password_reset)$")
