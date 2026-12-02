# D01 · 同频前端视觉现状审计报告（阶段 00）

- **审计对象**：`InSync` 前端（[`frontend/`](../../frontend/README.md)）及关联布局测试（[`tests/e2e/playwright/`](../../tests/README.md)）
- **审计基线**：本地分支 `codex/community-design-language`，`HEAD 062d83d`（*Unify the community visual language and refine reading layouts*），含工作区尚未提交的 36 个修改文件与 2 个新增文件
- **对标规划**：《同频 · 第二轮视觉演进规划 V2.0》阶段 00（M1）
- **状态标注**：文中明确区分 **已验证**（本次实测或源码直接核对）、**待验证**（未在本轮启动浏览器/真机实测）与 **建议**

---

## 1. 基线校准：远程 `f500523` vs 当前本地真实状态

V2.0 初步规划引用的远程审计基于 `f500523`，而当前本地仓库已经推进了多次视觉与布局重构提交（`19c330e`、`062d83d`）及尚未提交的收口改动。继续协同推进前须以此真实基线为准：

| 维度 | 远程 `f500523` 状态 | 当前本地真实状态（已核对） | 协同影响 |
| --- | --- | --- | --- |
| **主色与 `--ui-*` 变量** | 冰蓝体系（`#F3F7FC` / `#1D4ED8`；暗色 `#101625` / `#B3BBFF`） | 工作区已切为冷调灰白 + 深雾蓝（`#F5F6F8` / `#495F85`；暗色 `#141A24` / `#B3C3DD`） | 当前色板仍非 V2.0 目标的**暖纸白 `#F8F5EE` + 雾蓝 `#536788` / `#7887A5`**，阶段 03/M5 须基于 V2.0 色板正式重映射 |
| **品牌标识 `BrandBar.vue`** | 存在旧 `Beta` 标识 | `Beta` 已移除，现为 [`IconSite.vue`](../../frontend/src/components/icons/IconSite.vue) + [`BrandBar.vue`](../../frontend/src/components/header/BrandBar.vue) 声波微动效 | 阶段 02 新 Logo 设计可直接基于现入口演进 |
| **AI 助手与插画** | 旧「客服小祥」与外链头像 | 工作区已替换为「同频助手」（[`AiChat.vue`](../../frontend/src/components/AiChat.vue)），边缘新增窗枝纸飞机 [`window-paper-plane.webp`](../../frontend/src/assets/brand/window-paper-plane.webp) | 淘汰的 `shore-left/right-*.webp` 仍留在仓库未清理；小音、小响正式资产尚未归档进源码 |
| **统一线性图标** | 分散内联 SVG / 文字符号 | 新增 [`UiIcon.vue`](../../frontend/src/components/UiIcon.vue)（41 个线性路径），部分页面已接入 | `SidebarLeft.vue`（12 处）、`MobileMe.vue`（11 处）等仍有大量内联 `<svg>` 未统一 |
| **路由模块真实范围** | 路线草案提及「课程表、排行榜」 | [`router/index.ts`](../../frontend/src/router/index.ts) 共有 30 条路由、28 个独立页面组件，**无「课程表」模块** | 按「不脱离现有业务功能」原则，仅覆盖现有真实页面 |

---

## 2. 技术栈与前端工程基线（已验证）

依据 [`package.json`](../../frontend/package.json)、[`vite.config.ts`](../../frontend/vite.config.ts) 与本轮实测命令结果：

- **框架与构建**：Vue `3.5.44`、TypeScript `5.9.3`（`strict`）、Vite `6.4.4`、Pinia `3.0.4`、Vue Router `4.6.4`、Tailwind CSS `3.4.19` + `@tailwindcss/typography`、CodeMirror 6、`markdown-it` + `katex` + `highlight.js`（懒加载分包）。
- **代码体量**：`frontend/src/` 共 **174** 个非测试源码文件，其中页面及页面子组件 `.vue` **39** 个、公共/业务组件 `.vue` **38** 个、根组件 [`App.vue`](../../frontend/src/App.vue) **1** 个（合计 **78** 个 `.vue` 文件）。

### 2.1 构建、检查与测试基线（已实测通过）

| 检查命令 | 结果 | 关键指标 / 说明 |
| --- | --- | --- |
| `node scripts/Check-Repository.mjs` | 通过 | 校验 708 个 Java、321 个前端源码、1050 条本地导入、293 条工程文档链接，0 错误 |
| `eslint . --max-warnings=0` | 通过 | 0 error，0 warning |
| `vue-tsc --noEmit -p tsconfig.json` | 通过 | 0 类型错误 |
| `vitest run` | 通过 | **146** 个测试文件、**1626** 条用例全部通过 |
| `vite build` | 通过 | 756 个模块；主入口 CSS `83.29 kB`（gzip `14.84 kB`），主入口 JS `149.86 kB`（gzip `49.04 kB`），`vue-vendor` `108.27 kB`（gzip `42.07 kB`），`app-vendor` `82.24 kB`（gzip `30.98 kB`） |
| `node scripts/check-initial-load.mjs` | 通过 | 见下表首屏体积基线 |

> 注：本机沙箱环境下直接调用 `pnpm` 会因读取用户目录下全局配置触发 `EPERM`，上述检查通过 `frontend/node_modules/.bin/` 直接执行同一套工具链完成；`pnpm audit`、Playwright 浏览器截图与真机实测属于本轮 **待验证** 项。

### 2.2 首屏与轻量入口加载基线（[`check-initial-load.mjs`](../../frontend/scripts/check-initial-load.mjs) 实测）

| 入口 | 静态 Chunk 数 | 原始字节 | Gzip 字节 | 约束状态 |
| --- | ---: | ---: | ---: | --- |
| `index.html` | 3 | 340,370 B | 122,092 B | AuthModal 保持动态加载 |
| `src/pages/Discover.vue` | 11 | 475,531 B | 180,199 B | 未静态引入 `math` / `highlight` |
| `src/pages/SectionsList.vue` | 8 | 459,810 B | 175,064 B | 未静态引入 `math` / `highlight` |
| `src/pages/UserProfile.vue` | 6 | 362,111 B | 130,165 B | 未静态引入 `math` / `highlight` |

---

## 3. 全量路由与页面清单

依据 [`router/index.ts`](../../frontend/src/router/index.ts) 与 [`App.vue`](../../frontend/src/App.vue) 的 `layout` 映射，全站 **30 条路由** 对应 **28 个独立页面**（另有 `/` 与 `/settings/account` 两条重定向）：

| 产品域 | 路由路径 | 页面组件 | 布局容器 | 鉴权 | 行数 | 样式债务摘要（TW旧色/hex/svg） |
| --- | --- | --- | --- | --- | ---: | --- |
| 内容发现 | `/discover` | `pages/Discover.vue` | `standard` | 公开 | 415 | `0 / 0 / 0`（已高度 `--ui-*` 化） |
| 内容发现 | `/sections` | `pages/SectionsList.vue` | `standard` | 公开 | 293 | `0 / 0 / 0` |
| 内容发现 | `/ranking` | `pages/Ranking.vue` | `standard` | 公开 | 452 | **73 TW 色（含 12 legacyBrand）**；引用未定义 `--ui-danger` |
| 内容发现 | `/feed` | `pages/FollowingFeed.vue` | `standard` | 登录 | 668 | `0 / 0 / 0` |
| 帖子阅读 | `/threads/:id` | `pages/ThreadDetail.vue` | `wide` | 公开 | 207 | `0 / 1 hex / 0`（含 4 个子组件） |
| 帖子创作 | `/threads/new` | `pages/ThreadCreate.vue` | `writing` | 登录 | 759 | `0 / 2 hex / 0` |
| 帖子创作 | `/threads/:id/edit` | `pages/ThreadEdit.vue` | `writing` | 登录 | 683 | `0 / 2 hex / 0` |
| 即时通信 | `/messages` | `pages/Messages.vue` | `wide` | 登录 | 1012 | `0 / 0 / 0`（单文件体积大，含 `ChatFriendPicker.vue`） |
| 社交与用户 | `/users` | `pages/UsersSearch.vue` | `standard` | 公开 | 409 | `0 / 0 / 1 svg` |
| 社交与用户 | `/users/:id` | `pages/UserProfile.vue` | `standard` | 公开 | 706 | `0 / 0 / 2 svg`（含 `UserProfileBio.vue`） |
| 社交与用户 | `/users/:id/following`, `/followers` | `pages/UserRelations.vue` | `standard` | 公开 | 329 | 引用未定义 `--ui-danger` |
| 个人中心 | `/me` | `pages/MobileMe.vue` | `standard` | 公开 | 411 | `0 / 4 hex / 11 svg` |
| 个人中心 | `/history` | `pages/RecentHistory.vue` | `standard` | 公开 | 394 | `10 TW 色 / 0 / 1 svg` |
| 个人中心 | `/my/threads` | `pages/MyThreads.vue` | `standard` | 登录 | 218 | `6 TW 色 / 0 / 0` |
| 个人中心 | `/my/posts` | `pages/MyPosts.vue` | `standard` | 登录 | 226 | `6 TW 色 / 0 / 0` |
| 个人中心 | `/my/bookmarks` | `pages/MyBookmarks.vue` | `standard` | 登录 | 412 | `0 / 0 / 0` |
| 个人中心 | `/my/reports` | `pages/MyReports.vue` | `standard` | 登录 | 221 | `0 / 0 / 0` |
| 设置与安全 | `/settings` | `pages/Settings.vue` | `wide` | 登录 | 278 | `0 / 14 hex / 0`（含 4 个子标签页组件） |
| 设置与安全 | `/settings/security` | `pages/SettingsSecurity.vue` | `standard` | 登录 | 637 | `16 TW 色 / 8 hex / 0` |
| 设置与安全 | `/settings/data` | `pages/SettingsAccountData.vue` | `standard` | 登录 | 548 | `6 TW 色 / 6 hex / 0` |
| 设置与安全 | `/settings/recovery-email` | `pages/SettingsRecoveryEmail.vue` | `standard` | 登录 | 293 | `6 TW 色 / 6 hex / 0` |
| 设置与安全 | `/settings/account` (直达组件) | `pages/SettingsAccount.vue` | — | 登录 | 706 | `16 TW 色 / 6 hex / 0`（当前路由已重定向至 `/settings?tab=account`） |
| 认证独立页 | `/auth/oauth/callback` | `pages/AuthOAuthCallback.vue` | `focused` | 公开 | 343 | `0 / 10 hex / 1 svg` |
| 认证独立页 | `/auth/qr/confirm` | `pages/AuthQrConfirm.vue` | `focused` | 公开 | 395 | `26 TW 色 / 12 hex / 0` |
| 认证独立页 | `/auth/password-reset` | `pages/AuthPasswordReset.vue` | `focused` | 公开 | 387 | `12 TW 色 / 6 hex / 0` |
| 认证独立页 | `/account-closed` | `pages/AccountClosed.vue` | `focused` | 公开 | 42 | `0 / 4 hex / 1 svg` |
| 治理管理 | `/admin/reports` | `pages/AdminReports.vue` | `wide` | 登录 | 497 | `16 TW 色 / 6 hex / 0` |
| 治理管理 | `/admin/community` | `pages/AdminCommunity.vue` | `wide` | 登录 | 493 | `12 TW 色 / 6 hex / 0` |

> **页面子组件（11 个）**：`pages/messages/ChatFriendPicker.vue`、`pages/settings/{ConnectedAccountUnlinkForm,SettingsAccountClosure,SettingsConnectedTab,SettingsNotificationsTab,SettingsProfileTab}.vue`、`pages/thread-detail/{ThreadDetailActions,ThreadDetailContent,ThreadDetailHeader,ThreadDetailSummary}.vue`、`pages/user-profile/UserProfileBio.vue`。其中 `SettingsAccountClosure.vue` 含 17 处硬编码 hex 与 9 处 TW 红色类。

---

## 4. 共享与业务组件清单（38 个组件）

| 分类 | 组件清单 | 复用与健康度评价 |
| --- | --- | --- |
| **全局外壳与导航** | `AppHeader.vue`、`header/BrandBar.vue`、`header/SearchBox.vue`、`header/NotificationsMenu.vue`、`header/AuthEntry.vue`、`header/UserMenu.vue`、`SidebarLeft.vue`、`MobileNavigation.vue` | **高债务区**：`SearchBox`、`NotificationsMenu`、`SidebarLeft`、`UserMenu` 混用大量 `gray-*` 与 `brandDay`/`brandNight`/`accentCyan`，`SidebarLeft` 有 12 处旧内联 SVG |
| **设计基础设施与品牌** | `UiIcon.vue`、`icons/IconSite.vue`、`BrandIllustration.vue`、`CommunityArtwork.vue` | `UiIcon` 已覆盖 41 个线性图标；`IconSite` 硬编码 `#495f85` 等 4 个色值 |
| **反馈与浮层** | `ConfirmDialog.vue`、`ReportDialog.vue`、`MediaProcessingStatus.vue`、`Pagination.vue`、`AiChat.vue` | `ConfirmDialog`、`ReportDialog` 仍使用 `brandDay-600`/`brandNight-600`；`AiChat` 已完全切为 `--ui-*` 与「同频助手」 |
| **认证组件** | `auth/AuthModal.vue`、`DeferredAuthModal.vue`、`AuthLoginForm.vue`、`AuthLoginIdentityField.vue`、`AuthRegisterForm.vue`、`AuthQrLogin.vue`、`AuthQrCode.vue`、`AuthThirdPartyLogin.vue`、`AuthVerifyBlock.vue` | **高债务区**：`AuthVerifyBlock`（37 TW 色 + 4 legacyBrand）、`AuthQrLogin`（28 TW 色）、`AuthQrCode`（26 TW 色）几乎未接入 `--ui-*` |
| **内容与讨论组件** | `DiscoverContext.vue`、`MarkdownTextareaEditor.vue`、`LiveMarkdownSurface.vue`、`ThreadTagField.vue`、`Comments.vue`、`comments/CommentsList.vue`、`comments/CommentsComposer.vue`、`comments/CommentBody.vue`、`FriendRequestActions.vue` | `CommentsList` 仍残留 8 处 `brandDay`/`brandNight` 与 16 处 TW 色 |
| **侧栏信息面板** | `sidebar/FollowingFeedPanel.vue`、`sidebar/PopularTagsPanel.vue`、`sidebar/RecentVisitsPanel.vue` | **高债务区**：`FollowingFeedPanel` 与 `RecentVisitsPanel` 残留 `brandDay`/`brandNight`，且 `FollowingFeedPanel` 使用了未定义的 `--ui-danger` |

---

## 5. 主题系统、静态资源与配色对比度分析

### 5.1 主题切换与动态背景
- **主题机制**：[`utils/theme.ts`](../../frontend/src/utils/theme.ts) 通过 `localStorage('theme')` + `prefers-color-scheme: dark` 切换 `document.documentElement.classList.toggle('dark')`，逻辑清晰。
- **UI Store 与可选动效**：[`stores/ui.ts`](../../frontend/src/stores/ui.ts) 管理 `dynamicBackgroundEnabled`（默认关闭）与 `communityIllustrationsEnabled`（默认开启）。
- **动态背景债务**：[`App.vue`](../../frontend/src/App.vue) 内嵌雪花 Canvas（硬编码 `#FFFFFF`）与星光 Canvas（硬编码 `#FFC247`）。虽然已尊重 `prefers-reduced-motion: reduce`，但色彩未接入语义变量，且默认与「纸质感/雾蓝」季节主题脱节（建议在阶段 10 随季节装饰一并规划）。

### 5.2 静态资源现状盘点

| 资产文件 | 大小 | 当前引用方 | 审计结论 |
| --- | ---: | --- | --- |
| `src/assets/brand/window-paper-plane.webp` | 54,424 B | `CommunityArtwork.vue` | Codex 新增，与小音/小响手绘纸感风格一致，宽屏左侧边缘展示 |
| `src/assets/brand/reading-light.webp` / `dark.webp` | 11,598 / 11,356 B | `BrandIllustration.vue` | 仅用于 `DiscoverContext` 文学阅读入口卡片 |
| `src/assets/brand/conversation-light.webp` / `dark.webp` | 4,980 / 4,948 B | `BrandIllustration.vue` | 仅用于 `Messages.vue` 空状态 |
| `src/assets/brand/shore-left-*.webp`、`shore-right-*.webp` | 8,304～13,504 B × 4 | **无引用** | **冗余死资产**（`062d83d` 引入后已被工作区替换） |
| `src/assets/logo.svg` | 276 B | **无引用** | **冗余死资产** |
| `public/favicon.svg` / `public/favicon.ico` | 649 B / 15,086 B | `index.html` | 已同步更新为 `#495f85` 雾蓝版本 |
| 小音/小响设定图与场景插画（7 张基准与场景图） | — | **未入库** | 需在阶段 09/11 切分与 WebP 优化后归档 |

### 5.3 配色与 WCAG AA 对比度计算（已实测）

| 对比组合 | 对比度 | WCAG AA 正文 (≥ 4.5:1) | WCAG AA 大字/图标 (≥ 3.0:1) | 结论与建议 |
| --- | ---: | :---: | :---: | --- |
| **当前本地** 浅色正文 `#192535` on `#F5F6F8` | **14.31:1** | 通过 | 通过 | — |
| **当前本地** 浅色次要 `#4E6075` on `#FFFFFF` | **6.45:1** | 通过 | 通过 | — |
| **当前本地** 深色正文 `#E7EDF9` on `#1C2533` | **13.13:1** | 通过 | 通过 | — |
| **V2.0 候选** 浅色正文 `#30343C` on `#F8F5EE` | **11.47:1** | 通过 | 通过 | 暖纸白底可读性充足 |
| **V2.0 候选** 浅色正文 `#30343C` on `#FFFEFB` | **12.38:1** | 通过 | 通过 | 卡片表面可读性充足 |
| **V2.0 候选** 浅色次要 `#6E7078` on `#F8F5EE` | **4.54:1** | 临界通过 | 通过 | 仅刚过 4.5:1 门槛 |
| **V2.0 候选** 浅色次要 `#6E7078` on `#FFFEFB` | **4.90:1** | 通过 | 通过 | — |
| **V2.0 候选** 浅色次要 `#6E7078` on `#F0ECE4` (`--ui-subtle`) | **4.19:1** | **不通过** | 通过 | **阶段 03 必须调整**：`.ui-tag`、次级标签或灰色徽章若把 `#6E7078` 放在 `#F0ECE4` 上会低于 4.5:1，建议将 `--ui-muted` 微调加深至 `#5E616B`（在 `#F0ECE4` 上可达 ≥ 5.2:1） |
| **V2.0 候选** 品牌雾蓝 `#7887A5` on `#FFFEFB` | **3.59:1** | **不通过** | 通过 | 不可直接作正文/小号链接色，仅作插画与大色块品牌主色；交互色 `--ui-accent` 须用 `#536788`（**5.68:1**，在 `#E8EDF4` 上为 **4.87:1**） |
| **V2.0 候选** 白字 `#FFFFFF` on 主按钮 `#536788` | **5.73:1** | 通过 | 通过 | — |
| **V2.0 候选** 语义色 `#3F765E` / `#916015` / `#AD4750` on `#FFFEFB` | **5.25 / 5.36 / 5.49:1** | 通过 | 通过 | 成功/警告/错误均达 AA 正文标准 |
| **V2.0 候选** 深色正文 `#EAE7E0` on `#202329` / `#292D35` | **12.75 / 11.18:1** | 通过 | 通过 | — |
| **V2.0 候选** 深色交互 `#A2B2D0` on `#292D35` / `#353D4B` | **6.45 / 5.11:1** | 通过 | 通过 | — |

---

## 6. 视觉技术债务清单（按优先级分级）

### P0 · 阻断性语义与工程一致性债务
1. **未定义的 CSS 变量 `--ui-danger`**：`FollowingFeedPanel.vue`、`Ranking.vue` 与 `UserRelations.vue` 引用了 `var(--ui-danger)`，但 [`main.css`](../../frontend/src/assets/main.css) 从未定义该变量，导致错误文案失去危险态颜色。
2. **旧 Tailwind 品牌色域尚未退役**：[`tailwind.config.cjs`](../../frontend/tailwind.config.cjs) 仍保留 `brand`、`brandDay`、`brandNight`、`accentCyan`；且有 **9 个核心文件** 仍在直接消费（`Ranking.vue` 12 处、`CommentsList.vue` 8 处、`FollowingFeedPanel.vue` 8 处、`RecentVisitsPanel.vue` 6 处、`AuthVerifyBlock.vue` 4 处、`ConfirmDialog.vue` 4 处、`NotificationsMenu.vue` 4 处、`SearchBox.vue` 4 处、`ReportDialog.vue` 1 处）。
3. **V2.0 次要文字对比度边界**：V2.0 草案中的 `--ui-muted: #6E7078` 在 `--ui-subtle: #F0ECE4` 上对比度为 **4.19:1**，低于 AA 4.5:1。

### P1 · 组件与页面系统化债务
4. **认证弹窗与全屏状态页面大量硬编码 Tailwind 色与 Hex**：`AuthVerifyBlock`（37 TW 色）、`AuthQrLogin`（28 TW 色）、`AuthQrCode`（26 TW 色）、`AuthQrConfirm`（26 TW 色 + 12 hex）、`SettingsAccountClosure`（17 hex）、`Settings`（14 hex）、`AuthOAuthCallback`（10 hex）未统一到语义色。
5. **内联 SVG 尚未完全收敛到 `UiIcon.vue`**：仍有 **13 个文件** 包含手写 `<svg>`（排除 `UiIcon.vue` 与 `IconSite.vue` 后仍有 11 个业务/布局组件，其中 `SidebarLeft.vue` 12 处、`MobileMe.vue` 11 处、`AuthThirdPartyLogin.vue` 4 处）。
6. **全局结构组件灰色色阶偏冷**：`SidebarLeft.vue`（61 处 `gray-*`）、`SearchBox.vue`（37 处 `gray-*`）、`NotificationsMenu.vue`（25 处 `gray-*`）在切向暖纸白体系时会显得发灰发冷，需迁至 `--ui-surface` / `--ui-subtle` / `--ui-border` / `--ui-ink` / `--ui-muted`。

### P2 · 资产清理与性能治理
7. **冗余静态资产**：`shore-left-*.webp`、`shore-right-*.webp` 与 `src/assets/logo.svg` 当前无引用，需确认废弃后移除。
8. **待建立截图回归基线**：仓库已有 [`test_layout_fixtures.py`](../../tests/e2e/playwright/test_layout_fixtures.py) 与 [`test_mobile_tasks.py`](../../tests/e2e/playwright/test_mobile_tasks.py)（文档记录 44 + 21 = 65 项前端夹具检查），但尚未针对本轮工作区实跑并保存阶段 00 全页面日/夜/移动端视觉对照截图基线。

---

## 7. 阶段 00 结论与下一步交接建议

1. **阶段 00 源码与基线检查结论**：现有 `--ui-*` 体系与自动化护栏（ESLint 零警告、1626 条单测、`check-initial-load.mjs` 首屏依赖检查）扎实，具备**增量兼容升级到 Design System 2.0**的条件，无需推倒重写。
2. **协同推进要点**：后续所有设计与工程实施以本文（D01）校准后的本地基线为准；待进入 M5 工程实施前再配合功能分支 `feat/design-system-v2` 推进。
