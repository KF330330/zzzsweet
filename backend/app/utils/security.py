"""安全工具函数"""
import hashlib
import logging
import secrets
from datetime import datetime, timedelta
from typing import Optional

from jose import jwt, JWTError
from passlib.context import CryptContext

from app.config import get_settings

logger = logging.getLogger(__name__)

settings = get_settings()

# 密码哈希上下文
pwd_context = CryptContext(schemes=["bcrypt"], deprecated="auto")


def hash_password(password: str) -> str:
    """哈希用户密码"""
    return pwd_context.hash(password)


def verify_password(plain_password: str, hashed_password: str) -> bool:
    """验证用户密码"""
    return pwd_context.verify(plain_password, hashed_password)


def create_access_token(data: dict, expires_delta: Optional[timedelta] = None) -> str:
    """创建访问令牌"""
    to_encode = data.copy()
    if expires_delta:
        expire = datetime.utcnow() + expires_delta
    else:
        expire = datetime.utcnow() + timedelta(minutes=settings.access_token_expire_minutes)
    to_encode.update({"exp": expire, "type": "access"})
    return jwt.encode(to_encode, settings.jwt_secret_key, algorithm=settings.jwt_algorithm)


def create_refresh_token(data: dict, expires_delta: Optional[timedelta] = None) -> str:
    """创建刷新令牌"""
    to_encode = data.copy()
    if expires_delta:
        expire = datetime.utcnow() + expires_delta
    else:
        expire = datetime.utcnow() + timedelta(days=settings.refresh_token_expire_days)
    to_encode.update({"exp": expire, "type": "refresh"})
    return jwt.encode(to_encode, settings.jwt_secret_key, algorithm=settings.jwt_algorithm)


def decode_token(token: str) -> Optional[dict]:
    """解码令牌"""
    try:
        payload = jwt.decode(
            token,
            settings.jwt_secret_key,
            algorithms=[settings.jwt_algorithm]
        )
        return payload
    except JWTError as e:
        logger.warning("JWT 解码失败: %s", type(e).__name__)
        return None


def generate_verification_code(length: int = 6) -> str:
    """生成数字验证码（使用密码学安全随机源）"""
    return "".join(secrets.choice("0123456789") for _ in range(length))


def generate_daily_password() -> str:
    """生成每日密码（6位数字，使用密码学安全随机源）"""
    upper = 10 ** settings.password_length
    return str(secrets.randbelow(upper)).zfill(settings.password_length)


def hash_daily_password(password: str) -> str:
    """哈希每日密码（SHA256）"""
    return hashlib.sha256(password.encode()).hexdigest()


def verify_daily_password(plain_password: str, hashed_password: str) -> bool:
    """验证每日密码"""
    return hash_daily_password(plain_password) == hashed_password
