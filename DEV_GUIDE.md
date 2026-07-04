# 开发指南

本文档面向开发者，记录日常开发流程和测试策略。

## 本地开发启动

```bash
# Terminal 1: 启动后端（PostgreSQL + Redis + API）
cd backend && docker compose up

# Terminal 2: 启动 Electron 开发模式（自动连 localhost:8000）
cd electron-app && npm run dev

# Terminal 3:（可选）启动管理后台
cd admin && npm run dev
```

## 开发环境 vs 生产环境

| 维度 | 开发环境 (`npm run dev`) | 生产环境（打包后的 .app） |
|------|--------------------------|---------------------------|
| API 地址 | `localhost:8000` | `api.zzzsweet.com:8000` |
| 安全模式 | 默认开启（Esc 可退出锁屏） | 关闭（真实锁屏） |
| 本地设置存储 | `~/Library/Application Support/zzzsweet/` | 同左（共用） |
| 关闭安全模式 | `ZZZSWEET_SAFE_MODE=0 npm run dev` | — |

**注意：** dev 和打包后的 app 共用同一份本地设置文件（`zzzsweet-settings.json`、`zzzsweet-auth.json`）。这是正常设计，桌面应用在同一台机器上只需要一份用户配置。

## 测试策略

### 日常小改动

UI 调整、文案修改、样式变更等 — `npm run dev` 测通即可，不用打包。

### 必须打包测试的场景

| 场景 | 原因 |
|------|------|
| API 通信相关改动 | dev 连 localhost，prod 连线上服务器，网络环境不同 |
| 锁屏相关改动 | dev 有安全模式（Esc 退出），prod 是真锁屏，行为不同 |
| 系统权限相关 | 开机自启、辅助功能权限等，签名后的 app 表现可能不同 |
| 发版前 | 每次发版必须用打包后的 DMG 安装测试一遍核心流程 |

## 发版流程

```
1. npm run dev 开发 + 测试
2. 本地打包验证：cd electron-app && npm run electron:build:mac
3. 安装 DMG，跑核心流程检查清单（见下方）
4. 没问题 → ./release.sh <版本号>
5. GitHub Actions 自动完成：
   - 构建签名版 DMG（macOS/Windows/Linux）
   - 创建 GitHub Release 草稿
   - 自动上传 DMG + 部署网站文件到服务器
```

## 核心流程检查清单

发版前用打包后的 app 跑一遍：

- [ ] 能正常登录
- [ ] 能设置锁屏时间
- [ ] 到点能自动锁屏
- [ ] 输入密码能解锁
- [ ] 信任邮箱能收到密码邮件
