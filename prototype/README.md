# DSH 原型 · DSH Go 形态 + 三套皮肤（v0.1.1-ui-beta 设计确认稿）

> 原型只是设计确认稿：不打包进最终 App，不冒充功能页面。核心 UI 由 Compose 原生实现；网页版为**宿主自写前端**，经 AIDL 调用沙盒内的 DSH Linux 版 Android 移植版；应用内 **Linux 沙盒（DSH 可调用）** 对齐 DSH Go 本机运行环境。

## 1. 打开方式

- **单文件版**：`prototype/index.html` 已内联全部 CSS 与 JS（约 190 KB，零外部依赖），双击或直接预览即可使用，不需要同目录的其他文件。
- 修改源文件（`core.js`、`pages-*.js`、`styles.css`）后，运行 `python3 build_single.py` 重新生成单文件。
- `prototype/dsh-prototype.single.html` 是同内容的另一份拷贝，便于单独发送。
- 也可在 `prototype/` 下运行 `python3 -m http.server 8080`，访问 `http://localhost:8080/`。
- 截图模式：地址后加 `capture=1`，例如 `index.html?page=chat&skin=m3&theme=dark&capture=1`。
- 重新生成截图：`sh capture_screenshots.sh screenshots`（需要本机 Chromium/Chrome）。

## 2. 左侧控制台

| 控件 | 作用 |
|---|---|
| 皮肤 | **DSH Go**（默认，DSH Go 形态与页面）、**Material 3**、**Liquid Glass**（M3 / Glass 用原文档 08 的旧版结构与页面） |
| 明暗 | 浅色 / 深色 / 跟随系统 |
| 配色 | 雾蓝、黛青、暮紫、松石、琥珀、石墨（DSH Go 皮肤）；M3 / Glass 使用各自配色 |
| 视口 | 360×800 手机、1040×820 平板（侧栏常驻 + 聊天）、800×360 横屏 |
| 聊天阶段 | 已完成、生成中、插话/排队、授权卡、提问卡、时间线 |
| 状态 | 默认态 + 11 类状态 |
| 页面 | 32 个页面，按流程 / 核心 / 能力 / 社区 / 系统分组 |

## 3. 页面清单（32）

| 组 | 页面 | 说明 |
|---|---|---|
| 流程 | 启动页、首启选择 | 首启三选一：这台手机 / 远程主机 / 只开酒馆；精简模式询问 |
| 核心 | 对话列表、聊天、右侧面板、切换主机、模型与渠道、Agent 列表、网页版、全部功能 | 与 DSH Go 同构：标题胶囊、模型胶囊、过程折叠、交付/改动文件卡、排队条、授权卡、提问卡、时间线 |
| 能力 | 终端、工作区、插件市场、连接器与 MCP、手机操控、自动化任务、DS Bot、分享与回放 | 终端与工作区运行在 Linux 沙盒内 |
| 社区 | 蜂巢、酒馆、宠物与创意工坊、伙伴小屋 / 门廊 / 鲸屿 | 宠物与伙伴形象使用自有占位素材 |
| 系统 | 设置、界面、主题、本机引擎、**Linux 沙盒（DSH 可调用）**、沙盒与移植版、远程主机、诊断、关于、全局状态样例、设计系统 | 见下节 |

### Linux 沙盒（DSH 可调用）

对齐 DSH Go 本机运行环境，基础系统改为 **Alpine Linux 3.21**（精简、低耗电，安装约 220 MB），页面含：

- 状态卡：运行中 / 版本 / 监听 127.0.0.1:3080 / 工作区 `/root/workspace` / DSH 调用已授权能力（Alpine 3.21 · aarch64）
- 启动、停止、重启；启动方式（直接 / 兼容）与失败回退提示
- 安装运行环境：分步进度（校验 → 解压 Alpine → 安装 Node 22 → 写入 DSH 运行时 → 健康检查），约 220 MB，可取消
- 运行环境：DSH、Node.js、Alpine 3.21、Python 的版本与状态、检查更新
- 启动与后台：打开 App 时自动启动、划掉任务时停止、自动进入安全模式、以安全模式启动
- 日志、网络代理、堆上限、DNS、启动超时、工作区索引救援 / 恢复原索引
- Alpine 目录共享（SAF）：开放工作区共享、根目录维护模式、在文件管理器中查看、备份家目录
- DSH 调用沙盒：授权策略、拒绝计数、审计导出
- 重置运行环境 / 卸载运行环境（危险确认）

## 4. 状态清单

默认态 + 11 类：空、加载、错误、离线、未配置、权限拒绝、连接中、实验功能、危险操作确认、权限说明、日志导出预览。

## 5. 截图

`screenshots/` 共 86 张：

- `P_<页面>_light_dshgo.png`（32 张）/ `P_<页面>_dark_dshgo.png`（10 张）
- `SKIN_m3_*` 与 `SKIN_glass_*`（各 9 张：7 页浅色 + 2 页深色，共 18 张）
- `CHAT_<阶段>_light_dshgo.png`（5 张）
- `STATE_<状态>_light_dshgo.png`（11 张）
- `ACCENT_<配色>_light.png`（6 张）
- `VIEW_tablet_*`、`VIEW_landscape_*`、`VIEW_design_system.png`

## 6. 设计数据源

- 单一数据源：`design/tokens.json`（schema 2.0，`skins` 含 `dshgo` / `m3` / `glass` 三套，浅色与深色各一套颜色与状态色；`dshgo` 另含六套配色）。
- 生成物：`prototype/tokens.css`、`prototype/tokens-data.js`（由 `prototype/gen_tokens_css.py` 生成，不手抄）。
- 原型与原生共用同一份 token，Compose 侧由 `genTokens` 生成 `DshTokens`。

## 7. 皮肤与结构对照

| 皮肤 | 信息架构 | 页面 | 说明 |
|---|---|---|---|
| DSH Go（默认） | DSH Go 形态 | 32 页（含 Linux 沙盒、蜂巢、酒馆、宠物、伙伴小屋等） | 顶栏胶囊、右侧面板、底部输入条、网页版切换 |
| Material 3 | 原文档 08 | 底部导航 会话 / 插件 / 分享 / 设置，旧版设置与外观页（界面风格页含三皮肤） | 圆角 12、扁平色板、底部导航 64 |
| Liquid Glass | 原文档 08 | 同上 | 玻璃材质（模糊 20dp）、圆角 20 |

## 8. 原型 → 原生映射

| 原型元素 | 原生实现 |
|---|---|
| 皮肤 | `Skin { DSHGO, MATERIAL3, GLASS }` + `DshTokens` 三套实现；切换走 `ThemeRepository.setSkin`（DataStore `ui.skin`），不重建 Activity、不重启服务、不中断流 |
| 页面 | Navigation Compose 类型安全路由；平板自建双栏（侧栏 320 + 内容 + 右侧面板 360） |
| 顶栏胶囊 / 圆形按钮 | `DshTopBar`、`TitleCapsule`、`ModelCapsule`、`DshIconButton` |
| 消息流 | `MessageList`、`MessageBubble`、`ProcessRow`、`TurnSummaryRow`、`MessageActionRow` |
| 文件卡 | `DeliverableCard`、`DiffCard` |
| 排队 / 生成 | `QueueBar`、`RunningBar`、`TimelineBar` |
| 授权 / 提问 | `ApprovalCard`、`QuestionCard`（默认焦点取消，危险操作为二次确认） |
| 输入条 | `ChatInputBar`（＋、草稿、麦克风、发送 / 停止） |
| 右侧面板 | `InfoPanel` / `PluginPanel` / `TerminalPanel` |
| Linux 沙盒 | `SandboxRuntimeManager`（安装分步、启动/停止/重启、SAF 共享、重置/卸载）+ `SandboxClient`（AIDL 能力授权与审计） |
| 网页版 | 宿主自写前端（本地回环 HTTP），经 AIDL 调用沙盒内移植版；与原生共用同一会话 |

## 9. 与最终实现的差异（近似项）

- 原型用 CSS `backdrop-filter` 近似玻璃；原生用 RenderEffect / 背景捕获层，API<31 降级为静态玻璃。
- 原型为静态示例数据；原生接 AgentLoop、Room、SandboxClient、RemoteSshExecutor 等真实数据源。
- 原型中的宠物、伙伴、图标均为占位；不使用 DSH Go 的名称、Logo 与吉祥物素材。

## 10. 声明

- 原型不打包进最终 App，不作为功能页面。
- 核心 UI 必须 Compose 原生实现；网页版是宿主自写的并行界面，不替代原生核心 UI。
- 移植对象是 DSH Linux 版；移植版对外标注「兼容实现（非官方移植）」。
