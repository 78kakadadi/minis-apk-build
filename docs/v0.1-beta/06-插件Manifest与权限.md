# 06 · 插件 Manifest 与权限

| 项 | 值 |
|---|---|
| 文档版本 | v0.1-beta |
| 对应 App 版本 | v0.1-beta（第一版 · 规格冻结版） |
| 生成日期 | 2026-12-31 |
| 资料状态 | DSH 原版插件规范、签名算法与分发方式未获得（`TBD-015`、`TBD-016`）；本文件为**本项目草案**，不声称等同原版 |

---

## 1. 定位与范围

| 项 | 内容 |
|---|---|
| 目标 | 定义插件 manifest 的严格 schema、权限模型、校验流程、安装/更新/卸载/撤销生命周期、市场索引与 UI 展示 |
| 交付范围 | 生态扩展版交付插件市场前端、manifest 校验、签名校验、权限展示与撤销 |
| 插件运行形态 | **`TBD-015`**：原生插件 AAR / 远程插件（MCP/SSH）/ 配置声明型插件均未确定；运行形态未定前，市场只做安装、校验、权限管理，不承诺执行任意插件代码，也不静默运行未定义形态 |
| 与 DSH 原版关系 | 字段名与语义待 `TBD-016` 对齐；对齐前所有对外描述标注“本项目草案” |

---

## 2. `plugin.json` 严格 Schema 草案

解析规则：`ignoreUnknownKeys = false`（未知字段即拒绝）；所有字段必填除非标注可选；字符串做长度与字符集校验。

| 字段 | 类型 | 必填 | 约束 | 说明 |
|---|---|---|---|---|
| `schemaVersion` | Integer | 是 | 当前为 `1` | manifest 版本 |
| `id` | String | 是 | 正则 `^[a-z0-9][a-z0-9._-]{2,63}$`；反向域名或稳定短名 | 插件唯一标识 |
| `name` | String | 是 | 1–48 字符 | 展示名 |
| `version` | String | 是 | 语义化版本 `MAJOR.MINOR.PATCH` | 插件版本 |
| `author` | String | 是 | 1–64 字符 | 作者/组织 |
| `description` | String | 否 | ≤ 500 字符 | 描述 |
| `homepage` | String | 否 | 仅 `https://` | 主页 |
| `license` | String | 是 | SPDX 标识或 `Proprietary`；≤ 64 字符 | 许可证，详情页展示 |
| `minAppVersion` | String | 是 | 语义化版本 | 最低 App 版本；不满足则禁用安装/更新并给 `DSH-E-3012` |
| `permissions` | Array\<String\> | 是 | 去重；每项必须在权限枚举内；最多 32 项 | 权限声明，见第 3 节 |
| `entry` | String | 是 | 1–256 字符；仅允许相对路径，禁止 `..` 与绝对路径 | 插件入口；语义取决于运行形态（TBD-015） |
| `signature` | String | 是 | Base64（Ed25519 签名，见第 4 节）或 `sha256:<hex>` 摘要固定模式 | 签名/摘要 |
| `signatureAlgorithm` | String | 是 | `ed25519` / `sha256-digest` | 校验模式 |
| `keyId` | String | 否 | ≤ 64 字符；`ed25519` 时必填 | 信任公钥标识 |
| `experimental` | Boolean | 否 | 默认 `false` | 实验插件，UI 紫边 + 标签 + 首次安装额外勾选 |
| `icon` | String | 否 | 相对路径；≤ 256 字符 | 图标（40dp 列表 / 64dp 详情） |

示例（结构示意，非真实签名）：

```json
{
  "schemaVersion": 1,
  "id": "com.example.demo-plugin",
  "name": "Demo Plugin",
  "version": "1.0.0",
  "author": "Example",
  "description": "示例插件",
  "homepage": "https://example.com/plugin",
  "license": "Apache-2.0",
  "minAppVersion": "0.3.0",
  "permissions": ["session.read", "notifications.post"],
  "entry": "plugin.json",
  "signature": "sha256:0000000000000000000000000000000000000000000000000000000000000000",
  "signatureAlgorithm": "sha256-digest",
  "experimental": false
}
```

---

## 3. 权限枚举（草案）

| 权限 | 说明 | 风险级别 | 撤销后行为 |
|---|---|---|---|
| `session.read` | 读取会话与消息 | 中 | 相关能力立即失能并返回权限错误 |
| `session.write` | 写入/修改会话 | 高 | 同上 |
| `model.invoke` | 经宿主发起模型调用 | 高 | 同上 |
| `tool.invoke` | 调用宿主已注册工具 | 高 | 同上 |
| `mcp.call` | 调用 MCP 工具 | 高 | 同上 |
| `network.host:<host>` | 访问指定域名（每域名一项，`<host>` 为精确主机名或 `*.domain` 通配） | 中 | 出站请求被拒绝并记审计 |
| `files.read:<scope>` | 读取应用为插件分配的存储作用域 | 中 | 读取被拒绝 |
| `files.write:<scope>` | 写入插件作用域 | 中 | 写入被拒绝 |
| `clipboard.read` | 读取剪贴板 | 高 | 读取被拒绝 |
| `clipboard.write` | 写入剪贴板 | 低 | 写入被拒绝 |
| `notifications.post` | 发送通知 | 低 | 通知被拒绝 |
| `share.create` | 生成加密分享 | 中 | 生成被拒绝 |

规则：

1. 权限字符串大小写敏感；未知权限直接拒绝安装（`DSH-E-3009`）。
2. 安装前必须弹窗逐项列出权限名、说明与用途；用户可拒绝任一权限导致安装取消。
3. 禁止静默安装、静默授权、默认全部同意。
4. 权限撤销即时生效；撤销后插件相关能力立即失能，不等待重启。
5. 更新时权限集合发生新增 → 重新弹窗确认新增权限；仅减少权限时无需确认但需提示。
6. 插件权限与沙盒能力是两套独立体系；插件若需要沙盒能力，仍须走沙盒能力授权（详见文档 11）。

---

## 4. 签名与校验

### 4.1 两种校验模式

| 模式 | 适用 | 计算方法 | 失败错误码 |
|---|---|---|---|
| `sha256-digest` | 无签名基础设施时的摘要固定（来源可信索引提供摘要） | 对插件包目录规范序列化后的内容计算 SHA-256，与 `signature` 中 `sha256:<hex>` 比对（大小写不敏感） | `DSH-E-3010` |
| `ed25519` | 推荐模式 | 对 manifest 去掉 `signature` 字段后的规范化 JSON（键按字典序、UTF-8、无多余空白）做 Ed25519 验签；公钥按 `keyId` 从受信任公钥清单获取 | `DSH-E-3010`（签名不符）/ `DSH-E-3010`（公钥未知） |

> 公钥分发与信任根属于 `TBD-016`；在获得官方规范前，信任公钥仅内置应用发布版本中，不允许运行时静默添加。

### 4.2 校验顺序

1. JSON 解析与严格 schema（未知字段/缺字段/类型错 → `DSH-E-3009`）。
2. `minAppVersion` 与当前 App 版本比较（不满足 → `DSH-E-3012`）。
3. 权限枚举校验（未知权限 → `DSH-E-3009`）。
4. 签名/摘要校验（失败 → `DSH-E-3009`/`DSH-E-3010`）。
5. 包体安全检查：禁止可执行文件（ELF）与非白名单 `.so`；`entry` 路径越界检查。
6. 通过后进入安装/更新流程。

---

## 5. 生命周期

| 阶段 | 行为 | 失败/异常 |
|---|---|---|
| 市场索引拉取 | 远程拉取索引 JSON（支持 ETag 缓存）；离线显示缓存并标“离线，仅显示已缓存” | 失败保留缓存 + 错误提示 |
| 下载 | 下载插件包到应用私有缓存目录；校验大小上限（单包 ≤ 20MB） | 失败可重试 |
| 校验 | 按第 4.2 节顺序执行 | 显示错误码与原因 |
| 安装 | 解压到 `filesDir/plugins/<id>/<version>/`；写入 `plugins` 表（manifest、签名状态、权限、安装时间）；写审计日志 | 失败清理半成品 |
| 启用/停用 | 更新 `enabled`；停用后不参与工具/功能暴露 | — |
| 更新 | 新版本重新走校验；权限新增需重新确认；保留旧版本直到新版本校验通过 | 失败保留旧版本 |
| 卸载 | 危险确认弹窗；删除插件目录与元数据；撤销全部权限；写审计 | — |
| 权限撤销 | 更新权限记录并即时失能；界面提示影响 | — |

---

## 6. 市场索引 Schema 草案

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `indexVersion` | Integer | 是 | 当前 `1` |
| `generatedAt` | Long | 是 | epoch ms |
| `sourceName` | String | 是 | 索引来源名称 |
| `entries` | Array\<IndexEntry\> | 是 | 插件条目 |

`IndexEntry` 字段：`id`、`name`、`author`、`version`、`description`、`license`、`minAppVersion`、`permissions[]`、`experimental`、`downloadUrl`、`sha256`、`sizeBytes`、`updatedAt`、`changelog`（可选）。索引条目仅作展示与下载；安装前仍以包内 `plugin.json` 为准并重新校验。

---

## 7. 存储

| 存储 | 内容 |
|---|---|
| Room `plugins` 表 | id, version, name, author, license, manifest_json, signature_algorithm, signature_status, permissions_json, granted_json, enabled, experimental, installed_at, source |
| `filesDir/plugins/<id>/<version>/` | 插件包文件 |
| 审计日志 | 安装/更新/卸载/授权/撤销/校验失败事件（走 `Logger` 与沙盒外审计记录） |

---

## 8. UI 规格对应

| 页面/元素 | 要求 |
|---|---|
| 市场列表卡（104 高） | 40dp 图标、名称、作者、版本、权限前 2 项 + “+N”、兼容/实验标签、安装/更新按钮 |
| 推荐横卡（140 高） | 图片/图标 + 名称 + 简介 + 来源 |
| 详情页 | 64 图标、名称、作者、版本、来源、签名摘要、描述、权限列表（名称/说明/授权状态/撤销开关）、更新日志（折叠）、兼容与最低 App 版本、安装/更新/卸载/启用 |
| 状态 | 不兼容（按钮禁用 + 原因）、离线缓存横幅、空/加载/错误、已安装/可更新/实验标签 |
| 弹窗 | 安装前列权限；卸载危险确认；实验插件首次安装额外勾选 |
| 双皮肤 | 按文档 08 与 `design/tokens.json` 实现，两套皮肤均含全部状态 |

---

## 9. 验收标准

1. 未知字段、缺字段、非法 `id`、非法 semver、未知权限、路径越界均在安装前被拒绝并返回正确错误码。
2. `minAppVersion` 不满足时禁用安装/更新并显示原因（`DSH-E-3012`）。
3. `sha256-digest` 与 `ed25519` 校验均可通过/拒绝夹具；篡改 manifest 或包体内容校验失败。
4. 安装前列权限弹窗；拒绝任一权限导致安装取消；不存在静默安装/授权路径。
5. 权限撤销即时生效并有 UI 反馈；更新新增权限必须重新确认。
6. 卸载经危险确认并清理文件与权限。
7. 市场索引离线缓存、ETag、错误重试可用。
8. 不兼容/实验/离线/空/加载/错误状态在双皮肤下均有截图。
9. 插件运行形态未定时，不出现任何“已运行插件代码”的虚假能力；UI 与文档标注 `TBD-015`。

---

## 10. TBD

| ID | 内容 | 影响 |
|---|---|---|
| TBD-015 | 插件运行形态与 `entry` 语义 | 插件是否能真正执行功能；生态扩展版范围 |
| TBD-016 | DSH 原版 manifest 字段、签名算法、公钥分发与市场来源 | 兼容性与信任根 |
| TBD-017 | 插件与连接器 OAuth 的边界 | 授权模型 |
