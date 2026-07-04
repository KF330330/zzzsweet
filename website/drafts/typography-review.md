# Typography Review: design-a-starry.html

审查对象：暗色星空背景产品官网（ZzzSweet）
审查重点：字体大小、字重、间距、视觉层次、暗背景可读性
审查日期：2026-02-16

---

## 总体评价

当前排版整体方向正确，暗色系 + 低字重追求高级感的思路合理。但存在几个核心问题：

1. **字重整体偏轻**：body 默认 300，标题 200/300，在暗色背景上渲染偏弱，尤其在非 Retina 屏幕上可读性会明显下降。
2. **层级跨度不足**：多个层级的 font-size 差距在 0.05-0.15rem 之间，肉眼难以感知差异，导致层次模糊。
3. **Logo 个性不足**："Zzz" 和 "Sweet" 在字重上有差异，但缺少更明确的品牌视觉记忆点。
4. **辅助文字统一偏小**：0.8-0.85rem 的文字在 16px 基准下约为 12.8-13.6px，接近可读性下限。

---

## 1. Logo "ZzzSweet"

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.logo` font-size | 1.5rem | 1.35rem | 1.5rem 在 72px 高度的 header 中略显粗犷，1.35rem 更精致，与导航文字（0.9rem）保持合理比例（约 1.5:1） |
| `.logo` font-weight | 400 | 300 | "Zzz" 部分降为 300，与 "Sweet" 的 600 形成更鲜明的轻/重对比，增强品牌节奏感 |
| `.logo` letter-spacing | -0.02em | 0.08em | 负 letter-spacing 让字母挤在一起，Logo 需要呼吸感。正向微扩提升辨识度，尤其 "Zzz" 三个相同字母需要间距来避免粘连 |
| `.logo span` (Sweet) font-weight | 600 | 600 | 保持不变，600 与建议的 300 搭配对比度更好 |
| `.logo span` (Sweet) letter-spacing | 继承 -0.02em | -0.01em | "Sweet" 保持微紧凑即可，与 "Zzz" 的宽松形成节奏变化 |
| 新增：`.logo` "Zzz" 部分 | 无特殊处理 | 添加 `font-style: italic` | "Zzz" 代表打鼾/睡眠，斜体暗示"困倦、渐入梦乡"的动态感，与直立的 "Sweet" 形成视觉对比，增加品牌个性。实现方式：将 "Zzz" 也用 `<span>` 包裹 |
| 新增：`.logo` "Zzz" 颜色 | #fff | rgba(199, 210, 252, 0.9) | 纯白过于抢眼，用淡靛蓝色呼应星空主题，同时与黄色 "Sweet" 形成冷暖对比 |

**Logo 结构建议**：将 HTML 改为 `<a class="logo"><span class="logo-zzz">Zzz</span><span class="logo-sweet">Sweet</span></a>`，便于分别控制样式。

---

## 2. Hero 区域文字层次

### 2.1 层级跨度分析

当前层级（从大到小）：title 3.25rem → desc 1.1rem → tagline 1rem → button 0.95rem

问题：desc/tagline/button 三者挤在 0.95-1.1rem 区间内（差距仅 0.05-0.15rem），视觉上几乎没有层级区分。

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.hero-tagline` font-size | 1rem | 0.8rem | tagline 是标题的前缀/引导语，应该明确小于正文，作为"眉题"存在。0.8rem 配合 letter-spacing 和大写效果更有设计感 |
| `.hero-tagline` font-weight | 400 | 500 | 字号缩小后需要字重补偿，保证可读性 |
| `.hero-tagline` letter-spacing | 0.05em | 0.15em | 更大的字间距是小字号标签的经典处理，增加精致感 |
| `.hero-tagline` text-transform | 无 | 无（中文不适用） | 如果 tagline 是英文可加 uppercase，中文保持原样即可 |
| `.hero-title` font-size | 3.25rem | 3.5rem | 略微增大，与缩小后的 tagline 拉开更大距离 |
| `.hero-title` font-weight | 200 | 300 | **关键调整**。weight 200（Extra Light）在暗色背景上笔画过细，尤其中文字体在 200 下可能 fallback 到 300 甚至不生效。300（Light）仍然轻盈但笔画可辨，在 -apple-system 字体族中渲染更可靠 |
| `.hero-title` line-height | 1.2 | 1.25 | 中文标题行距略紧，1.25 让多行标题更透气 |
| `.hero-desc` font-size | 1.1rem | 1.05rem | 微调缩小，与 tagline（0.8rem）和 title（3.5rem）形成更均匀的层级梯度 |
| `.hero-desc` font-weight | 300 | 350（或 400） | 300 在暗色背景上偏弱。font-weight 350 在可变字体中可用；如不支持则用 400，保证正文段落的可读舒适度 |
| `.hero-desc` color | rgba(199,210,254,0.8) | rgba(199,210,254,0.85) | 微提亮度，改善暗背景上的对比度 |
| `.hero-desc` line-height | 1.8 | 1.75 | 1.8 对中文正文略松，1.75 更紧凑协调 |
| `.btn-glass` font-size | 0.95rem | 0.9rem | 按钮文字应略小于正文，作为最低层级的行动元素 |
| `.btn-glass` font-weight | 400 | 500 | 按钮需要足够的视觉重量来引导点击，500 在小字号下更醒目 |
| `.btn-glass` letter-spacing | 无 | 0.03em | 微扩字距提升按钮文字的可读性和精致感 |

### 2.2 调整后的层级梯度

```
tagline:  0.8rem  / 500  — 眉题/引导语
title:    3.5rem  / 300  — 主标题（视觉焦点）
desc:     1.05rem / 400  — 说明文字
button:   0.9rem  / 500  — 行动号召
```

尺寸比例：`0.8 : 3.5 : 1.05 : 0.9`，层级清晰，每一级都有明确的视觉区分。

---

## 3. Section 标题层次

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.section-title` font-size | 2.5rem | 2.5rem | 保持不变，与 hero title（3.5rem）的比例合理（约 0.71:1） |
| `.section-title` font-weight | 300 | 400 | **重要调整**。Section title 是每个区域的视觉锚点，weight 300 在暗背景上锚定力不足。400（Regular）是最小限度的可读字重，同时仍保持轻盈高级感 |
| `.section-title` letter-spacing | -0.02em | -0.01em | 负间距减半，中文标题不需要太紧凑 |
| `.section-subtitle` font-size | 1.05rem | 1rem | 当前 1.05rem 与 feature-desc（0.95rem）差距太小。降到 1rem 与 feature-title（建议 1.15rem）拉开距离，同时作为"副标题"与正文保持同级 |
| `.section-subtitle` font-weight | 300 | 400 | 暗背景上 300 过轻，400 保证可读 |
| `.section-subtitle` color | rgba(199,210,254,0.7) | rgba(199,210,254,0.65) | 微降亮度，与 section-title 形成更明确的主次关系 |
| `.feature-title` font-size | 1.15rem | 1.15rem | 保持不变，与 section-title（2.5rem）的比例合理 |
| `.feature-title` font-weight | 500 | 600 | 卡片标题需要更强的锚定感。500 在 1.15rem 下视觉重量不够，600 使其成为卡片内的明确焦点 |
| `.feature-desc` font-size | 0.95rem | 0.95rem | 保持不变，作为最小正文尺寸的底线 |
| `.feature-desc` font-weight | 300 | 400 | 暗背景 + 低对比色（rgba 0.7）+ weight 300 = 可读性三重削弱。至少升到 400 |
| `.feature-desc` color | rgba(199,210,254,0.7) | rgba(199,210,254,0.75) | 配合字重提升，微增亮度 |
| `.feature-desc` line-height | 1.6 | 1.65 | 卡片内小字号文字需要更宽松的行距辅助阅读 |

### 3.1 调整后的 Section 层级

```
section-title:     2.5rem  / 400  — 区域标题
section-subtitle:  1rem    / 400  — 区域副标题
feature-title:     1.15rem / 600  — 卡片标题
feature-desc:      0.95rem / 400  — 卡片描述
```

---

## 4. Steps 区域

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.step-number` font-size | 1.75rem | 2rem | 数字是步骤的视觉锚点，在 80px 的圆形容器中 1.75rem 偏小（数字只占圆的 ~35%），2rem 让数字更醒目 |
| `.step-number` font-weight | 200 | 300 | 与 hero-title 同理，200 在暗背景上太细。数字笔画简单，300 就够轻盈 |
| `.step-number` color | #fde047 | #fde047 | 保持黄色，作为品牌色锚点 |
| `.step-title` font-size | 1.2rem | 1.2rem | 保持不变，与 feature-title（1.15rem）接近合理 |
| `.step-title` font-weight | 500 | 600 | 与 feature-title 统一处理，600 增强标题锚定 |
| `.step-desc` font-size | 0.95rem | 0.95rem | 保持不变 |
| `.step-desc` font-weight | 300 | 400 | 同 feature-desc 理由，暗背景下 300 太轻 |
| `.step-desc` line-height | 1.6 | 1.65 | 小字号需要宽松行距 |

---

## 5. 下载区域 & Footer

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.download-btn` font-size | 1rem | 1rem | 保持不变，下载按钮是核心 CTA，1rem 合适 |
| `.download-btn` font-weight | 400 | 500 | CTA 按钮需要更强的视觉引导 |
| `.download-btn .btn-label small` font-size | 0.7rem | 0.75rem | 0.7rem 约 11.2px，低于可读性底线（12px）。0.75rem = 12px 是最低安全线 |
| `.download-btn .btn-label small` font-weight | 300 | 400 | 极小字号 + 极轻字重 = 几乎看不见 |
| `.download-note` font-size | 0.85rem | 0.85rem | 保持不变，辅助说明文字 |
| `.download-note` font-weight | 300 | 400 | 统一底线：暗背景上的最低字重不应低于 400 |
| `.footer-links a` font-size | 0.85rem | 0.85rem | 保持不变 |
| `.footer-links a` font-weight | 300 | 400 | 链接需要基本可读性 |
| `.footer-copy` font-size | 0.8rem | 0.8rem | 版权信息可以最小，0.8rem（12.8px）可接受 |
| `.footer-copy` font-weight | 300 | 400 | 暗背景最低字重底线 |

---

## 6. 全局建议

| 项目 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `body` font-weight | 300 | 400 | **最重要的单一改动**。将全局默认字重从 300 提升到 400。300 作为暗色主题的 body 默认值在非 Retina 屏上普遍偏弱。400 是"正常"字重，在 -apple-system 字体下渲染清晰，同时仍然不会显得粗重。这一改动会自动修复大量继承了 300 的元素 |
| 最小 font-size 底线 | 0.7rem (11.2px) | 0.75rem (12px) | 全页面任何文字不应小于 12px，这是中文/英文混排的可读性底线 |
| 暗背景最低字重 | 200 | 300 | 全页面任何暗背景上的文字字重不应低于 300。weight 200 只适合浅色背景上的装饰性大标题 |

---

## 7. 响应式断点补充

| 元素 | 当前移动端值 | 建议值 | 理由 |
|------|-------------|--------|------|
| `.hero-title` (768px 以下) | 2.25rem / 200 | 2.25rem / 300 | 移动端屏幕小、亮度受环境影响大，字重需要跟着桌面端一起升级 |
| `.section-title` (768px 以下) | 2rem（未指定字重） | 2rem / 400 | 同上，确认移动端继承正确的字重 |
| `.step-number` (768px 以下) | 1.5rem / 200 | 1.5rem / 300 | 移动端圆圈缩小为 64px，数字字重需要跟进 |

---

## 8. 调整优先级

按影响面和紧迫性排序：

1. **P0 - 立即修改**：`body` font-weight 300 → 400（一处改动修复全局可读性）
2. **P0 - 立即修改**：`.hero-title` font-weight 200 → 300（首屏主标题可读性）
3. **P1 - 高优先级**：所有 description/body text 的 font-weight 确保 >= 400
4. **P1 - 高优先级**：`.section-title` font-weight 300 → 400
5. **P2 - 中优先级**：Logo letter-spacing 和样式差异化
6. **P2 - 中优先级**：Hero 区域层级间距调整（tagline 缩小、button 字重提升）
7. **P3 - 可后续优化**：feature-title / step-title 字重 500 → 600
8. **P3 - 可后续优化**：download-btn small 最小字号兜底

---

## 9. CSS 变量建议

为便于后续统一管理排版，建议在 `:root` 中定义排版变量：

```css
:root {
  /* Font Sizes */
  --fs-hero-title: 3.5rem;
  --fs-section-title: 2.5rem;
  --fs-step-number: 2rem;
  --fs-card-title: 1.15rem;
  --fs-body: 1rem;
  --fs-small: 0.85rem;
  --fs-min: 0.75rem;     /* 绝不低于此值 */

  /* Font Weights */
  --fw-light: 300;       /* 仅用于大号装饰性标题 */
  --fw-normal: 400;      /* 正文默认 */
  --fw-medium: 500;      /* 按钮、导航 */
  --fw-semibold: 600;    /* 卡片标题、强调 */

  /* Line Heights */
  --lh-tight: 1.25;      /* 大标题 */
  --lh-normal: 1.6;      /* 正文 */
  --lh-relaxed: 1.75;    /* 描述段落 */
}
```

这样后续调整排版只需修改变量值，而非逐个搜索选择器。
