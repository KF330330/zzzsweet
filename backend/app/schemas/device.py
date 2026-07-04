"""设备相关 Schema（卸载防护）"""
from pydantic import BaseModel, Field


class UninstallVerifyRequest(BaseModel):
    """卸载验证码校验请求"""
    code: str = Field(..., min_length=6, max_length=6)
