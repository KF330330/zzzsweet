# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run Commands

```bash
# Development (opens Vite dev server + Electron)
npm run dev

# Build for production
npm run build

# Build and package for macOS (creates DMG for ARM64 and x64)
npm run electron:build:mac

# Build and package for Windows
npm run electron:build:win

# Build and package for Linux
npm run electron:build:linux
```

Output: `release/` directory contains packaged installers.

## Architecture

### Process Model

This is an Electron app with React frontend:

- **Main Process** (`electron/`) - Node.js, handles system APIs, window management, scheduling
- **Renderer Process** (`src/`) - React + TypeScript + Tailwind, runs in Chromium
- **Preload Script** (`electron/preload.ts`) - Bridge exposing `window.electronAPI` to renderer

### Main Process (`electron/`)

| File | Purpose |
|------|---------|
| `main.ts` | App entry, window creation, IPC handlers, tray menu, version checking |
| `preload.ts` | contextBridge exposing IPC to renderer via `window.electronAPI` |
| `services/SchedulerService.ts` | Monitors time, triggers lock at scheduled time |
| `services/LockService.ts` | Creates lock window, manages lock state |
| `services/PasswordService.ts` | Password verification via backend API |
| `services/ApiService.ts` | Backend API calls from main process |
| `services/SettingsService.ts` | Local settings storage (electron-store) |

### Renderer Process (`src/`)

**State Management**: Zustand stores in `src/store/`
- `authStore.ts` - JWT tokens, login/logout
- `settingsStore.ts` - User settings with backend sync
- `lockStore.ts` - Lock screen state
- `diaryStore.ts` - Diary entries

**Pages** (`src/pages/`):
- `Auth/` - Login, Register, VerifyEmail, ForgotPassword
- `Settings/` - Settings panel with tabs (Email, Time, Quotes, General)
- `LockScreen/` - Full-screen lock with password input, diary editor
- `Onboarding/` - First-run setup wizard
- `Diary/` - Sleep diary management

**Key Components** (`src/components/`):
- `AuthGuard.tsx` - Protects routes requiring authentication
- `OnboardingGuard.tsx` - Redirects to onboarding if not completed
- `Toast.tsx` - Global toast notifications

### IPC Communication

Types defined in `src/types/index.ts`. Main patterns:

```typescript
// Renderer → Main (invoke)
const result = await window.electronAPI.password.verify(code)

// Main → Renderer (send)
ipcMain.handle('password:verify', async (_, password) => { ... })

// Main → Renderer (events)
lockWindow.webContents.send('lock-state-changed', state)
```

### Backend Integration

API client in `src/services/api.ts`:
- 生产环境: `http://api.zzzsweet.com:8000/api/v1`（打包后自动使用）
- 开发环境: `http://localhost:8000/api/v1`（npm run dev 自动使用）
- 主进程通过 `app.isPackaged` 自动判断，渲染进程通过 Vite `.env.development`/`.env.production` 自动切换
- JWT authentication with auto-refresh
- Tokens synced between renderer (localStorage) and main process

## Key Business Rules

- Lock screen: Full-screen, always-on-top, blocks keyboard shortcuts
- Password: 6-digit code verified against backend
- Two-step email verification: Changing trusted email requires verifying both old and new email
- Scheduled lock: SchedulerService monitors time, triggers at `lockStartTime`
- Test lock: For debugging, doesn't require scheduled time

## Window Types

| Window | File | Behavior |
|--------|------|----------|
| Main | Hidden | Never shown, hosts renderer |
| Settings | `#/settings` | Visible, normal window |
| Lock | `#/lock` | Full-screen, kiosk mode, always-on-top |
| Onboarding | `#/onboarding` | First-run setup |
| Diary | `#/diary` | Sleep diary editor |

## Development Notes

- Dev server: `http://localhost:5173` (Vite)
- macOS builds are signed with Developer ID + Apple notarized (see root CLAUDE.md for signing commands)
- Tray icon resources: `resources/tray/`

## 锁屏安全测试体系

锁屏是高风险操作（全屏 kiosk + alwaysOnTop + 不可关闭），测试必须分层进行，**严禁跳层**。

### 安全模式（`isSafeMode`）

`electron/main.ts` 中定义：

```typescript
const isSafeMode = process.env.ZZZSWEET_SAFE_MODE !== '0' && isDev
```

- 开发模式默认启用安全模式
- 生产环境永远不是安全模式
- `ZZZSWEET_SAFE_MODE=0 npm run dev` 可关闭安全模式（Layer 3 专用）

安全模式下锁屏窗口降级为：不全屏、有标题栏、可关闭、不置顶、不抢焦点。

### 三重逃生机制（仅安全模式生效）

| 机制 | 触发方式 |
|------|---------|
| 快捷键 | `Ctrl+Shift+Alt+Esc` |
| 文件触发器 | 另一个终端执行 `touch ~/.zzzsweet-emergency-unlock` |
| 超时自动解锁 | 3 分钟 |

### 三层测试流程

#### Layer 1: 浏览器测试（零风险）

只启动 Vite，不启动 Electron，用 Playwright 在普通浏览器中测试 UI。

```bash
# 启动前端 + 后端
cd electron-app && npx vite
cd backend && docker compose up -d

# 用 Playwright 测试（参考 webapp-testing skill）
python3 scripts/with_server.py --server "npx vite" --port 5173 -- python3 test_script.py
```

测试范围：键盘输入、密码圆点显示、Backspace 删除、6 位自动验证、错误提示。

局限：`window.electronAPI` 不存在，密码验证走后端 API 路径（无本地回退）。

#### Layer 2: Electron 安全模式（低风险）

```bash
cd electron-app && npm run dev
# 托盘菜单 → 测试锁屏
```

锁屏窗口是普通窗口（有标题栏，可点 X 关闭），三重逃生机制全部可用。

测试范围：多显示器窗口创建/销毁、IPC 通信、主进程日志转发、密码验证完整流程（含本地回退）。

日志查看：Vite 终端输出包含主进程日志（`[Main]`、`[安全模式]` 等），也可重定向到文件：

```bash
npm run dev 2>&1 | tee /tmp/electron-dev.log
```

#### Layer 3: 真实锁屏（中风险，需准备逃生方案）

**前提：Layer 2 全部通过。**

```bash
# 必须先准备逃生方案！
# 终端 1 提前输入（不回车）：
pkill -9 -f "electron-app/node_modules/electron"

# 终端 2 启动：
ZZZSWEET_SAFE_MODE=0 npm run dev
```

测试范围：全屏覆盖、alwaysOnTop、无法 Cmd+Tab 逃脱、完整锁屏→解锁。

### 后端断连行为（已验证）

当后端完全不可达（connection refused）时：

| 环节 | 行为 | 正确性 |
|------|------|--------|
| Token 刷新 | 网络错误 → `catch` → 返回 `'server_error'` → 不清除 token | ✅ |
| `checkAuth()` | `status=0` → `isServerOrNetworkError=true` → 保持登录 | ✅ |
| 调度器锁屏 | 发邮件失败 → 重试 3 次（每次 1 分钟）→ 全部失败 → 不锁屏 + 弹窗通知 | ✅ |
| 锁屏页密码验证 | API 失败 → 回退到 `window.electronAPI.password.verify`（本地验证） | ✅ |

只有 HTTP 401（token 真正过期 + 后端能接通返回 401）才会清除 token 并登出。网络错误永远保留登录状态。

### Playwright 测试注意事项

- 浏览器环境没有 `window.electronAPI`，IPC 相关功能不可测
- 注入 token 到 localStorage 后，必须完整刷新页面（先 `goto("about:blank")` 再 `goto` 回来），否则 `ApiClient` 单例不会重新读取
- 锁屏页面（`#/lock`）不经过 AuthGuard，可直接访问
- 设置页面（`#/settings`）需要 AuthGuard 认证通过，且 `GeneralSettings` 组件需要 `electronAPI`（浏览器中会崩溃）
