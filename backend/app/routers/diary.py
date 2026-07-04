"""日记路由"""
import uuid
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, status, UploadFile, File, Request
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.config import get_settings
from app.database import get_db
from app.models import User
from app.models.diary import Diary
from app.schemas.common import APIResponse
from app.schemas.diary import DiaryCreate, DiaryUpdate, DiaryResponse, DiaryListItem
from app.routers.deps import get_current_user

router = APIRouter(prefix="/diaries", tags=["日记"])

# 允许的图片类型 → 落盘扩展名
ALLOWED_IMAGE_TYPES = {
    "image/jpeg": "jpg",
    "image/png": "png",
    "image/webp": "webp",
    "image/heic": "heic",
    "image/heif": "heif",
}
MAX_IMAGE_BYTES = 10 * 1024 * 1024  # 10MB


@router.get("", response_model=APIResponse[list[DiaryListItem]])
async def list_diaries(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """获取日记列表"""
    result = await db.execute(
        select(Diary)
        .where(Diary.user_id == current_user.id)
        .order_by(Diary.updated_at.desc())
    )
    diaries = result.scalars().all()
    return APIResponse(data=[DiaryListItem.model_validate(d) for d in diaries])


@router.post("", response_model=APIResponse[DiaryResponse])
async def create_diary(
    diary_data: DiaryCreate,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """创建日记"""
    diary = Diary(
        user_id=current_user.id,
        title=diary_data.title,
        content=diary_data.content,
        images=diary_data.images,
    )
    db.add(diary)
    await db.commit()
    await db.refresh(diary)
    return APIResponse(data=DiaryResponse.model_validate(diary))


@router.post("/images", response_model=APIResponse[dict])
async def upload_diary_image(
    request: Request,
    file: UploadFile = File(...),
    current_user: User = Depends(get_current_user),
):
    """上传日记图片，返回可直接访问的绝对 URL（写入日记 images 数组）"""
    ext = ALLOWED_IMAGE_TYPES.get((file.content_type or "").lower())
    if not ext:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="仅支持 JPG/PNG/WEBP/HEIC 图片",
        )

    data = await file.read()
    if len(data) > MAX_IMAGE_BYTES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="图片不能超过 10MB",
        )

    settings = get_settings()
    user_dir = Path(settings.upload_dir) / "diary" / str(current_user.id)
    user_dir.mkdir(parents=True, exist_ok=True)
    filename = f"{uuid.uuid4().hex}.{ext}"
    (user_dir / filename).write_bytes(data)

    rel_path = f"/uploads/diary/{current_user.id}/{filename}"
    url = str(request.base_url).rstrip("/") + rel_path
    return APIResponse(data={"url": url})


@router.get("/{diary_id}", response_model=APIResponse[DiaryResponse])
async def get_diary(
    diary_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """获取单篇日记"""
    result = await db.execute(
        select(Diary).where(
            Diary.id == diary_id,
            Diary.user_id == current_user.id
        )
    )
    diary = result.scalar_one_or_none()
    if not diary:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="日记不存在",
        )
    return APIResponse(data=DiaryResponse.model_validate(diary))


@router.put("/{diary_id}", response_model=APIResponse[DiaryResponse])
async def update_diary(
    diary_id: str,
    diary_data: DiaryUpdate,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """更新日记"""
    result = await db.execute(
        select(Diary).where(
            Diary.id == diary_id,
            Diary.user_id == current_user.id
        )
    )
    diary = result.scalar_one_or_none()
    if not diary:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="日记不存在",
        )

    if diary_data.title is not None:
        diary.title = diary_data.title
    if diary_data.content is not None:
        diary.content = diary_data.content
    if diary_data.images is not None:
        diary.images = diary_data.images

    await db.commit()
    await db.refresh(diary)
    return APIResponse(data=DiaryResponse.model_validate(diary))


@router.delete("/{diary_id}", response_model=APIResponse[dict])
async def delete_diary(
    diary_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    """删除日记"""
    result = await db.execute(
        select(Diary).where(
            Diary.id == diary_id,
            Diary.user_id == current_user.id
        )
    )
    diary = result.scalar_one_or_none()
    if not diary:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="日记不存在",
        )

    await db.delete(diary)
    await db.commit()
    return APIResponse(data={"message": "日记已删除"})
