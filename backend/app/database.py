"""数据库配置"""
from sqlalchemy import text
from sqlalchemy.ext.asyncio import create_async_engine, AsyncSession, async_sessionmaker
from sqlalchemy.orm import DeclarativeBase

from app.config import get_settings

settings = get_settings()

engine = create_async_engine(
    settings.database_url,
    echo=settings.debug,
    pool_pre_ping=True,
)

AsyncSessionLocal = async_sessionmaker(
    engine,
    class_=AsyncSession,
    expire_on_commit=False,
    autocommit=False,
    autoflush=False,
)

# 别名，用于 health check
async_session = AsyncSessionLocal


class Base(DeclarativeBase):
    """SQLAlchemy 基类"""
    pass


async def get_db() -> AsyncSession:
    """获取数据库会话"""
    async with AsyncSessionLocal() as session:
        try:
            yield session
        finally:
            await session.close()


async def init_db():
    """初始化数据库表

    create_all 只新建缺失的表，不会给已存在的表补列。
    本项目部署链路不跑 alembic，故对新增列在此做幂等的轻量迁移。
    """
    # 确保所有模型已注册到 Base.metadata。standalone 调用 init_db（如 CI 建表步骤
    # `python -c "from app.database import init_db; ..."`）不会自动导入 models，
    # 否则 create_all 不建任何表，后续 ALTER 会因 diaries 不存在而失败。
    from app import models  # noqa: F401
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
        # 日记图片列：已有 diaries 表不会被 create_all 加列，这里幂等补上
        await conn.execute(text(
            "ALTER TABLE diaries ADD COLUMN IF NOT EXISTS images JSONB NOT NULL DEFAULT '[]'::jsonb"
        ))
        # 验证码失败次数列：防暴力枚举，已有 verification_codes 表幂等补上
        await conn.execute(text(
            "ALTER TABLE verification_codes ADD COLUMN IF NOT EXISTS failed_attempts INTEGER NOT NULL DEFAULT 0"
        ))
