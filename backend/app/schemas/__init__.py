"""Pydantic 模型"""
from app.schemas.auth import (
    UserCreate,
    UserLogin,
    UserResponse,
    TokenResponse,
    RefreshTokenRequest,
    VerifyEmailRequest,
    ForgotPasswordRequest,
    ResetPasswordRequest,
    LogoutChallengeRequest,
    LogoutVerifyRequest,
)
from app.schemas.settings import (
    SettingsResponse,
    SettingsUpdate,
    RequestCodeRequest,
    VerifyCodeRequest,
)
from app.schemas.password import (
    PasswordStatusResponse,
    PasswordVerifyRequest,
    PasswordVerifyResponse,
)
from app.schemas.diary import (
    DiaryCreate,
    DiaryUpdate,
    DiaryResponse,
    DiaryListItem,
)
from app.schemas.device import (
    UninstallVerifyRequest,
)
from app.schemas.common import APIResponse, ErrorResponse

__all__ = [
    # Auth
    "UserCreate",
    "UserLogin",
    "UserResponse",
    "TokenResponse",
    "RefreshTokenRequest",
    "VerifyEmailRequest",
    "ForgotPasswordRequest",
    "ResetPasswordRequest",
    "LogoutChallengeRequest",
    "LogoutVerifyRequest",
    # Settings
    "SettingsResponse",
    "SettingsUpdate",
    "RequestCodeRequest",
    "VerifyCodeRequest",
    # Password
    "PasswordStatusResponse",
    "PasswordVerifyRequest",
    "PasswordVerifyResponse",
    # Diary
    "DiaryCreate",
    "DiaryUpdate",
    "DiaryResponse",
    "DiaryListItem",
    # Device
    "UninstallVerifyRequest",
    # Common
    "APIResponse",
    "ErrorResponse",
]
