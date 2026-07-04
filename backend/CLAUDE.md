# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run Commands

```bash
# 启动所有服务（推荐）
docker compose up -d

# 查看日志
docker compose logs -f api

# 停止服务
docker compose down

# 重启 API 服务（代码修改后自动热重载，通常不需要）
docker compose restart api

# 进入数据库
docker exec backend-db-1 psql -U postgres -d zzzsweet
```

### 本地开发（不使用 Docker）

```bash
# 安装依赖
pip install -r requirements.txt

# 运行服务
uvicorn app.main:app --reload

# 数据库迁移
alembic upgrade head
alembic revision --autogenerate -m "description"
```

## Architecture

```
app/
├── main.py          # FastAPI 应用入口，路由注册，CORS 配置
├── config.py        # pydantic-settings 配置，从 .env 读取
├── database.py      # SQLAlchemy async engine 和 session
├── models/          # SQLAlchemy ORM 模型
│   ├── user.py      # User（邮箱、密码哈希、验证状态）
│   ├── settings.py  # UserSettings（锁屏时间、信任邮箱）
│   ├── password.py  # DailyPassword（每日解锁密码）
│   ├── device.py    # Device（设备绑定）
│   ├── verification.py  # VerificationCode（邮箱验证码）
│   └── diary.py     # Diary（睡眠日记）
├── schemas/         # Pydantic 请求/响应模型
├── routers/         # API 路由
│   ├── auth.py      # /api/v1/auth/* 认证相关
│   ├── settings.py  # /api/v1/settings/* 用户设置
│   ├── password.py  # /api/v1/password/* 解锁密码
│   ├── diary.py     # /api/v1/diary/* 睡眠日记
│   └── deps.py      # 依赖注入（get_current_user）
├── services/        # 业务逻辑
│   ├── auth.py      # 认证服务（注册、登录、JWT）
│   ├── email.py     # Resend 邮件发送
│   └── password.py  # 密码生成与验证
└── utils/
    └── security.py  # 密码哈希、JWT 工具
```

## Key Patterns

- **异步数据库**: 使用 `async with async_session() as session` 获取会话
- **依赖注入**: 路由通过 `Depends(get_current_user)` 获取当前用户
- **统一响应**: 所有 API 返回 `{"success": bool, "data": ..., "error": ..., "timestamp": ...}`
- **邮件服务**: 通过 Resend API 发送，配置在 `RESEND_API_KEY` 和 `EMAIL_FROM`

## API Endpoints

| 路径 | 说明 |
|------|------|
| POST /api/v1/auth/register | 用户注册 |
| POST /api/v1/auth/login | 登录获取 JWT |
| POST /api/v1/auth/verify-email | 验证邮箱 |
| POST /api/v1/auth/resend-verification | 重发验证码 |
| GET /api/v1/settings | 获取用户设置 |
| PUT /api/v1/settings | 更新用户设置 |
| POST /api/v1/password/send | 发送每日密码到信任邮箱 |
| POST /api/v1/password/verify | 验证解锁密码 |

## Environment Variables

关键配置（见 `.env.example`）：
- `DATABASE_URL`: PostgreSQL 连接字符串（asyncpg）
- `REDIS_URL`: Redis 连接字符串
- `JWT_SECRET_KEY`: JWT 签名密钥
- `RESEND_API_KEY`: Resend 邮件服务 API Key
- `EMAIL_FROM`: 发件人地址（需验证域名）
- `DEBUG`: true 时启用 /docs 和 SQL 日志
