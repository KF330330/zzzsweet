# ZzzSweet Backend

ZzzSweet 后端 API 服务。

## 快速开始

### 使用 Docker Compose（推荐）

```bash
# 启动所有服务
docker-compose up -d

# 查看日志
docker-compose logs -f api

# 停止服务
docker-compose down
```

API 服务将运行在 http://localhost:8000

### 本地开发

1. 创建虚拟环境

```bash
python3 -m venv venv
source venv/bin/activate  # macOS/Linux
```

2. 安装依赖

```bash
pip install -r requirements.txt
```

3. 配置环境变量

```bash
cp .env.example .env
# 编辑 .env 文件，配置数据库等参数
```

4. 运行数据库迁移

```bash
alembic upgrade head
```

5. 启动服务

```bash
uvicorn app.main:app --reload
```

## 数据库迁移

使用 Alembic 管理数据库迁移：

```bash
# 创建新的迁移
alembic revision --autogenerate -m "description"

# 升级到最新版本
alembic upgrade head

# 回滚一个版本
alembic downgrade -1

# 查看迁移历史
alembic history
```

## 部署

### Railway

1. 连接 GitHub 仓库
2. 设置环境变量（参考 `.env.example`）
3. Railway 会自动构建和部署

### Fly.io

```bash
# 安装 flyctl
curl -L https://fly.io/install.sh | sh

# 登录
fly auth login

# 创建应用
fly launch

# 设置环境变量
fly secrets set DATABASE_URL=xxx JWT_SECRET_KEY=xxx ...

# 部署
fly deploy
```

### Docker (自托管)

```bash
# 生产环境部署
docker-compose -f docker-compose.prod.yml up -d

# 查看日志
docker-compose -f docker-compose.prod.yml logs -f
```

## API 文档

启动服务后访问（仅开发模式）：
- Swagger UI: http://localhost:8000/docs
- ReDoc: http://localhost:8000/redoc

健康检查端点：http://localhost:8000/health

## 主要 API

### 认证
- `POST /api/v1/auth/register` - 用户注册
- `POST /api/v1/auth/login` - 用户登录
- `POST /api/v1/auth/refresh` - 刷新 Token
- `GET /api/v1/auth/me` - 获取当前用户
- `POST /api/v1/auth/verify-email` - 邮箱验证
- `POST /api/v1/auth/forgot-password` - 忘记密码
- `POST /api/v1/auth/reset-password` - 重置密码

### 设置
- `GET /api/v1/settings` - 获取设置
- `PUT /api/v1/settings` - 更新设置
- `POST /api/v1/settings/send-verification-code` - 发送验证码

### 密码
- `GET /api/v1/password/status` - 获取密码状态
- `POST /api/v1/password/verify` - 验证密码
- `POST /api/v1/password/send` - 发送密码
- `POST /api/v1/password/resend` - 重发密码

## 技术栈

- **框架**: FastAPI
- **数据库**: PostgreSQL + SQLAlchemy (async)
- **缓存**: Redis
- **邮件**: Resend
- **认证**: JWT (python-jose)
- **迁移**: Alembic

## 环境变量

| 变量 | 说明 | 示例 |
|------|------|------|
| DATABASE_URL | PostgreSQL 连接字符串 | postgresql+asyncpg://user:pass@host:5432/db |
| REDIS_URL | Redis 连接字符串 | redis://localhost:6379/0 |
| JWT_SECRET_KEY | JWT 签名密钥 | (使用 openssl rand -hex 32 生成) |
| RESEND_API_KEY | Resend API 密钥 | re_xxx |
| EMAIL_FROM | 发件人邮箱 | noreply@zzzsweet.app |
| DEBUG | 调试模式 | false |
