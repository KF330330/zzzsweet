"""数据分析模型"""
from datetime import datetime, date
from typing import Optional, List, Literal, Dict

from pydantic import BaseModel, Field


# ========== 事件上报 ==========

class EventData(BaseModel):
    """单个事件数据"""
    event_name: str = Field(..., max_length=100, description="事件名称，如 lock.unlock_success")
    event_category: Literal["user_behavior", "system_event", "error_event"] = Field(
        default="user_behavior",
        description="事件类别"
    )
    timestamp: Optional[str] = Field(None, description="事件时间，ISO 8601 格式")
    session_id: Optional[str] = Field(None, max_length=36)
    device_id: Optional[str] = Field(None)
    device_type: Optional[str] = Field(None, max_length=20)
    app_version: Optional[str] = Field(None, max_length=20)
    properties: Optional[dict] = Field(default_factory=dict, description="事件属性")


class EventsBatchRequest(BaseModel):
    """批量事件上报请求"""
    events: List[EventData] = Field(..., min_length=1, max_length=100)


class EventsBatchResponse(BaseModel):
    """批量事件上报响应"""
    accepted: int = Field(..., description="成功接收的事件数")


# ========== 仪表板 ==========

class DashboardOverview(BaseModel):
    """仪表板概览"""
    dau: int = Field(..., description="日活跃用户")
    dau_change: float = Field(..., description="DAU 环比变化(%)")
    mau: int = Field(..., description="月活跃用户")
    new_users_today: int = Field(..., description="今日新注册")
    total_users: int = Field(..., description="总用户数")
    verified_users: int = Field(..., description="已验证邮箱用户数")
    email_verification_rate: float = Field(..., description="邮箱验证率(%)")


class TrendsData(BaseModel):
    """趋势数据"""
    dates: List[str] = Field(..., description="日期列表")
    dau: List[int] = Field(..., description="DAU 列表")


# ========== 事件查询 ==========

class EventItem(BaseModel):
    """事件列表项"""
    id: str
    event_name: str
    event_category: str
    timestamp: datetime
    user_id: Optional[str]
    device_type: Optional[str]
    app_version: Optional[str]
    properties: dict
    source: str

    class Config:
        from_attributes = True


class EventsListResponse(BaseModel):
    """事件列表响应"""
    events: List[EventItem]
    total: int
    has_more: bool


# ========== 用户管理 ==========

class UserListItem(BaseModel):
    """用户列表项"""
    id: str
    email: str
    email_verified: bool
    is_active: bool
    created_at: datetime
    last_active_at: Optional[datetime] = None
    device_count: int = 0

    class Config:
        from_attributes = True


class UsersListResponse(BaseModel):
    """用户列表响应"""
    users: List[UserListItem]
    total: int
    page: int
    limit: int


class UserDetail(BaseModel):
    """用户详情"""
    id: str
    email: str
    email_verified: bool
    is_active: bool
    created_at: datetime

    # 设置
    lock_start_time: Optional[str] = None
    lock_end_time: Optional[str] = None
    lock_enabled: bool = False
    trusted_email: Optional[str] = None
    timezone: str = "UTC"

    # 设备
    devices: List[dict] = []

    # 最近事件
    recent_events: List[EventItem] = []

    class Config:
        from_attributes = True


# ========== 官网数据 ==========

class WebsiteOverview(BaseModel):
    """官网数据概览"""
    date: str = Field(..., description="日期")
    uv: int = Field(..., description="独立访客数")
    uv_change: float = Field(..., description="UV 环比变化(%)")
    pv: int = Field(..., description="页面浏览量")
    pv_change: float = Field(..., description="PV 环比变化(%)")
    sessions: int = Field(..., description="会话数")
    downloads: int = Field(..., description="下载点击总数")
    download_intel: int = Field(..., description="Intel 芯片下载数")
    download_arm: int = Field(..., description="ARM 芯片下载数")
    download_rate: float = Field(..., description="下载转化率(%)")
    traffic_sources: Dict[str, int] = Field(default_factory=dict, description="今日来源分布（direct/organic_search/social/referral）")
    geo_stats: Dict[str, int] = Field(default_factory=dict, description="今日地理分布（国家代码 → PV）")


class WebsiteTrendsData(BaseModel):
    """官网趋势数据"""
    dates: List[str] = Field(..., description="日期列表")
    uv: List[int] = Field(..., description="UV 列表")
    pv: List[int] = Field(..., description="PV 列表")
    downloads: List[int] = Field(..., description="下载点击列表")


class WebsiteSyncResult(BaseModel):
    """官网数据聚合结果"""
    stats: Optional[dict] = Field(None, description="今日自建统计聚合结果")
