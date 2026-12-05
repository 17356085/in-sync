# D08 · 全量页面 UI/UX 与响应式规范（阶段 08）

- **所属阶段**：《同频 · 第二轮视觉演进规划 V2.0》阶段 08（M3 · 产品设计体系）
- **前置输入**：[D01 全量路由盘点](design-v2-audit-d01.md)、[D07 融合方案 B+](design-v2-prototypes-d07.md)、[D09 Design System](design-v2-system-d09.md)
- **真实范围声明**：本规范严格覆盖 [D01](design-v2-audit-d01.md) 盘点的 **28 个真实路由页面 + AuthModal 认证浮层**；仓库当前不存在「课程表」模块，遵循「不脱离现有业务功能、不删减既有功能」原则，不在设计稿中虚构未实现功能。

- **交互控件硬原则**：**全站按钮尽量采用线性图标而非文字按钮**——返回、搜索、关闭、刷新、上下翻页、点赞、收藏、回复、发送、复制、删除、编辑格式、预览切换、主题切换等一律优先使用 `.ui-icon-button`（配 `aria-label`、`title`、`<span class="sr-only">` 与 44/48px 点击热区）；仅「发布、保存、登录、注册、提交举报、确认注销」等后果需明确辨认的主动作保留简洁文字。

---

## 一、P0 · 核心主链路页面规范

### 1. 全局框架与导航（`App.vue` / `AppHeader` / `SidebarLeft` / `MobileNavigation` / `AiChat`）
- **桌面端（`>= 1024px`）**：
  - 顶栏统一采用 `--ui-surface` + `1px` `--ui-border` 底线：左侧 L3 标识 +「同频 InSync」；中间圆润搜索框（支持「搜帖子 / 搜用户」切换、搜索历史、热门搜索词与用户联想）；右侧主题切换、主色「发帖」按钮、通知菜单与头像菜单。
  - 左侧导航栏（宽 `174–208px`）：分「浏览（分区折叠列表 / 发现 / 排行榜）」与「我的（关注动态 / 消息 / 我的帖子 / 我的收藏 / 我的举报 / 审核与管理）」两组，图标全部切换为 [`UiIcon.vue`](../../frontend/src/components/UiIcon.vue) 线性图标，激活项使用 `--ui-accent-soft` + `--ui-accent`。
  - 宽屏边缘：仅在 `/discover`、`/sections`、`/feed`、`/ranking` 的左侧页边极低对比度呈现手绘窗枝与纸飞机（用户可在资料设置关闭）。
  - 浮动「同频助手」右下角常驻入口（L3/声波标识 + 暖纸白对话浮窗，桌面保留、手机隐藏入口改由 `/me` 进入）。
- **移动端（`< 1024px`）**：
  - 一级标签页顶栏保留品牌、搜索触发器、通知铃铛；子路由页顶栏左侧显示 `48px` 返回上一页按钮。
  - 底部固定 5 项同级导航（发现 / 分区 / 动态 / 排行 / 我的），所有触控项 `>= 48px`；浏览类页面右下角保留 `+ 发帖` 浮动按钮；输入法激活（`mobile-input-active`）时自动收起底栏与浮动按钮。

### 2. 用户认证体系（`AuthModal` + `AuthLoginForm` + `AuthRegisterForm` + `AuthQrLogin` + `AuthVerifyBlock` + 4 个独立认证页）
- **交互与布局**：
  - `AuthModal` 在桌面保留「左扫码区（`--ui-subtle`）+ 右密码/验证码登录注册区（`--ui-surface`）+ 底部第三方 OAuth 按钮」，手机端自动改为垂直流；清理 `AuthVerifyBlock` 与 `AuthQrLogin` 的冷灰/旧蓝硬编码。
  - 独立全屏 `focused` 布局页面（`AuthOAuthCallback`、`AuthQrConfirm`、`AuthPasswordReset`、`AccountClosed`）居中卡片宽度控制在 `max-w-md`～`max-w-lg`，成功/失败/警告状态全部改用 D05 语义色（`--ui-success`/`--ui-danger`/`--ui-warning`）。
  - **品牌接入点（M4 预留）**：登录弹窗左侧扫码区上方或独立登录页留白处接入小音与小响「窗边日常」轻量插画（确保不挤占表单操作）。
- **契约守卫**：严格保留 OAuth `browserProof`、防旧请求覆盖新意图、Turnstile/Mock 验证块以及禁止自动合并邮箱等现有安全契约。

### 3. 发现、分区与关注动态（`Discover` / `SectionsList` / `FollowingFeed`）
- **发现页（`Discover` · 融合方案 B+）**：
  - 主流采用 `1px` `--ui-border` 分隔的扁平讨论列表（`.ui-list-row`），按「分区胶囊 + 作者/时间 → 标题 → 两行摘要 → 标签与点赞/回复数」自然阅读顺序排列。
  - 右栏 `DiscoverContext` 保留：热门标签卡、`BrandIllustration` 文学阅读入口卡、其他分区快捷跳转、登录后显示的关注动态摘要与最近浏览面板。
  - 空结果/搜索无结果时接入小音（放大镜）手绘空状态插画 + 一键「清空筛选 / 发布新帖」引导。
- **分区页（`SectionsList`）与关注动态（`FollowingFeed`）**：
  - 分区页保持可用全宽卡片网格（`1px` 细边框，去除厚重阴影）；关注动态保留未登录引导与真实时间线分页契约，异常提示统一使用 `--ui-danger`。

### 4. 帖子详情、评论与写作画布（`ThreadDetail` + 4 子组件 / `ThreadCreate` / `ThreadEdit`）
- **阅读页（`ThreadDetail` · 吸收方案 A 人文排版）**：
  - 采用 `wide` 容器，标题、作者信息、可选 AI 摘要与正文严格左对齐同一基线；正文限制舒适阅读行宽（`~68ch`）、`1.75` 行高；桌面端目录贴右侧粘性跟随，手机端收折到正文上方并保留底部/浮层「查看评论 / 写回复」直达操作。
  - 评论区（`Comments` / `CommentsList` / `CommentsComposer`）：移除 `CommentsList` 的 `brandDay`/`brandNight` 高亮色，改用 `--ui-accent-soft` + `2px --ui-accent` 锚点高亮；明确区分主楼层与引用回复缩进引导线，保留「Markdown 编辑 + 按需预览 + 图片上传 + 举报」完整功能。
- **写作页（`ThreadCreate` / `ThreadEdit`）**：
  - 沿用 `writing` 宽幅画布，粘性页头保持双列 Grid 布局（左标题与草稿状态、右发布/保存按钮），格式工具栏紧贴正文区（CodeMirror 6 实时排版 + 一键源码切换），分区与标签置于正文后，保留按账号隔离的自动草稿防抖保存与离页保护。

### 5. 即时通信（`Messages` / `ChatFriendPicker`）
- **桌面端与移动端结构**：
  - 桌面采用「左侧窄会话列表（`280–320px`）+ 右侧宽主对话区 + 按需展开群管理抽屉」；移动端采用「会话列表 → 进入对话窗口 → 返回列表」逐层流转，避免小屏双栏挤压。
  - 消息气泡与状态严格对齐 [D09](design-v2-system-d09.md)（己方 `--ui-primary`，对方 `--ui-subtle`，发送中/失败重试、2 分钟内撤回墓碑提示、单成员禁言状态提示条）。
  - 空会话/空消息箱接入小响（空白信箱/纸飞机）柔和手绘插画；「好友 / 请求 / 好友申请 / 设置（陌生私信开关）」5 个标签页视觉全部统一到 `--ui-*` 胶囊标签与列表行。
- **契约守卫**：改造后必须全量回归非好友每日 10 条配额、陌生人请求拦截、拉黑过滤、WS 断线重连及按 `seq` REST 补拉逻辑。

---

## 二、P1 · 重点功能页面规范

| 域 | 涉及页面 | UI/UX 重点改造要求 |
| --- | --- | --- |
| **搜索** | `UsersSearch` + `SearchBox` | 清理 `SearchBox` 37 处 `gray-*` 与 4 处旧品牌色；下拉建议与历史记录使用 `--ui-surface` + `--ui-accent-soft` 高亮；`UsersSearch` 卡片网格统一细边框与 `UiIcon`。 |
| **社交与个人主页** | `UserProfile`、`UserRelations` | `UserProfile` 顶部资料区去冷灰背景、规范关注/私信/拉黑按钮主次层级；`UserRelations` 修复 `--ui-danger` 错误提示，统一关注/粉丝标签页切换。 |
| **个人内容与足迹** | `MobileMe`、`RecentHistory`、`MyThreads`、`MyPosts`、`MyBookmarks`、`MyReports` | `MobileMe` 11 处内联 SVG 全部迁移至 `UiIcon.vue`；`MyBookmarks` 空状态接入小响抱笔记本插画；`MyReports` 状态胶囊（待审核/已处理/已驳回）接入 D05 语义色；`RecentHistory` 清理红/灰硬编码。 |
| **排行榜** | `Ranking` | **重点清债对象**（当前含 73 处 TW 色 / 12 处旧品牌色 + 未定义 `--ui-danger`）：Top 1～3 徽章改用暖金 `#E7B94F` / 雾蓝 `#536788` / 灰青 `#829692` 语义化排序标记，其余行恢复一致的 `.ui-list-row` 与 `--ui-surface`。 |
| **设置与账号安全** | `Settings`（4 子标签）、`SettingsSecurity`、`SettingsAccountData`、`SettingsRecoveryEmail`、`SettingsAccountClosure` | 清理所有内联 hex 警告/成功框，统一复用 `.ui-alert-warning` / `.ui-alert-success` / `.ui-alert-danger` 语义提示块；危险注销流程（`SettingsAccountClosure`）保留二次确认与手机/邮箱验证步骤，视觉强化危险警示边界但不误导点击。 |
| **AI 助手与摘要** | `AiChat`、`ThreadDetailSummary` | 保持工作区已完成的「同频助手」品牌命名、声波标志与紧凑摘要逻辑；在 M5 微调气泡与表面 Token 映射即可。 |

---

## 三、P2 · 社区治理与品牌页面规范

| 域 | 涉及页面 | UI/UX 重点改造要求 |
| --- | --- | --- |
| **社区治理** | `AdminReports`、`AdminCommunity` | 保持 `wide` 清晰工作台结构；审核状态（待处理/已隐藏/已恢复/驳回）与操作审计表格统一至 D05 语义胶囊色与 `--ui-border` 表格线；清理内联 hex 成功框；保留所有管理员/版主范围鉴权与确认弹窗。 |
| **品牌与角色介绍** | 新增评估项（`/about` 或弹窗入口） | 如进入 M4/M5 时确认需要集中展示「关于同频」与小音/小响设定故事（不干扰普通浏览），可作为独立懒加载静态页接入页脚入口，确保零增加首屏体积。 |

---

## 四、进入 M4 与 M5 前的验收基准

- 本规范完成标志着 **M3（阶段 06～08）** 设计体系全部收口；
- 接下来将依次推进 **M4（阶段 09～10：按已锁定的第 2 节清晰日系手绘基准制作小音/小响独立产品资产与克制动效方案）**，随后再切入 **M5（阶段 11～12：代码落地与 Batch 01～10 分批迁移）**。
