"""日记图片上传处理器单测（不连数据库）。

直接 await 调用 routers.diary.upload_diary_image，绕过 Depends/DB，
覆盖：合法图片落盘+绝对URL、非图片类型拒绝、超限拒绝、UUID 文件名、内容一致。
整库 CRUD（带 images）与 init_db 列迁移由 CI（真 Postgres）覆盖。
"""
import asyncio
import io
import os
import types
from pathlib import Path

import pytest

# 让 app.database 的 engine 构造满意（lazy，不会真连接）
os.environ.setdefault("DATABASE_URL", "postgresql+asyncpg://u:p@localhost:5432/x")

from fastapi import HTTPException, UploadFile  # noqa: E402
from starlette.datastructures import Headers  # noqa: E402
from starlette.requests import Request  # noqa: E402

from app.routers import diary as diary_router  # noqa: E402


def _make_request() -> Request:
    scope = {
        "type": "http",
        "http_version": "1.1",
        "method": "POST",
        "scheme": "http",
        "server": ("testserver", 8000),
        "path": "/api/v1/diaries/images",
        "root_path": "",
        "query_string": b"",
        "headers": [],
    }
    return Request(scope)


def _make_upload(data: bytes, content_type: str, filename: str = "photo.jpg") -> UploadFile:
    return UploadFile(
        io.BytesIO(data),
        filename=filename,
        headers=Headers({"content-type": content_type}),
    )


def _call(tmp_dir: str, upload: UploadFile, user_id: str = "user-123"):
    """patch upload_dir 后调用处理器，返回其结果（或抛 HTTPException）。"""
    diary_router.get_settings = lambda: types.SimpleNamespace(upload_dir=tmp_dir)  # type: ignore
    current_user = types.SimpleNamespace(id=user_id)
    return asyncio.run(
        diary_router.upload_diary_image(_make_request(), upload, current_user)
    )


@pytest.mark.parametrize(
    "content_type,ext",
    [("image/jpeg", "jpg"), ("image/png", "png"), ("image/webp", "webp"), ("image/heic", "heic")],
)
def test_valid_image_saved_and_absolute_url(tmp_path, content_type, ext):
    data = b"\xff\xd8\xff\xe0fake-image-bytes"
    resp = _call(str(tmp_path), _make_upload(data, content_type))

    url = resp.data["url"]
    # 绝对 URL，含用户隔离目录
    assert url.startswith("http://testserver:8000/uploads/diary/user-123/")
    assert url.endswith(f".{ext}")

    # 文件确实落盘到 {upload_dir}/diary/<uid>/，且内容一致
    user_dir = tmp_path / "diary" / "user-123"
    files = list(user_dir.iterdir())
    assert len(files) == 1
    saved = files[0]
    assert saved.suffix == f".{ext}"
    assert saved.read_bytes() == data


def test_filename_is_uuid_not_original(tmp_path):
    resp = _call(str(tmp_path), _make_upload(b"x", "image/jpeg", filename="MY-SECRET-NAME.jpg"))
    # 不暴露原始文件名（UUID 化），URL 里也不含原名
    assert "MY-SECRET-NAME" not in resp.data["url"]
    stem = Path(resp.data["url"]).stem
    assert len(stem) == 32 and all(c in "0123456789abcdef" for c in stem)


def test_reject_non_image_content_type(tmp_path):
    with pytest.raises(HTTPException) as exc:
        _call(str(tmp_path), _make_upload(b"%PDF-1.4", "application/pdf", filename="x.pdf"))
    assert exc.value.status_code == 400
    # 没有任何文件落盘
    assert not (tmp_path / "diary").exists()


def test_reject_oversize_image(tmp_path):
    too_big = b"\x00" * (diary_router.MAX_IMAGE_BYTES + 1)
    with pytest.raises(HTTPException) as exc:
        _call(str(tmp_path), _make_upload(too_big, "image/jpeg"))
    assert exc.value.status_code == 400


def test_at_size_limit_is_accepted(tmp_path):
    at_limit = b"\x00" * diary_router.MAX_IMAGE_BYTES
    resp = _call(str(tmp_path), _make_upload(at_limit, "image/jpeg"))
    assert resp.data["url"].endswith(".jpg")
