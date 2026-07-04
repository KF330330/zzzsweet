# Hero 右侧视觉重设计 — 3 方案对比

把 `website/index.html:1178-1185` 的「MacBook 框 + `screenshot-lockscreen.png` 锁屏截图」整体升级为更好看的视觉。本目录是 3 个独立 HTML mockup，浏览器直接打开即可对比。

## 一键打开全部对比

```bash
open website/drafts/hero-redesign-v2/A-refined-macbook.html \
     website/drafts/hero-redesign-v2/B-3d-perspective.html \
     website/drafts/hero-redesign-v2/C-dream-scene.html
```

## 方案速览

| # | 文件 | 风格 | 关键改动 | 改动量 | 一句话 |
|---|---|---|---|---|---|
| A | `A-refined-macbook.html` | 精致正面派 | MacBook 框升级 + 屏幕内容用 DOM 重绘 | 中 | 黑色内 bezel + 楔形底座 + 暖色屏幕 + 毛玻璃键盘，"还是 MacBook 但精致一万倍" |
| B | `B-3d-perspective.html` | Apple 透视派 | CSS 3D 旋转 + 反光 + 投影 + 紫雾 + 鼠标 parallax | 中 | "MacBook 微微倾斜悬浮在紫色光雾里"，视觉冲击力最强 |
| C | `C-dream-scene.html` | 情绪插画派 | 完全去掉 MacBook，改月亮+山+云+流星+萤火虫+小猫 | 大 | 不展示软件 UI，直接画"梦境月光夜晚"场景，温柔感最浓 |

## 各方案细节

### 方案 A：精致 MacBook（保留正面）

- **框升级**：屏幕从「白透明描边」改为「黑色内 bezel + 紫色环境光」；底座从「横条」改为「楔形梯形 + 中央凹槽」；浮动从 6s 改 8s 更梦幻；下方加椭圆紫色软投影
- **屏幕重做**：丢弃 `screenshot-lockscreen.png`，改为纯 DOM/CSS 绘制锁屏 — 暖色渐变背景（紫到琥珀）+ 小月亮 + monospace 时钟 + 毛玻璃键盘 + 细长进度条
- **优势**：用户首屏看得到产品 UI，但每个元素都升级了
- **风险**：屏幕内容是 CSS 重绘，不是真实截图，可能与产品实际界面有偏差（需要保证视觉一致）

### 方案 B：3D 透视（Apple 官网风）

- **3D transform**：`perspective: 1500px` + `rotateY(-12deg) rotateX(6deg)`，屏幕和底座有真实三维纵深
- **屏幕反光**：对角线 + 弧形眩光，`mix-blend-mode: screen`
- **悬浮投影**：MacBook 下方水平椭圆紫色软影，跟着浮动同步缩放
- **后方紫雾**：`.scene-aura` 600×480px 紫色弥散光球，让设备像悬浮在光雾里
- **Parallax**：鼠标移动时 MacBook 微微转动跟随光标（仅桌面端，移动端禁用）
- **屏幕内容**：保留现有锁屏视觉（CSS 简化绘制），靠框和环境升级整体观感
- **优势**：动态感强，视觉冲击大
- **风险**：3D 在低端 GPU 可能掉帧（已加 `prefers-reduced-motion` 降级）；移动端取消 3D（保证可读性）

### 方案 C：梦境月光（彻底换插画）

- **完全移除 MacBook**：不再展示软件 UI
- **场景元素**：
  - **大月亮**（220×220px）：暖琥珀渐变 + 多层陨石坑 + 高光反射 + 呼吸光晕
  - **远山剪影**：双层 SVG 山线（前景深紫 / 后景中紫），制造透视
  - **飘云 ×3**：不同高度/速度的半透明 blur 椭圆云，30-50s 横向漂移
  - **流星 ×2**：斜划夜空，间隔触发
  - **萤火虫 ×4**：暖黄光点，独立慢速浮动
  - **小猫剪影**：远山顶上一只蜷睡小猫（点睛元素）
- **配色**：突破"深紫 + 暖黄文字"双色，引入暖琥珀月光 + 深邃墨蓝夜空
- **优势**：情绪最浓，最贴产品立意（睡眠守护）
- **牺牲**：用户首屏看不到产品 UI（可在下方 features 区或新加 section 展示）

## 选择建议

- **追求最低风险 + 仍展示产品 UI** → 选 A（精致 MacBook），改动可控、用户能看到锁屏长什么样
- **追求最强视觉冲击 + Apple 官网调性** → 选 B（3D 透视），动态高级感
- **追求情绪温度 + 跟「睡眠」立意呼应** → 选 C（梦境月光），需要在下方加产品截图区
- **如果有时间打磨** → 可以做 **A + 替换图片资源**：方案 A 的框 + 用方案 A 的 DOM 锁屏作为新 PNG 截图，最贴近落地

## 接入路径（挑定后，本轮不做）

挑定方向后改造点：

1. `website/index.html:1178-1185` — 替换 `.hero-mockup` 块的 HTML
2. `website/index.html:314-382` — 替换/扩展 `.hero-mockup / .mockup-laptop / .mockup-screen / .mockup-base` 相关 CSS
3. `website/index.html:743-906` — 同步更新响应式断点的 mockup 尺寸
4. `website/index-en.html` — 同位置同步改动（中英文站结构对称）
5. 如选方案 C：考虑下方加专门 section 展示产品截图，避免完全失去 UI 展示
6. `website/screenshot-lockscreen.png` 是否保留：方案 A/C 不再依赖；方案 B 沿用（或也用 CSS 重绘）

```
A 选定后约 +60 行 CSS / -2 行 HTML（替换图片为 DOM）
B 选定后约 +90 行 CSS / +20 行 JS / 改 5 处响应式
C 选定后约 +120 行 CSS / 重写右侧 HTML 整块
```

## 文件列表

```
A-refined-macbook.html     # 方案 A：精致 MacBook
B-3d-perspective.html      # 方案 B：3D 透视
C-dream-scene.html         # 方案 C：梦境月光
README.md                  # 本文件
```

> 这是临时对比目录，不进 build。挑定方向后会被合并进 `index.html` / `index-en.html`，本目录可清理。
