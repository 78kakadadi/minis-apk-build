# 11 · DSH Linux 版 Android 移植版方案

| 项 | 值 |
|---|---|
| 文档版本 | v0.1-beta |
| 对应 App 版本 | v0.1-beta（第一版 · 规格冻结版） |
| 生成日期 | 2026-12-31 |
| 状态 | 方案已冻结（路径 A 预选）；许可证与协议事实待用户确认（`TBD-011`、`TBD-010`） |

---

## 1. 移植对象与不可逾越的边界

| 项 | 结论 |
|---|---|
| 移植对象 | **DSH Linux 版**（桌面/服务器端那套 Linux 版 DSH）的 Android 移植版 |
| 非移植对象 | DSH Go 引擎；DSH Go 仅作 Android 原生壳的产品形态参照，不要求兼容其引擎内部实现 |
| 运行位置 | 应用内 `:sandbox` 独立进程；宿主（Compose UI 与 Kotlin DSH Core）**只能**经 `ISandboxService` 受控接口调用 |
| 与宿主核心关系 | 协议一致、实现独立；诊断页分别显示“Kotlin DSH Core”和“DSH Linux 版 Android 移植版”的名称、版本、协议版本、状态 |
| 交付节点 | 移植版与沙盒最小闭环必须在**首个编码版 v0.1.1-beta**（用户指定）交付，不得后移；方案在本版本冻结 |
| 禁止事项 | 不内置、不携带、不下载、不执行任何未移植的 Linux 版 DSH 二进制（`dsh`、`dsh-go` 等任何架构 ELF）；不通过 proot/chroot/qemu/Termux 运行 DSH Linux 版本体；不把“能在 proot 里跑 Linux 版 DSH”当作移植版交付；宿主不得绕过沙盒直接加载、链接、启动移植版 |
| 沙盒开关 | 默认随应用启用；用户可在沙盒管理页关闭；关闭后所有沙盒能力不可用并返回 `E_SANDBOX_DISABLED`，**不得降级回任何 Linux 执行路径** |
| 对外标注 | 未取得源码或授权前，UI 与文档只允许标注“**兼容实现（非官方移植）**”，不得冒称官方移植 |

---

## 2. 路径对比与选定

| 维度 | 路径 A（Kotlin 重写） | 路径 B（源码交叉编译） |
|---|---|---|
| 前置条件 | 只需公开可依循的协议/行为规范；无需源码 | 必须提供 DSH Linux 版源码且许可证允许 |
| 工具链 | 与工程一致：Kotlin + Gradle，直接编入 `sandbox` 模块 | Go → gomobile AAR；Rust → cargo-ndk；C/C++ → NDK |
| 运行依赖 | 无 Linux 用户态依赖 | 不得引入 glibc、动态链接器、`/proc` 假设；需处理 Android Bionic 差异 |
| 安全风险 | 无 ELF、无动态装载，静态可控，便于审计与反绕过 | 原生库需 ABI/16KB 页对齐；需额外二进制扫描与符号审计 |
| 许可证风险 | 需用户确认可依公开协议重写；未授权时标注“兼容实现（非官方移植）” | 完全取决于源码许可证 |
| 工程量 | 需按 CLI/配置/协议语义重写；可复用 `protocol` 编解码与 `sandbox` 基础设施 | 若源码可编译则核心逻辑复用度高，但工具链与适配风险集中 |
| 适合场景 | 当前无源码/无许可证资料的现实条件 | 后续提供源码且许可证明确允许 |

**选定**：路径 A（Kotlin 重写）为 v0.1-beta 冻结方案。路径 B 作为备选记录保留，仅在用户提供源码与许可证且经开工申请重新评估、用户明确同意后才可切换。

**路径 A 实现原则**：

1. 运行在 `:sandbox` 进程内，独立入口 `LinuxCompatEngine`，与宿主 `AgentLoop` 通过 AIDL 解耦；不直接引用宿主的 `AgentLoop` 或 UI 实现。
2. 复用 `protocol` 模块的编解码（`StreamParser`、`DshMapper` 类型定义、JSON 序列化），但不复用宿主 `core` 中带状态的对象。
3. 仅白名单入口方法；无 shell、无 `Runtime.exec`、无 `ProcessBuilder`、无 `System.load` 任意路径、无 `DexClassLoader`。
4. 能力默认全关；所有模型/工具/通知反向调用经宿主代理。
5. 所有对外行为与 DSH Linux 版 CLI/配置语义的差异必须列入第 14 节“差异清单”，未取得 `TBD-010` 前不声称 CLI 完全对齐。

---

## 3. 许可证结论

| 项 | 结论 |
|---|---|
| 现有资料 | 未收到 DSH Linux 版源码、许可证文件或授权说明（`TBD-011` 开放） |
| 当前结论 | 按“未获授权”处理：路径 A 以公开协议/行为独立重写；对外与文档一律标注“兼容实现（非官方移植）”；不使用任何暗示官方身份的标识、名称组合或图标；不复制 DSH 源码或受版权保护的文档内容 |
| 若用户提供许可证 | 立即复核：若许可证允许重写与分发，维持路径 A 并按要求保留声明（许可证头若必须保留，先说明并等确认后作为无注释扫描唯一例外）；若许可证明确许可且提供源码，可在路径 A/B 间重新评估并报批 |
| 若许可证禁止 | 暂停对应交付并上报用户，不擅自分发、不擅自删除已交付文档 |
| 第三方依赖 | 应用自身与路径 A 实现的第三方依赖许可证由工程统一登记（P3-03），不引入 GPL/AGPL 等与分发方式冲突的组件（如确需，先报批） |

---

## 4. 移植范围

### 4.1 范围内（路径 A 目标能力）

| 能力域 | 内容 | 说明 |
|---|---|---|
| 沙盒协议面 | `handshake`、`invoke`、`stream`、`cancel`、`capabilities`、`grant`、`revoke`、`stats`、`shutdown` | 宿主只通过这些方法调用移植版 |
| 引擎信息 | 移植版名称、`portVersion`、`protocolVersion`、能力清单、资源用量 | `handshake()` 与 `stats()` 返回 |
| CLI 行为语义 | 命令语义、参数语义、退出码语义（以沙盒 `invoke` 方法映射） | 具体命令与差异待 `TBD-010` |
| 会话与配置语义 | 会话创建/加载/保存/删除语义、配置读取与默认值语义 | 与宿主数据隔离，存于沙盒目录 |
| 协议编解码 | 按 DSH 协议规范编解码会话/消息/事件（`DshMapper` 对应实现） | 规范待 `TBD-001`–`TBD-009` |
| 工具与插件宿主职责 | 在沙盒内组织工具调用请求，经宿主 `ToolRegistry` 白名单代理执行 | 沙盒不直接执行未被宿主允许的工具 |
| 模型调用编排 | 组织模型请求，经宿主 `SandboxNetworkProxy`/模型代理发起 | 沙盒无网络直连、无明文凭据 |
| 反向调用 | 模型调用、工具调用、通知三类，均需已授权能力 | 其他反向调用一律拒绝 |

### 4.2 范围外（明确不做）

- UI、Compose 页面、导航、皮肤；由宿主 UI 负责。
- 宿主数据库与文件目录访问；沙盒仅能访问 `sandbox/files/`。
- Android Keystore 访问；沙盒只接收短期 `SandboxToken`（5 分钟有效、限定能力）。
- 任意 shell、任意 `Runtime.exec`、动态代码加载、任意原生库加载。
- 直接网络访问；所有出站经宿主代理或按 `net.host:<host>` 授权（由宿主决策与代发）。
- 未移植的 Linux 二进制执行与 proot/chroot/qemu/Termux 路径。

---

## 5. 沙盒架构

| 层 | 手段 | 边界说明 |
|---|---|---|
| 进程隔离 | 独立进程 Service `SandboxService`：`android:process=":sandbox"`、`exported=false`，`bindService(BIND_AUTO_CREATE | BIND_IMPORTANT)` 拉起，解绑即销毁（首次装载校验与预热由宿主前台服务保活） | 沙盒崩溃、OOM、死循环不拖垮宿主；无法访问宿主静态状态与 ViewModel |
| 文件隔离 | 沙盒根目录 `sandbox/files/`；`SandboxFs` 对路径做规范化（`canonicalPath` 前缀校验）与越界拒绝；写入前校验配额 | 不得读写宿主 `filesDir`、`databases`、`SharedPreferences`；不导出 `ContentProvider` |
| 网络隔离 | 沙盒默认无网络；需要时经宿主 `SandboxNetworkProxy` 代发，或按 `net.host:<host>` 逐域名授权；所有出站记审计 | 沙盒内不得直连外网 |
| 能力隔离 | 10 项能力清单 + 逐项授权 + 运行期 `CapabilityGuard` 强制校验 | 未授权调用抛 `E_SANDBOX_CAP_DENIED`（`DSH-E-4001`） |
| 执行隔离 | 仅白名单入口方法；无 eval、无动态代码加载、无 shell；拒绝一切“执行命令”类调用 | — |
| 凭据隔离 | 沙盒不持有 API Key 明文与 Keystore 句柄；需要时由宿主 `SandboxTokenIssuer` 按次下发 5 分钟短期令牌（仅限声明能力） | 沙盒不接触 Keystore |
| 绑定安全 | Binder 入口由 signature 级权限保护；非本应用签名调用直接拒绝；不接受外部 Intent 指令 | 防止第三方应用绑定 |

架构组件（`sandbox` 模块）：

| 类型 | 职责 |
|---|---|
| `SandboxService` | 独立进程 Service；托管 `LinuxCompatEngine` 与 `SandboxQuota`、`CapabilityGuard`、`SandboxAuditLog` |
| `ISandboxService` / `ISandboxStreamCallback` | AIDL 接口（第 6 节） |
| `SandboxPackageLoader` | 装载前校验 `portVersion`、`protocolVersion`、签名与哈希；不匹配拒绝装载 |
| `CapabilityGuard` | 每个 AIDL 方法入口校验所需能力；读取宿主授权状态缓存（经安全通道同步） |
| `SandboxFs` | 文件隔离与配额检查 |
| `SandboxQuota` | 内存自报、CPU 超时、文件配额、并发计数、令牌桶限流、日志环形 |
| `SandboxNetworkProxy` | 宿主侧代发网络请求；按 `net.host:<host>` 授权放行并审计 |
| `SandboxTokenIssuer`（security） | 签发短期 `SandboxToken`（5 分钟、仅限声明能力） |
| `BinaryGuard` | 装载前扫描 ELF 与非白名单 so；运行期拦截危险调用 |
| `SandboxAuditLog` | 环形 JSONL（2MB），记录调用方、时间、能力、目标、结果码；可导出（默认脱敏） |
| `SandboxClient`（宿主侧） | 绑定、重绑、调用、流式回调、状态机、取消 |
| `LinuxCompatEngine` | 路径 A 移植版核心：CLI/配置/协议/工具宿主语义的 Kotlin 实现 |
| `SandboxScreen`（ui） | 第 17 页沙盒管理页 |

---

## 6. 沙盒接口清单（AIDL）

### 6.1 `ISandboxService`（最小面 9 个方法）

| 方法 | 签名（规格） | 说明 |
|---|---|---|
| `handshake` | `SandboxInfo handshake(String hostProtocolVersion)` | 交换 `portVersion` 与 `protocolVersion`；返回 `SandboxInfo`；主版本不兼容抛 `E_SANDBOX_VERSION` |
| `invoke` | `SandboxResult invoke(in SandboxRequest request)` | 同步调用；请求含 `taskId`、`deadlineMs`、所需能力、方法名、参数 JSON |
| `stream` | `void stream(in SandboxRequest request, ISandboxStreamCallback callback)` | 流式调用；经回调分块返回 |
| `cancel` | `void cancel(String taskId)` | 取消指定任务；幂等 |
| `capabilities` | `List<CapabilityStatus> capabilities()` | 返回能力清单、授权状态、最近使用时间 |
| `grant` | `void grant(String capability)` | 由宿主授权后同步到沙盒（仅宿主内部调用，需 `sandbox.admin` 签名权限） |
| `revoke` | `void revoke(String capability)` | 撤销能力；运行中相关任务收到取消或后续调用拒绝 |
| `stats` | `SandboxStats stats()` | 返回版本、协议版本、内存/文件/出站用量、并发数、状态 |
| `shutdown` | `void shutdown()` | 主动停止沙盒引擎并释放资源；宿主解绑后进程销毁 |

### 6.2 `ISandboxStreamCallback`

| 方法 | 签名（规格） | 说明 |
|---|---|---|
| `onChunk` | `void onChunk(in SandboxChunk chunk)` | 流式增量；含 `taskId`、`seq`、`payloadJson`、`isFinal` |
| `onError` | `void onError(in SandboxError error)` | 流式错误终止；含 `taskId` 与错误信息 |

### 6.3 数据结构

**`SandboxRequest`**

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| `taskId` | String | 是 | ULID，≤32 字符 | 任务标识；用于取消与审计 |
| `method` | String | 是 | 白名单方法名；≤64 字符 | 如 `port.selftest`、`port.session.*`、`port.agent.*`（完整方法表随 `TBD-010` 冻结） |
| `paramsJson` | String | 是 | ≤256KB | 纯数据 JSON |
| `requiredCapabilities` | String[] | 是 | 每项必须在能力清单内 | 所需能力声明；沙盒逐项校验 |
| `deadlineMs` | Long | 是 | 1–120 000；默认 30 000 | 单次调用超时；流式为总时长上限（单任务上限 120s） |
| `sessionKey` | String | 否 | ≤64 字符 | 同一会话请求保序 |

**`SandboxResult`**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `taskId` | String | 是 | 对应请求 |
| `ok` | Boolean | 是 | 是否成功 |
| `resultJson` | String | 否 | 成功结果 JSON（≤512KB，超出返回错误） |
| `error` | SandboxError | 否 | 失败信息 |

**`SandboxError`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | String | `DSH-E-4xxx` 之一 |
| `message` | String | 已脱敏的简短说明 |
| `retriable` | Boolean | 是否可重试 |

**`SandboxInfo`**

| 字段 | 类型 | 说明 |
|---|---|---|
| `portName` | String | 固定“DSH Linux 版 Android 移植版（兼容实现（非官方移植））” |
| `portVersion` | String | 语义化版本 |
| `protocolVersion` | String | 语义化版本 |
| `capabilities` | String[] | 能力清单 |
| `maxMemoryMb` | Int | 默认 256 |
| `maxConcurrentTasks` | Int | 默认 4 |

**`SandboxChunk`**：`taskId`、`seq`（从 0 递增）、`payloadJson`（≤64KB）、`isFinal`（Bool）。
**`SandboxStats`**：`state`、`memoryUsedBytes`、`memoryLimitBytes`、`fileUsedBytes`、`fileQuotaBytes`、`outboundLastMinute`、`outboundLimitPerMinute`、`activeTasks`、`maxConcurrentTasks`、`portVersion`、`protocolVersion`、`lastErrorCode`。
**`CapabilityStatus`**：`capability`、`description`、`granted`（Bool）、`lastUsedAt`（Long?）。
**`Capability`** 枚举（字符串值）：`session.read`、`session.write`、`model.invoke`、`tool.invoke`、`mcp.call`、`file.read:scoped`、`file.write:scoped`、`net.host:<host>`、`share.create`、`notify.post`。

**`SandboxState`**：`UNINITIALIZED`、`BINDING`、`READY`、`RUNNING`、`STOPPING`、`STOPPED`、`CRASHED`、`QUOTA_EXCEEDED`、`DEAD`。

### 6.4 请求约束

1. 结果体只允许纯数据（JSON/基础 Parcelable），禁止传 `File`、`Uri`、`Intent`。
2. 串行化：同一 `sessionKey` 请求保序；不同会话并行，上限 4；超出返回 `E_SANDBOX_BUSY`（`DSH-E-4005`，可重试）。
3. 错误统一映射到宿主 `AppError`，沙盒分段 `DSH-E-4xxx`（文档 03 第 4.4 节）。
4. 反向调用仅允许三类：模型调用经宿主代理、工具调用经宿主 `ToolRegistry` 白名单、通知经宿主；均需对应能力已授权。
5. 所有请求必须携带 `requiredCapabilities`，沙盒侧逐项校验后才执行；缺少任一能力返回 `E_SANDBOX_CAP_DENIED` 并记审计。

---

## 7. 能力清单与授权

| 能力 | 说明 | 默认 | 首次授权提示要点 | 运行期校验 | 拒绝错误码 | 审计事件 |
|---|---|---|---|---|---|---|
| `session.read` | 读取沙盒内会话数据 | 关闭 | 说明读取范围仅限沙盒内 | 每个读取方法入口 | `E_SANDBOX_CAP_DENIED` | `cap.denied` / `cap.checked` |
| `session.write` | 写入/修改沙盒内会话数据 | 关闭 | 写入范围与影响 | 同上 | 同上 | 同上 |
| `model.invoke` | 经宿主代理发起模型调用 | 关闭 | 会消耗模型额度，由宿主代发 | 反向调用入口 | 同上 | `model.proxy` |
| `tool.invoke` | 经宿主 `ToolRegistry` 白名单调用工具 | 关闭 | 列出可用工具与风险 | 反向调用入口 | 同上 | `tool.proxy` |
| `mcp.call` | 经宿主代理调用 MCP 工具 | 关闭 | 外部服务器与数据出站说明 | 反向调用入口 | 同上 | `mcp.proxy` |
| `file.read:scoped` | 读取沙盒作用域文件 | 关闭 | 作用域路径说明 | `SandboxFs` | 同上 | `fs.read` |
| `file.write:scoped` | 写入沙盒作用域文件 | 关闭 | 配额说明（512MB/单文件 64MB） | `SandboxFs` + 配额 | 同上 | `fs.write` |
| `net.host:<host>` | 向指定主机发起出站请求（逐主机授权） | 关闭 | 明确目标主机与用途 | `SandboxNetworkProxy` | 同上 / `E_SANDBOX_NETWORK_DENIED` | `net.outbound` |
| `share.create` | 请求宿主生成加密分享 | 关闭 | 会记录审计并可能出站 | 反向调用入口 | `E_SANDBOX_CAP_DENIED` | `share.create` |
| `notify.post` | 请求宿主发送通知 | 关闭 | 通知频控 | 反向调用入口 | 同上 | `notify.post` |

授权规则：

- 默认全部关闭；首次调用触发权限说明并逐项授权；可随时撤销。
- 授权持久化于宿主 DataStore（按能力项，含 `net.host:<host>` 逐主机记录），沙盒通过受控同步读取；撤销即时生效。
- 沙盒管理页能力卡片展示名称、说明、开关、最近使用时间，数据源为 `capabilities()` / `stats()`。

---

## 8. 资源与配额

| 项 | 默认值 | 执行点 | 超限行为 / 错误码 |
|---|---|---|---|
| 内存 | 沙盒进程自报上限 256MB | `SandboxQuota` 周期采样 + 分配前检查 | 终止沙盒任务并返回 `E_SANDBOX_OOM`（`DSH-E-4002`） |
| CPU 时间 | 单任务 120s，单次调用 30s | 协程超时 + 配额计时 | 中断并返回 `E_SANDBOX_TIMEOUT`（`DSH-E-4003`） |
| 文件 | 目录配额 512MB，单文件 64MB | `SandboxFs` 写入前校验 | 超限 `E_SANDBOX_QUOTA`（`DSH-E-4004`） |
| 并发 | 最多 4 个并发任务 | 调度器计数 | 排队或拒绝 `E_SANDBOX_BUSY`（`DSH-E-4005`） |
| 出站请求 | 每分钟 30 次、并发 4 | 令牌桶 + 信号量（宿主代理侧） | 限流 `E_SANDBOX_RATE_LIMIT`（`DSH-E-4006`） |
| 日志 | 环形 2MB（审计 JSONL） | 写入时覆盖旧日志 | — |
| 结果/参数大小 | 参数 ≤256KB；结果 ≤512KB；流式分块 ≤64KB | 入口与出口校验 | 超限 `E_SANDBOX_INVALID_REQUEST`（`DSH-E-4012`） |

配额数值为本规格基线，后续如需调整需在版本开工申请写明并获确认。

---

## 9. 生命周期与状态机

`UNINITIALIZED → BINDING → READY → RUNNING → STOPPING → STOPPED`；异常分支 `CRASHED / QUOTA_EXCEEDED / DEAD`。

| 状态 | 进入条件 | 行为 | 出口 |
|---|---|---|---|
| `UNINITIALIZED` | 应用启动/沙盒从未初始化 | 无进程 | 宿主调用 `bind()` 且沙盒启用 → `BINDING` |
| `BINDING` | `bindService` 发起 | 校验包体（`SandboxPackageLoader`：签名、哈希、`portVersion`、`protocolVersion`）；校验失败 → `CRASHED` + `E_SANDBOX_VERSION` 或 `E_SANDBOX_FORBIDDEN_BINARY` | 握手成功 → `READY` |
| `READY` | `handshake()` 成功 | 可接收 `invoke`/`stream`/`capabilities`/`stats` | 首次任务进入 → `RUNNING` |
| `RUNNING` | 有任务执行或驻留 | 配额与能力校验、审计；可回收至 `READY` | 无任务且空闲 → `READY`；主动关闭 → `STOPPING` |
| `STOPPING` | 用户关闭沙盒/系统回收/`shutdown()` | 取消在途任务、写审计、释放资源 | `STOPPED` |
| `STOPPED` | 正常停止 | 进程销毁/解绑 | 重新启用 → `BINDING` |
| `CRASHED` | 进程死亡且重绑一次失败，或装载校验失败 | 显示错误码 + 重试 + 诊断入口；宿主不受影响 | 用户重试 → `BINDING` |
| `QUOTA_EXCEEDED` | 内存/CPU/文件等超限终止 | 记录错误码与用量；需任务级恢复或重启 | 重启 → `BINDING` / `READY` |
| `DEAD` | 进程不可用且无法重绑 | 仅可查看诊断与审计 | 用户重启应用 → `UNINITIALIZED` |

关键规则：

1. 崩溃隔离：`IBinder.DeathRecipient` 监听；沙盒死亡后 1s 内自动重绑一次；再次失败进入 `CRASHED` 并显示错误码与诊断入口。
2. 空闲回收：无调用 10 分钟后自动 `STOPPED` 释放内存，不影响会话数据（数据在 `sandbox/files/` 持久化）。
3. 健康检查：`ping()` 通过 `stats()`/`capabilities()` 或 `invoke("port.selftest")` 返回移植版版本、协议版本、能力清单、资源用量；诊断页展示。
4. 装载校验：移植版包体携带 `portVersion` 与 `protocolVersion`；装载前校验签名与哈希；不匹配拒绝装载并给 `E_SANDBOX_VERSION`；发现 ELF/非白名单 so 给 `E_SANDBOX_FORBIDDEN_BINARY`。
5. 沙盒关闭时：`SandboxClient` 不绑定的同时，任何相关调用立即返回 `E_SANDBOX_DISABLED`，不尝试其他执行路径。

---

## 10. 网络与凭据代理

| 项 | 规则 |
|---|---|
| 默认网络 | 沙盒进程默认无网络权限（不申请 INTERNET 给 `:sandbox` 进程；由宿主进程代发） |
| 出站代理 | 沙盒发起请求 → 宿主 `SandboxNetworkProxy` 校验 `net.host:<host>` 能力 → OkHttp 代发 → 结果回传；全程记审计（时间、主机、方法、结果码、耗时） |
| 主机匹配 | 精确主机名或 `*.domain` 通配；仅 `https://`，端口 443（其他端口需显式授权并在 UI 标注）；禁止 IP 直连字面量（除非该 IP 被显式加入授权列表） |
| 限流 | 每分钟 30 次、并发 4；超限 `E_SANDBOX_RATE_LIMIT` |
| 直连检测 | 沙盒内网络访问尝试被阻断并记审计 `net.direct_denied`；集成测试断言抓包为空 |
| 凭据 | 沙盒不持有 API Key 明文与 Keystore 句柄；宿主按次签发 `SandboxToken`（5 分钟有效、仅限声明能力、绑定 `taskId` 与能力列表），过期即失效；日志与审计中 token 值脱敏 |
| 模型代理 | 沙盒的模型调用请求经宿主 `ModelGateway` 执行，宿主注入凭据；沙盒只拿结果流 |
| 通知代理 | 沙盒请求通知经宿主 `NotificationController` 发送，受 `notify.post` 能力与频控约束 |

---

## 11. 反绕过与防滥用（必须实现）

| 措施 | 实现 | 触发结果 |
|---|---|---|
| 装载前扫描 | `BinaryGuard` 扫描沙盒包与目录，发现 ELF 可执行文件或非白名单 `lib*.so` 拒绝装载并告警 | `E_SANDBOX_FORBIDDEN_BINARY`（`DSH-E-4008`） |
| 篡改校验 | `SandboxPackageLoader` 校验签名与哈希、`portVersion`/`protocolVersion` | `E_SANDBOX_VERSION`（`DSH-E-4007`）或拒绝装载 |
| Service 暴露面 | `exported=false`；不接受外部 Intent 指令；Binder 入口 signature 级权限保护，非本应用签名调用直接拒绝 | 拒绝调用并记日志 |
| 危险 API 拦截 | 沙盒进程内拦截 `Runtime.exec`、`ProcessBuilder`、`System.load` 任意路径、`DexClassLoader`、绕过网络策略的调用；通过包装入口 + 静态检查 + 自定义 Lint 规则实现 | 抛异常、记审计、必要时终止任务 |
| proot/qemu/Termux 阻断 | 检测以 proot/qemu/Termux 风格环境启动 `dsh`、`dsh-go` 等 DSH Linux 版二进制的尝试 | `E_SANDBOX_LINUX_BINARY`（`DSH-E-4009`）并阻断 |
| 宿主绕过检测 | 单测断言宿主无直接引用 `LinuxCompatEngine`/移植版内部类；自定义静态检查（依赖方向 + 禁止导入规则）；代码评审记录 | CI 失败或评审不通过不得结版 |
| 审计 | `SandboxAuditLog` 记录调用方、时间、能力、目标、结果码；环形 2MB JSONL；诊断页可导出（默认脱敏，经 `Redactor`） | 审计可导出 |
| 权限复核 | 每个 AIDL 方法入口 `CapabilityGuard` 复核；撤销后立即拒绝对应能力调用 | `E_SANDBOX_CAP_DENIED` |
| 无 shell 保证 | 沙盒无命令执行入口、无通用 `exec` 方法；白名单方法表静态冻结于包内 | 非白名单方法返回 `E_SANDBOX_INVALID_REQUEST` |

---

## 12. 版本协商与兼容

| 项 | 规则 |
|---|---|
| 版本字段 | `portVersion`（移植版自身版本）与 `protocolVersion`（沙盒协议版本），均为 `MAJOR.MINOR.PATCH` |
| 协商 | `handshake(hostProtocolVersion)`：沙盒检查主版本；主版本不一致立即返回 `E_SANDBOX_VERSION` 并禁用后续调用；次版本差异按“较新方向后兼容”处理，未知字段忽略并记录诊断 |
| 不匹配展示 | 沙盒管理页显示“移植版协议 1.x 与宿主 1.y 不兼容”；状态胶囊置为错误态；提供诊断入口 |
| ABI 与页对齐 | 路径 A 为纯 Kotlin，无原生 ABI 依赖；若未来切换路径 B，需按 16KB 页对齐构建并验证所有 ABI |
| 协议版本发布 | 宿主与移植版同步升级；升级需在版本开工申请中说明兼容策略并更新本表 |

---

## 13. 首个编码版最小闭环范围

**必须在首个编码版交付的内容（不可后移）**：

1. `:sandbox` 独立进程 Service + `ISandboxService` AIDL 声明与实现骨架（9 个方法均可用；复杂方法可先返回空统计，但接口不可缺）。
2. `SandboxPackageLoader` 装载校验（版本、签名、哈希、ELF 扫描最小集）。
3. 最小能力校验集：`session.read`、`session.write`、`model.invoke`、`tool.invoke`（其余能力返回未授权 `E_SANDBOX_CAP_DENIED` 并在审计记录）。
4. `LinuxCompatEngine` 最小实现：`port.selftest`（返回引擎信息与回显）与 `port.stream.echo`（校验流式回调与取消）；DSH 协议相关方法在 `TBD` 位以占位方法返回 `E_SANDBOX_INVALID_REQUEST`/`TBD` 错误，不伪造语义。
5. 宿主 `SandboxClient`：绑定、握手、授权、`invoke`、`stream`、取消、`stats`、关闭状态处理、重绑一次的 `DeathRecipient`。
6. 端到端链路（单测 + 演示）：宿主绑定 → `handshake()` 版本校验 → `grant(session.read)` → `invoke(port.selftest)` 成功 → `stream(port.stream.echo)` 收到分块并 `onChunk` 回调 → `cancel` 生效 → 未授权能力调用返回 `E_SANDBOX_CAP_DENIED` 并记审计 → 关闭沙盒返回 `E_SANDBOX_DISABLED`。
7. 架构断言测试：宿主无绕过沙盒直接调用移植版的路径（单测 + 静态检查 + 评审记录）；沙盒目录混入 ELF 被拒绝；包体篡改被拒绝。
8. CODE_NOTES.md 建立；`checkNoComments` 与 `verifyCodeNotes` 接入 CI。

**可后移到后续版本（需用户指定版本号）**：完整配额执行（内存/CPU/文件/出站限流）、`SandboxNetworkProxy` 与 `SandboxTokenIssuer`、工具/模型/通知反向代理、完整 DSH 协议方法、崩溃重绑完整策略、审计导出 UI、沙盒管理页（建议随 UI 壳 MVP）、反绕过完整规则与自定义 Lint、性能基准。

> 边界说明：最小闭环只证明“宿主经沙盒调用移植版且无绕过路径”，不声称具备完整 DSH 功能；完整功能按协议资料与后续版本补齐，版本归属以用户指定为准。

---

## 14. 移植版验收标准

### 14.1 第 11.7 节八项逐条

| 编号 | 验收项 | 通过标准 | 验证方式 | 归属 |
|---|---|---|---|---|
| A-01 | 沙盒进程被杀后宿主自动重绑，会话不丢 | 杀死 `:sandbox` 进程，1s 内自动重绑一次；重绑后会话数据仍在，任务可继续；重绑失败进入 `CRASHED` 显示错误码与诊断 | Instrumentation + 集成 | 最小闭环（重绑一次）/ 稳定化版（完整） |
| A-02 | 未授权能力调用被拒绝并记审计；错误码正确 | 未授权调用返回 `E_SANDBOX_CAP_DENIED`（`DSH-E-4001`）；审计记录调用方/时间/能力/结果码；授权后可用；撤销后立即拒绝 | 单元 + Instrumentation | 最小闭环 |
| A-03 | 沙盒崩溃不导致宿主崩溃 | 注入沙盒崩溃/异常退出，宿主进程存活、UI 可用、错误提示与诊断入口出现 | Instrumentation | 最小闭环（逻辑）/ 稳定化版 |
| A-04 | 沙盒内无网络直连（断言/抓包为空） | 沙盒直接网络访问被阻断并记审计；抓包无沙盒直连流量；仅代理出站 | Instrumentation + 抓包 | 稳定化版（代理能力归属待定） |
| A-05 | 混入 ELF 或非白名单 so 被拒 | 装载前扫描发现 ELF/非白名单 so 拒绝装载并 `E_SANDBOX_FORBIDDEN_BINARY`；篡改包签名/哈希/版本被拒 | 单元 + 夹具 | 最小闭环（最小集） |
| A-06 | 配额超限触发对应错误码 | 内存/CPU/文件/并发/出站/日志各项超限返回对应错误码 | 单元 + Instrumentation | 稳定化版（按归属） |
| A-07 | 架构断言：宿主代码不存在绕过沙盒直接调用移植版的路径 | 单测 + 静态检查（禁止导入/依赖方向）+ 代码评审三者通过，评审记录入版本报告 | 单测 + 静态检查 + 评审 | 最小闭环 |
| A-08 | 沙盒关闭时相关功能返回明确错误，不回退到任何 Linux 二进制执行路径 | 关闭沙盒后所有沙盒调用返回 `E_SANDBOX_DISABLED`；仓库与运行时不存在任何未移植 ELF；无 proot/qemu/Termux 回退 | 单元 + 静态检查 + 评审 | 最小闭环（逻辑） |

### 14.2 补充验收项（本规格新增）

| 编号 | 验收项 | 通过标准 | 归属 |
|---|---|---|---|
| A-09 | 握手版本不兼容拒绝 | 主版本不一致返回 `E_SANDBOX_VERSION` 并禁用调用；UI 显示“移植版协议 1.x 与宿主 1.y 不兼容” | 最小闭环 |
| A-10 | 审计导出脱敏 | 导出审计日志经 `Redactor`；不含凭据、token、私钥；默认脱敏且不可关 | 稳定化版 / UI 壳 MVP |
| A-11 | 端到端最小链路 | 宿主 bind → handshake → grant → invoke → stream → cancel → unbind 全链路通过 | 最小闭环 |
| A-12 | 签名权限与 exported=false | 非签名应用无法绑定 Service；`exported=false` 检查通过 | 最小闭环 |
| A-13 | proot/qemu/Termux 阻断 | 模拟尝试被识别并 `E_SANDBOX_LINUX_BINARY` 阻断 | 稳定化版（完整）/ 最小闭环（规则与静态检查） |
| A-14 | 性能与资源基线 | 记录 `invoke` 延迟 p50/p95、沙盒常驻内存增量、冷启动是否受影响（沙盒异步不阻塞 UI） | 首个编码版记录，稳定化版设阈值 |
| A-15 | 日志与审计容量 | 审计环形 2MB 覆盖旧日志；调出容量与轮转断言 | 稳定化版 |

### 14.3 差异清单（路径 A 必须维护）

对照 DSH Linux 版 CLI/配置语义，逐项列出“已实现 / 差异 / 不支持 / TBD”，在首个编码版建立文件并在每个版本更新。未取得 `TBD-010` 前，差异清单以“待对照”标注，不得声称完全兼容。

---

## 15. 风险与回退

| 风险 | 应对 | 回退 |
|---|---|---|
| 非 Root Android 无内核级隔离 | 如实标注“进程隔离 + 能力约束 + 代码审计”三层局限；不声称等同内核沙盒 | 文档与 UI 明示边界 |
| 沙盒无协议资料，最小闭环只能自测 | 以 `port.selftest`/`port.stream.echo` 证明机制；DSH 协议方法标 `TBD`，不伪造语义 | 资料到位后补充协议测试，不改变沙盒架构 |
| 路径 A 重写与 DSH Linux 版行为存在偏差 | 维护差异清单；逐项对照修正；未验证项显式标注 | 若差异不可接受，在用户同意下评估路径 B |
| 反绕过可被绕过或误伤 | 静态检查 + 单测 + 评审三重；白名单变更需评审；误伤可关闭对应检查但不关闭沙盒 | 出现高危绕过立即阻断发布并修复 |
| 沙盒崩溃/配额导致体验问题 | 崩溃隔离、1s 重绑一次、状态可见、诊断入口、空闲回收 | 用户可手动重启；关闭沙盒时功能明确不可用，不回退 Linux 路径 |
| 性能开销 | 异步绑定不阻塞 UI；记录延迟与内存基线；按需回收 | 超预算时先优化，仍超则记录并报批 |
| 许可证问题 | 见第 3 节 | 禁止则暂停对应交付并上报 |

---

## 16. 待确认项

| 编号 | 内容 | 需要 |
|---|---|---|
| TBD-011 | DSH Linux 版许可证与官方性授权事实 | 用户提供许可证文件/授权说明 |
| TBD-010 | DSH Linux 版 CLI 行为与配置语义 | 用户提供源码/文档 |
| TBD-001–009 | DSH 协议格式 | 用户提供规范与样例 |
| TBD-021 | 沙盒后续能力与第 17 页归属版本 | 用户指定 |
| TBD-023 | 前台服务类型（影响首次装载保活） | UI 壳 MVP 开工申请报批 |
| — | 路径 A 选定与“兼容实现（非官方移植）”标注 | 用户确认（如无异议按本方案冻结） |

## 13. 改进版沙盒系统（相对 DSH Go，v0.1.1-ui-beta 修订）

本项目的沙盒系统不是 DSH Go 沙盒（PRoot Ubuntu）的复刻，而是在同一定位上重做的改进实现：

| 维度 | DSH Go（参照） | 本项目（改进版） |
|---|---|---|
| 基础系统 | Ubuntu（PRoot，约 1 GB） | Alpine Linux（约 220 MB，低耗电） |
| 调用边界 | 引擎直接执行 | 能力默认全关，宿主与 DSH 每次调用经 AIDL 逐项校验 |
| 配额与限流 | 无内置限制 | 每分钟 120 次、每日 2000 次，超限返回 DSH-E-4006 / DSH-E-4004；内存 512 MB、存储 1 GB 硬上限 |
| 审计 | 应用日志 | 命令、文件、网络、结果码全量 JSONL 环形审计（2 MB），可脱敏导出 |
| 进程隔离 | 与 App 同进程运行运行时 | 引擎与沙盒运行时置于 :sandbox 独立进程，崩溃自动重绑一次 |
| 文件共享 | SAF 开放工作区、根目录维护模式 | 工作区共享收窄到 /root/workspace；根目录维护模式默认关闭 |
| 标注 | 官方引擎 | 兼容实现（非官方移植） |

实现落点：`sandbox: SandboxRuntimeConfig / SandboxQuota / LinuxCompatEngine`（port.selftest 返回 runtime 上限信息），UI 落点为「Linux 沙盒（DSH 可调用）」页的用量与改进点卡片。
