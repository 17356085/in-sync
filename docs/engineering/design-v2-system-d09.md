# D09 · 完整 Design System 与组件规范（阶段 07）

- **所属阶段**：《同频 · 第二轮视觉演进规划 V2.0》阶段 07（M3 · 产品设计体系）
- **前置输入**：[D05 品牌色彩规范](design-v2-color-d05.md)、[D06 图案字体与图标规范](design-v2-patterns-and-icons-d06.md)、[D07 原型选型（融合方案 B+）](design-v2-prototypes-d07.md)
- **实施目标**：将颜色、排版、间距、圆角、层次、图标、纹样、动效、断点、可访问性及**全部基础组件的 8 种完整交互状态**固化为唯一工程参考，供 M5（阶段 11～12）直接转化为 CSS Tokens 与共享 Vue 组件。

---

## 1. 基础设计规范（10 大维度）

| 维度 | 规范定义 |
| --- | --- |
| **1. Color** | 严格遵循 [D05](design-v2-color-d05.md) 三层架构：页面底 `--ui-bg`（`#F8F5EE` / `#202329`）、卡片面 `--ui-surface`（`#FFFEFB` / `#292D35`）、次级面 `--ui-subtle`（`#F0ECE4` / `#353D4B`）、边框 `--ui-border`（`#E5E0D8` / `#3B404A`）、正文 `--ui-ink`（`#30343C` / `#EAE7E0`）、次要 `--ui-muted`（`#5E616B` / `#AEB4C0`）、主交互 `--ui-accent`/`--ui-primary`（`#536788` / `#A2B2D0`·`#586E94`），及 `--ui-success`/`--ui-warning`/`--ui-danger`。 |
| **2. Typography** | 遵循 [D06](design-v2-patterns-and-icons-d06.md) 字号阶梯：帖子主标题 `clamp(1.5rem, 4vw, 2.125rem)`、页面标题 `1.5rem`（手机 `1.25rem`）、列表标题 `1.0625–1.125rem`、阅读正文 `1rem / 1.75`、常规 UI `0.875–0.9375rem / 1.6`、元信息 `0.75–0.8125rem`。 |
| **3. Spacing & Grid** | 4px 基准节奏：`4 / 8 / 12 / 16 / 20 / 24 / 32 / 48px`。卡片内边距桌面 `20–24px`、手机 `14–16px`；列表行内边距桌面 `20–24px`、手机 `16–20px`；四类布局容器沿用 [`App.vue`](../../frontend/src/App.vue)：`standard` / `wide` / `writing`（`min(93vw, 1840px)`）/ `focused`（`max-width: 1080px`）。 |
| **4. Shape** | 小徽章/标签 `6px`；按钮/输入框/菜单项 `8px`；面板与内容卡片 `10px`（`--ui-radius`）；Logo 容器与手机浮动发帖钮 `12px`；状态胶囊/徽点 `999px`。统一使用 `1px solid var(--ui-border)` 分隔。 |
| **5. Elevation** | **去厚重投影**：常规卡片与面板 `box-shadow: none`，依靠 `--ui-bg` 与 `--ui-surface` 的微明度差和 `1px` 细边框建立层次；仅悬浮菜单、搜索联想、弹窗层使用轻阴影 `0 8px 24px rgba(48, 52, 60, 0.08)`（暗色 `rgba(0, 0, 0, 0.35)`）及 `bg-black/30` 遮罩。Z-index 沿用 `30 (floating)` / `40 (navigation)` / `50 (modal)` / `60 (skip-link)`。 |
| **6. Iconography & Button Policy** | 全站业务图标收敛至 [`UiIcon.vue`](../../frontend/src/components/UiIcon.vue)（24×24 viewBox、`stroke-width="1.65"`、圆角线帽）。**按钮图标化优先原则**：高频与通用动作（返回、搜索、关闭、刷新、分页上/下一页、发送、点赞、收藏、回复、编辑格式、预览切换、复制、展开/收起、清除、删除入口、主题切换）**一律优先使用线性图标按钮（`.ui-icon-button`）**，避免文字按钮堆积；带计数按钮采用「`图标 + 数字`」形式；**仅在执行后果需预先明确辨认的主决策动作**（如发布、保存、登录、注册、提交举报、确认注销）保留文字或「图标 + 简短文案」。所有图标按钮必须配 `aria-label`、`title`、`<span class="sr-only">` 及 `≥ 44×44px`（手机 `≥ 48×48px`）热区。 |
| **7. Pattern** | 仅允许在页眉点缀、空状态、公告、边缘窗景使用 [D06](design-v2-patterns-and-icons-d06.md) 纹样；正文与评论流禁止平铺背景纹理。 |
| **8. Motion** | 仅用于真实交互反馈：颜色/背景过渡 `160–180ms ease-out`；菜单/折叠展开 `200ms ease-out`；L3 品牌声柱 hover/focus 微脉冲 `420ms ease-out`；`@media (prefers-reduced-motion: reduce)` 下强制缩至 `0.01ms` 或静止。 |
| **9. Breakpoints** | `< 640px`（紧凑手机，单列、`16px` 边距）、`640px–1023px`（大屏手机/平板，沿用移动端导航层级避免错位）、`>= 1024px`（桌面端，启用左导航栏、多栏阅读目录、浮动同频助手与边缘插画）。 |
| **10. Accessibility** | 正文对比度 ≥ 4.5:1、大字/图标 ≥ 3:1；桌面图标按钮 ≥ 44×44px，移动端主按钮 ≥ 48×48px（输入域 `font-size: 16px` 防 iOS 自动缩放）；全站可见焦点环 `2px solid var(--ui-accent)`、`outline-offset: 3px`；完整支持 `forced-colors: active` 与 `Esc`/`Tab` 弹窗焦点管理。 |

---

## 2. 核心组件 8 态行为与样式规范

所有基础组件均须显式实现以下 8 种状态（不可仅设计 Default 默认态）：

| 组件 | Default（默认） | Hover（悬停） | Active（按下） | Selected（选中/激活） | Focus（键盘聚焦） | Disabled（禁用） | Loading（加载中） | Error（错误） |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Button · 图标按钮（高频首选）** | 44×44px 透明框 + `--ui-muted` 线性图标 | `--ui-subtle` 底 + `--ui-ink` 图标 | `--ui-border` 微加深（`scale(0.96)`） | `--ui-accent-soft` 底 + `--ui-accent` 图标（`aria-pressed="true"`） | `2px` `--ui-accent` 外框（偏移 3px） | `opacity: .45`，无悬停变色 | 禁用点击 + 微脉冲/旋转指示 | 旁显 `--ui-danger` 行内状态 |
| **Button · 主决策按钮（仅保留关键文案）** | `--ui-primary` 底 + `#FFFFFF` 字 | `--ui-primary-hover` | `--ui-primary-active`（`scale(0.99)`） | `aria-pressed="true"` 时配边框加强 | `2px` `--ui-accent` 外框（偏移 3px） | `opacity: .48`，`cursor: not-allowed` | 保留原宽度防抖动 + 转圈/文案「处理中…」+ `aria-busy` | 触发处旁显 `--ui-danger` 行内反馈 |
| **Button · 次级兜底按钮（仅明确后果场景）** | `--ui-surface` 底 + `1px --ui-border` + `--ui-ink` | `--ui-subtle` 底 | `--ui-border` 微加深 | `--ui-accent-soft` 底 + `--ui-accent` 字/边框 | 同上统一焦点环 | `opacity: .45` | 按钮禁用 + 状态文案 | 局部展示错误条，允许重试 |
| **Input / Textarea / Select** | `--ui-surface` 底 + `1px --ui-border` + `--ui-ink`，占位符 `--ui-muted` | 边框过渡为 `--ui-muted` 50% 混合 | 保持输入焦点态 | 关联下拉激活时边框 `--ui-accent` | `border-color: var(--ui-accent)` + 统一外框 | `--ui-subtle` 底 + `opacity: .6` | 右侧轻量加载指示，保留已有输入值 | `border-color: var(--ui-danger)` + `aria-invalid="true"` + 下方 `--ui-danger` 说明 |
| **Tag / Status Pill** | `--ui-subtle` 底 + `--ui-muted` 字（可点击标签 `min-height: 28px`） | `--ui-accent-soft` 底 + `--ui-accent` 字 | 轻微底色加深 | `--ui-accent-soft` 底 + `--ui-accent` 字 + `1px` `--ui-accent` 边框 | 统一焦点环 | `opacity: .45` | 骨架屏条 `.ui-skeleton` | 失败标签改用 `--ui-danger-soft` + `--ui-danger` |
| **Card / List Row** | 列表项底 `--ui-surface` + 底部 `1px --ui-border`；独立卡片四周 `1px --ui-border` | `color-mix(in srgb, var(--ui-subtle) 45%, var(--ui-surface))` | 轻触高亮反馈 | 列表选中（如当前会话/当前举报）使用 `--ui-accent-soft` + 左侧 `3px --ui-accent` 指示条 | 整卡可点击链接或内部标题链接显示焦点环 | 半透明并禁用操作按钮 | 骨架屏占位（保持近似行高防 CLS） | 卡片内嵌 `.ui-error` 提示条 + 重试按钮 |
| **Message Bubble（聊天）** | 对方：`--ui-subtle` 底 + `--ui-ink` 字；己方：`--ui-primary` 底 + `#FFFFFF` 字（或暖纸浅蓝强调） | 轻显操作条（复制/举报/2 分钟内撤回） | 按钮按压反馈 | 选中/定位锚点高亮 `2px --ui-accent` 描边 | 消息内链接/按钮独立聚焦 | 已撤回/已隐藏消息转为灰色墓碑占位块 | 发送中消息带「发送中」低饱和角标 | 发送失败：气泡旁显示 `--ui-danger` 叹号 +「重试发送」按钮 |
| **Dialog / Popover** | `--ui-surface` 底 + `1px --ui-border` + 轻投影；遮罩 `bg-black/30` | 关闭/项内悬停 `--ui-subtle` | 确认按钮防连点锁定 | Tab 切页按钮 `aria-pressed="true"` 高亮 | 挂载自动聚焦面板或首控件，`Tab` 焦点陷阱、`Esc` 关闭并归还触发焦点 | 提交中禁用关闭与表单控件 | 面板顶部/按钮显示进行中，不清除用户已填内容 | 顶部 `role="alert"` 使用 `--ui-danger-soft` + `--ui-danger` |
| **Pagination & Feedback** | 页码输入框 `--ui-field` + 前后 `44px` 图标按钮；反馈条对应 `--ui-success`/`warning`/`danger` 软底+边框 | 上/下一页按钮 `--ui-subtle` | 按下状态 | 当前页码数字高亮 | 页码输入框与按钮均有完整焦点环 | 第 1 页禁上一页；末页禁下一页 | 翻页加载中禁用跳转防并发覆盖（保留现有请求序号保护） | 错误提示条置于列表或操作点就近位置，带可操作恢复按钮 |

---

## 3. 组件落地归属映射（衔接阶段 11 工程化）

- 将 [`main.css`](../../frontend/src/assets/main.css) 拆分为 `styles/tokens/{primitive,semantic,themes}.css` + `styles/components.css`，向后兼容保留所有 `.ui-*` 类名。
- 所有含硬编码色/旧 `brandDay` 的组件（`ConfirmDialog`、`ReportDialog`、`SearchBox`、`NotificationsMenu`、`SidebarLeft`、`AuthVerifyBlock`、`AuthQrLogin`、`Pagination`）均在 M5 Batch 02～03 统一切至本规范定义的 8 态组件实现。
