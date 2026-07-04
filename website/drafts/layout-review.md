# Layout Review: design-a-starry.html

审查日期：2026-02-16

---

## 1. Hero 区域布局

### 整体判断

当前 `max-width: 1200px` 下，文字区 `flex:1` + 截图区固定 `480px` + gap `4rem`（64px），意味着文字区实际可用宽度约为 `1200 - 480 - 64 = 656px`。比例约为 **57% : 43%**，这个比例整体合理，但 gap 偏大，可以微调。

截图的 mockup-screen 480px + mockup-base 520px，base 比 screen 宽 40px，笔记本底座比例恰当。但 480px 的截图在 1200px 容器中占比 40%，视觉上会显得截图偏大，尤其加上浮动动画后占据大量视觉注意力，有可能抢夺文字区的焦点地位。

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.hero` max-width | 1200px | 1200px（保持） | 主流宽屏布局标准，无需修改 |
| `.hero-inner` gap | 4rem (64px) | 3rem (48px) | 4rem 在 1200px 内偏宽松，3rem 让左右两区更紧凑连贯，同时仍有充足呼吸空间 |
| `.hero-mockup` flex | 0 0 480px | 0 0 440px | 缩小 40px 让文字区获得更多空间（约 712px），文字:截图比例调整为 **62%:38%**，让标题和描述成为更明确的视觉焦点 |
| `.mockup-screen` width | 480px | 440px | 与 hero-mockup 同步缩小，截图依然清晰但不会过分抢眼 |
| `.mockup-base` width | 520px | 480px | 保持 base 比 screen 宽约 40px 的底座比例 |
| `.hero-title` font-size | 3.25rem | 3.5rem | 适当放大标题，在截图缩小后进一步强化文字区的视觉重量 |
| `.hero-desc` max-width | 500px | 520px | 微调，避免长中文句子过多换行 |
| `.hero` padding | 72px 2rem 2rem | 72px 2rem 4rem | 底部 padding 增大，hero 区域底部留白不足，与下方 features section 的 7rem padding 衔接时会感觉两区挤在一起 |

### 浮动动画补充

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `@keyframes float` translateY | -10px | -8px | 浮动幅度可略减，10px 在 440px 尺寸下稍显跳跃，8px 更沉稳 |

---

## 2. Features 网格布局

### 整体判断

3 列 + gap 1.5rem（24px），在 1200px 容器中每张卡片宽度约为 `(1200 - 24*2) / 3 = 384px`，配合 padding 2rem（32px），内容区约 320px。6 张卡片排成 2 行 3 列，整体紧凑。

主要问题：gap 1.5rem 偏窄，暗色卡片之间几乎没有"呼吸感"，尤其在深色背景下，卡片间距太小会让整个 grid 显得沉闷拥挤。border-radius 20px 与 gap 1.5rem 的关系也不太协调 -- 圆角很大但间距很小，给人一种"鼓鼓囊囊挤在一起"的感觉。

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.features-grid` gap | 1.5rem (24px) | 2rem (32px) | 增加卡片间距，让暗色背景的呼吸感更好。32px gap 配合 20px 圆角，比例更和谐 |
| `.feature-card` padding | 2rem (32px) | 2.25rem (36px) | 微增内边距，卡片内容不显局促，特别是中文多行描述时需要更多空间 |
| `.feature-card` border-radius | 20px | 16px | 20px 圆角在约 380px 宽的卡片上偏大，16px 更均衡，也和下载按钮 16px 圆角统一 |
| `.feature-icon` font-size | 2rem | 1.75rem | 当前 2rem 的 emoji 图标相对卡片内容偏大，1.75rem 让图标与标题的层级更分明 |
| `.feature-icon` margin-bottom | 1rem | 1.25rem | 图标缩小后适当增加底部间距，维持视觉节奏 |
| `.section-header` margin-bottom | 4rem (64px) | 3.5rem (56px) | 4rem 让标题与卡片网格之间稍显断裂，3.5rem 保持充足间距但更连贯 |

---

## 3. Steps 区域布局

### 整体判断

3 个 step 水平排列，gap 3rem（48px），每个 step-item max-width 280px，圆圈 80px。虚线 steps-line 用 `top: 40px` 穿过圆圈中心（80px/2 = 40px），定位精确。

整体布局合理，但有几处可优化：

1. step-number 圆圈 80px 在桌面端偏大，与文字内容（标题 1.2rem + 描述 0.95rem）的比例不协调，圆圈过于突出。
2. gap 3rem 在 1200px 内 3 个 280px 元素之间是合理的（总宽 280*3 + 48*2 = 936px），但 steps-line 宽度 60% = 720px，而 3 个圆心之间的实际距离约为 328px*2 = 656px，虚线略长于需要。

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.step-number` width/height | 80px | 68px | 缩小圆圈，让它作为"序号标记"而非"视觉重心"，与文字内容的比例更协调 |
| `.step-number` font-size | 1.75rem | 1.5rem | 配合圆圈缩小，保持数字在圈内的舒适比例 |
| `.step-number` margin-bottom | 1.5rem | 1.25rem | 圆圈缩小后间距同步微调 |
| `.steps-line` top | 40px | 34px | 圆圈改为 68px 后，中心线位置变为 34px |
| `.steps-line` width | 60% | 55% | 收窄虚线使其更贴合两端圆圈之间的实际距离 |
| `.steps-container` gap | 3rem (48px) | 3rem（保持） | 当前间距合理，3 个 step 在 1200px 中分布均匀 |
| `.step-item` max-width | 280px | 280px（保持） | 280px 配合中文内容宽度恰当 |

---

## 4. Section 间距

### 整体判断

当前各 section 统一 `padding: 7rem 2rem`（112px 上下），在暗色星空主题下，这个留白量总体偏大。7rem 的垂直 padding 让每个 section 间距约 14rem（224px），在非内容密集型页面上容易让用户感觉"滚了很多但看到很少"。

但这取决于设计意图 -- 如果目标是"大气、舒展、沉浸感"，7rem 可以保留。如果更偏向"紧凑、信息密度适中"，建议缩减。综合"大气、留白充足但不空洞"的目标，取折中值。

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `section` padding | 7rem 2rem (112px) | 6rem 2rem (96px) | 缩减 16px，仍然大气但不至于空洞。14rem(224px) 减少到 12rem(192px)的 section 间距更紧凑 |
| `.section-header` margin-bottom | 4rem (64px) | 3.5rem (56px) | 已在 Features 中提及，统一调整。标题与内容的关联性更强 |
| `.header` height | 72px | 72px（保持） | 72px 是业界标准 header 高度，无需修改 |
| `.hero` padding-top | 72px | 72px（保持） | 与 header 高度匹配，避免内容被遮挡 |
| `.footer` padding | 3rem 2rem | 3rem 2rem（保持） | footer 间距适中 |
| `.download-section` 与 footer 之间 | 无特殊处理 | 无需修改 | download section 6rem padding-bottom + footer 3rem padding-top = 9rem，作为页面结尾的收束感恰当 |

### section 间距总结（调整后预期）

| 相邻区域 | 调整后间距 | 评价 |
|----------|-----------|------|
| Hero -> Features | hero底padding 4rem + features顶padding 6rem = 10rem (160px) | 适中，hero 到正文的自然过渡 |
| Features -> Steps | 6rem + 6rem = 12rem (192px) | 大气不空洞 |
| Steps -> Download | 6rem + 6rem = 12rem (192px) | 统一节奏 |
| Download -> Footer | 6rem + 3rem = 9rem (144px) | 页面收束感好 |

---

## 5. 响应式适配

### 断点设置审查

当前两个断点 `1024px` 和 `768px`，覆盖了"小笔记本/平板横屏"和"平板竖屏/手机"两个关键场景。

| 断点 | 当前处理 | 审查意见 |
|------|----------|----------|
| 1024px | hero gap 2rem, mockup 400px, features 2列 | 基本合理 |
| 768px | hero 垂直排列, mockup 320px, features 1列, steps 垂直 | 基本合理 |

### 具体问题与建议

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| 新增断点 480px | 无 | 新增 `@media (max-width: 480px)` | 当前 768px 断点直接覆盖到最小屏幕，但 480px 以下（小屏手机）有些值仍偏大 |
| `.hero-title`@480px | 2.25rem（沿用 768px） | 1.85rem | 小屏手机上 2.25rem 的标题仍然偏大，特别是中文需要更多横向空间 |
| `.section-title`@480px | 2rem（沿用 768px） | 1.75rem | 同理，小屏幕下节标题适当缩小 |
| `.mockup-screen`@768px | 320px | 300px | 768px 断点下手机竖屏 mockup 320px 占比偏大（320/768=42%），300px 更合适 |
| `.mockup-base`@768px | 350px | 330px | 与 screen 保持一致的缩放比 |
| `.hero-mockup`@768px order | -1 | -1（保持） | 移动端截图在上是合理的设计选择 |
| `.hero-mockup`@768px margin-bottom | 1rem | 2rem | 截图与下方文字间距偏小，1rem 太紧凑 |
| `section`@768px padding | 4rem 1.25rem | 4rem 1.5rem | 1.25rem 的水平 padding 在 768px 宽度下偏窄（仅 20px），内容太贴近屏幕边缘。1.5rem（24px）更安全 |
| `.feature-card`@768px padding | 1.5rem | 1.5rem（保持） | 移动端 1.5rem 合理 |
| `.steps-container`@768px gap | 2.5rem | 2rem | 移动端垂直排列后 2.5rem 偏大，2rem 更紧凑，减少滚动量 |
| `.download-btn`@768px max-width | 280px | 300px | 280px 在移动端显得偏窄，300px 让按钮更饱满有分量 |
| `.header`@768px padding | 0 1.25rem | 0 1.5rem | 与 section 水平 padding 统一，保持整体边距一致性 |

### 建议新增的 480px 断点

```css
@media (max-width: 480px) {
  .hero-title {
    font-size: 1.85rem;
  }

  .section-title {
    font-size: 1.75rem;
  }

  .hero-desc {
    font-size: 1rem;
  }

  .mockup-screen {
    width: 260px;
  }

  .mockup-base {
    width: 285px;
    height: 10px;
  }

  .step-number {
    width: 56px;
    height: 56px;
    font-size: 1.25rem;
  }

  .download-btn {
    max-width: 100%;
    padding: 0.875rem 1.5rem;
  }
}
```

### 1024px 断点补充

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.mockup-screen`@1024px | 380px | 360px | 配合建议的全局缩小（440px -> 360px），比例更平滑 |
| `.mockup-base`@1024px | 420px | 395px | base 比 screen 宽约 35px |
| `.hero-mockup`@1024px flex | 0 0 400px | 0 0 380px | 与 screen 同步调整 |
| `section`@1024px padding | 无特殊处理 | 5.5rem 2rem | 1024px 下 7rem（或调整后的 6rem）仍偏大，5.5rem 更适合中等屏幕 |

---

## 6. 下载区域

### 整体判断

下载按钮 `min-width: 200px, padding 1rem 2rem, border-radius 16px`，3 个按钮横排 gap 1.25rem。在桌面端 1200px 容器中，3 个约 200px 的按钮总宽约 `200*3 + 20*2 = 640px`，居中显示占比 53%，留白充足。

| 元素 | 当前值 | 建议值 | 理由 |
|------|--------|--------|------|
| `.download-btn` min-width | 200px | 220px | 200px 在中文"下载适用于 macOS"的布局下略窄，220px 让按钮内部更宽松 |
| `.download-btn` padding | 1rem 2rem | 1.125rem 2rem | 垂直 padding 微增（16px -> 18px），让双行文字（小标题+平台名）有更多呼吸空间 |
| `.download-btn` border-radius | 16px | 14px | 16px 在按钮高度约 60px 时圆角比例偏大（>25%），14px 更稳重 |
| `.download-buttons` gap | 1.25rem (20px) | 1.5rem (24px) | 按钮间距微增，与 features-grid gap（建议 2rem）形成合理的层级关系 |
| `.download-buttons` margin-bottom | 2rem | 2.5rem | 按钮与下方 note 文字间距略增，让"iOS 因系统限制暂不支持"这行注释不会感觉紧贴按钮 |
| `.download-btn .btn-icon` font-size | 1.5rem | 1.5rem（保持） | SVG 28x28 配合按钮尺寸合理 |
| `.download-btn .btn-label small` font-size | 0.7rem | 0.75rem | 0.7rem 在某些设备上可能过小影响可读性，0.75rem 是移动端可读性的安全下限 |
| `.download-note` font-size | 0.85rem | 0.85rem（保持） | 注释文字大小合适 |

---

## 7. 全局统一性问题

以下是跨 section 的统一性问题：

| 问题 | 当前状态 | 建议 | 理由 |
|------|----------|------|------|
| 圆角体系不统一 | feature-card 20px, download-btn 16px, mockup-screen 12px, btn-glass 9999px | 建立圆角层级：按钮 pill(9999px), 卡片 16px, 容器 12px, 小元素 8px | 减少视觉噪音，统一设计语言 |
| section-subtitle max-width | 600px | 560px | 600px 在中文排版下每行可容纳约 28 个汉字，偏多。560px（约 26 字）更适合阅读 |
| body line-height | 1.6 | 1.6（保持） | 中文排版 1.6 行高是合理值 |
| `.hero-desc` line-height | 1.8 | 1.75 | 1.8 略大，与全局 1.6 的差距过大。1.75 仍然宽松但更协调 |

---

## 8. 修改优先级建议

按影响面和紧迫性排序：

| 优先级 | 修改项 | 影响 |
|--------|--------|------|
| P0 (推荐立即修改) | features-grid gap 1.5rem -> 2rem | 卡片间距过小是最明显的视觉问题 |
| P0 | section padding 7rem -> 6rem | 减少空洞感 |
| P1 (建议修改) | hero-inner gap 4rem -> 3rem | 改善 hero 左右区域的连贯性 |
| P1 | hero-mockup 480px -> 440px（及相关） | 改善文字/截图焦点比例 |
| P1 | step-number 80px -> 68px | 改善步骤区域的视觉比例 |
| P1 | 新增 480px 断点 | 小屏手机体验改善 |
| P2 (可选优化) | feature-card border-radius 20px -> 16px | 圆角体系统一 |
| P2 | download-btn 微调 | 下载区域细节优化 |
| P2 | 768px 断点微调（padding、间距） | 移动端细节 |
| P3 (低优先级) | hero-title 放大至 3.5rem | 文字焦点强化 |
| P3 | 各处 line-height 微调 | 排版细节 |

---

## 总结

整体页面布局框架成熟，暗色星空主题的视觉层次做得不错。主要问题集中在：

1. **间距偏大** -- section padding 7rem、hero gap 4rem 让页面"呼吸感"有余但"紧凑感"不足，在中等长度的内容页上容易感觉空洞。
2. **Features 卡片 gap 偏小** -- 与整体偏大的间距风格矛盾，是唯一一处间距偏小的地方，反而更需要增大。
3. **Hero 截图尺寸偏大** -- 480px 截图在 1200px 容器中占比过高，略微抢夺了文字区的视觉焦点。
4. **圆角体系不统一** -- 20px、16px、12px、9999px 混用，缺少明确的设计 token 层级。
5. **缺少 480px 小屏断点** -- 768px 直接覆盖到最小屏幕，小屏手机体验有优化空间。

以上建议均为渐进式调整，不涉及结构重构，可逐项验证后采纳。
