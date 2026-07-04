"""应用配置"""
from pydantic_settings import BaseSettings
from functools import lru_cache


class Settings(BaseSettings):
    """应用配置类"""

    # App
    app_name: str = "ZzzSweet"
    debug: bool = False

    # Database
    database_url: str = "postgresql+asyncpg://user:password@localhost:5432/zzzsweet"

    # Redis
    redis_url: str = "redis://localhost:6379/0"

    # JWT
    jwt_secret_key: str = "your-super-secret-key-change-in-production"
    jwt_algorithm: str = "HS256"
    access_token_expire_minutes: int = 30
    refresh_token_expire_days: int = 7

    # Email
    resend_api_key: str = ""
    email_from: str = "noreply@zzzsweet.com"

    # CORS
    cors_origins: str = "http://localhost:3000,http://localhost:5173"

    # Password
    password_length: int = 6
    max_failed_attempts: int = 5
    delay_seconds: int = 30

    # 上传文件存储目录（日记图片等）。容器内默认 /app/uploads，由 docker 卷持久化
    upload_dir: str = "/app/uploads"

    # Admin (管理后台)
    admin_email: str = "admin@zzzsweet.com"
    admin_password_hash: str = "$2b$12$Tgo3QX9WDsN7wg/ly90gmOizrEvRJGHFr1JxMQdJxoz29VmZ5hNbq"  # 默认密码: admin123

    # GA4（已弃用，2026-07 起官网统计改为第一方自建，见 services/website_tracking.py）
    # 字段保留仅为兼容 docker-compose 里仍传入的 GA4_PROPERTY_ID 环境变量，代码不再使用
    ga4_property_id: str = ""

    class Config:
        env_file = ".env"
        env_file_encoding = "utf-8"
        extra = "ignore"  # 忽略 Docker Compose 专用的环境变量


@lru_cache
def get_settings() -> Settings:
    """获取配置单例"""
    return Settings()
