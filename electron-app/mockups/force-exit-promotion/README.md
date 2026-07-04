# 「强制限制退出」推荐引导 — 5 方案对比

把 `GeneralSettings.tsx:210-237` 的"强制限制退出"开关从平淡的一行升级为更能驱动用户主动开启的设计。本目录是 5 个独立 HTML mockup，浏览器直接打开即可对比。

## 一键打开全部对比

```bash
open electron-app/mockups/force-exit-promotion/0*.html
```

## 方案速览

| # | 文件 | 风格 | 引导强度 | 侵入性 | 一句话 |
|---|---|---|---|---|---|
| 1 | `01-inline-badge.html` | 行内徽章派 | ★★ | 低 | 加红色"强烈推荐"徽章 + 风险提示文案，不动布局 |
| 2 | `02-highlight-card.html` | 高亮卡片派 | ★★★ | 中 | 单独抽成琥珀渐变卡片，盾牌图标 + 开启/关闭对比 |
| 3 | `03-modal-onboarding.html` | 引导 Modal 派 | ★★★★ | 高 | 首次进设置页弹窗，3 条价值点 + 立即开启主按钮 |
| 4 | `04-close-confirm.html` | 反向防关派 | ★★★★ | 中 | 默认开启；点关闭弹"确定要关闭吗"反向劝阻 |
| 5 | `05-scenario-story.html` | 情景叙事派 | ★★★ | 中 | 深紫月夜插画 + "凌晨 1:23..." 对话气泡，共情打动 |

## 选择建议

- **追求最低改动 + 不打扰** → 选 1（行内徽章），可灰度上线观察转化
- **追求"一眼看出重要"且改动可控** → 选 2（高亮卡片），与现有设置行风格自然衔接
- **追求最高开启率（可承受 Modal 打断）** → 选 3（引导 Modal），首次触发 + 跳过后冷却 7 天
- **核心目标是"防止已开启用户冲动关闭"** → 选 4（反向防关），但需配合默认开启 + 信任邮箱前置流程
- **追求与产品调性高度统一（自律 / 睡眠 / 守护）** → 选 5（情景叙事），但要接受与极简风的割裂

也可以**组合**：

- **1 + 4**：日常视觉用方案 1 徽章，关闭时弹方案 4 确认 — 最平衡
- **2 + 3**：常态用方案 2 卡片，新用户首次访问追加方案 3 Modal — 最强转化

## 接入路径（挑定后）

挑定后改造点（本轮**不**做）：

1. `electron-app/src/pages/Settings/GeneralSettings.tsx:210-237` — 替换"强制限制退出"那一行的 JSX
2. `electron-app/src/types/index.ts:13` — 字段 `forcePreventQuit` 沿用，无需改 schema
3. `electron-app/src/store/settingsStore.ts:235` — 写入仍走 `verifyAndSaveSecure()`
4. 若选方案 3：需在 settings page 顶层加 `useEffect` + `localStorage.getItem('seen_force_exit_modal')` 控制只弹一次
5. 若选方案 4：需把"默认值"从 `false` 改为 `true`（注意要等 `trustedEmail` 配置完成后才默认开启，否则按钮 disabled 状态下默认开启没意义）

## 文件列表

```
01-inline-badge.html       # 方案1
02-highlight-card.html     # 方案2
03-modal-onboarding.html   # 方案3
04-close-confirm.html      # 方案4
05-scenario-story.html     # 方案5
README.md                  # 本文件
```

> 这是临时对比目录，不进 build。挑定方向后会被清理或替换为生产代码。
