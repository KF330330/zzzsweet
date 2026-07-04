"""日记 Schema"""
from datetime import datetime
from typing import Optional, List

from pydantic import BaseModel, Field


class DiaryCreate(BaseModel):
    """创建日记"""
    title: str
    content: str = ""
    images: List[str] = Field(default_factory=list)


class DiaryUpdate(BaseModel):
    """更新日记"""
    title: Optional[str] = None
    content: Optional[str] = None
    images: Optional[List[str]] = None


class DiaryResponse(BaseModel):
    """日记响应"""
    id: str
    title: str
    content: str
    images: List[str] = Field(default_factory=list)
    created_at: datetime
    updated_at: datetime

    class Config:
        from_attributes = True


class DiaryListItem(BaseModel):
    """日记列表项（不含正文，含图片用于列表缩略图）"""
    id: str
    title: str
    images: List[str] = Field(default_factory=list)
    created_at: datetime
    updated_at: datetime

    class Config:
        from_attributes = True
