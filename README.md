# ZzzSweet（睡了么）

> A cross-platform bedtime screen-lock app: at your scheduled sleep time it force-locks the screen, and the 6-digit unlock password is emailed to a trusted person — not to you. 中文产品名：睡了么。

官网：[zzzsweet.com](https://zzzsweet.com)

## 它解决什么问题

到点该睡觉了，但你还在刷手机/电脑？ZzzSweet 在你预设的锁屏时间强制锁定屏幕。每次锁屏时，当次的 6 位解锁密码会通过邮件发给你预先设置的**信任人**（家人、朋友），你必须向 TA 要密码才能解锁——把"再玩五分钟"的决定权交给关心你的人。

## 平台支持

| 平台 | 目录 | 技术栈 |
|------|------|--------|
| macOS / Windows / Linux | `electron-app/` | Electron + React + TypeScript + Tailwind |
| Android | `android-app/` | Kotlin + Jetpack Compose |
| 后端 API | `backend/` | FastAPI + PostgreSQL + Redis |
| Web 管理后台 | `admin/` | Vite + React |
| 官网 | `website/` | 静态站点 |

其他目录：`core/` 为早期 Python 参考实现（仅供 `tests/` 使用，非生产代码）；`tests/` 为 L1/L2/L3 三层 Python 测试。

## 核心功能

- **定时强制锁屏**：全屏、置顶、屏蔽快捷键，支持跨 0 点的过夜锁屏区间（如 23:00–07:00）
- **信任人密码机制**：每次锁屏生成新的 6 位密码，仅存 SHA256 哈希，通过邮件（Resend）发送给信任邮箱
- **暴力破解防护**：累计错误 5 次后强制 30 秒延迟
- **重发冷却**：锁屏页可重发密码邮件，1 分钟冷却 + 每锁屏周期 8 次上限
- **睡眠日记**：锁屏页可写日记（支持拍照），帮助记录睡前状态
- **防卸载/防绕过**：桌面端 watchdog 互护，Android 端设备管理员 + 无障碍守护

## 快速开始（本地开发）

```bash
# Terminal 1：后端（PostgreSQL + Redis + API，端口 8000）
cd backend
cp .env.example .env   # 按需填写
docker compose up

# Terminal 2：桌面端（自动连 localhost:8000）
cd electron-app
npm install
npm run dev

# Terminal 3（可选）：管理后台
cd admin
npm install
npm run dev
```

Android：用 Android Studio 打开 `android-app/`，或 `cd android-app && ./gradlew assembleDebug`。

Python 测试：

```bash
pip install -r requirements.txt
pytest tests/
```

## 构建打包

```bash
# 桌面端（默认不签名；如需 macOS 签名/公证，请配置自己的 Developer ID 与环境变量）
cd electron-app
npm run electron:build:mac    # 或 :win / :linux

# Android
cd android-app && ./gradlew assembleRelease
```

各子目录的 `CLAUDE.md` / `README.md` 有更详细的架构与开发说明。

## 配置说明

后端环境变量见 `backend/.env.example`（数据库、Redis、JWT 密钥、Resend 邮件 API Key、管理后台账号等）。前端 API 地址由 `electron-app/.env.development` / `.env.production` 与 `admin/` 下同名文件控制。

## License

[AGPL-3.0](./LICENSE) — 允许自由使用、修改和分发；若你基于本项目提供网络服务，必须以同等许可开源你的修改。

## 联系

- 官网：https://zzzsweet.com
- 邮箱：drl330330@gmail.com
