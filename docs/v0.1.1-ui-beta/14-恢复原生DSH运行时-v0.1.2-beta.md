# 14-恢复原生 DSH 运行时（v0.1.2-beta）

## 决策

撤销 v0.1.1 系列的 engine-port 兼容实现（stub 引擎），恢复上游 DSH Go 的**原生 DSH Linux 移植运行时**。理由：DSH Go 的 Flutter UI 通过 `/api/remote.mux` WebSocket + 数百个 `/api/*` RPC 端点驱动，兼容实现仅覆盖 4 个 REST 端点，无法支撑 UI 的完整功能面（账户登录、会话流、$events 事件流全部依赖引擎端点），强行补齐等于用 Kotlin 重写整个 DSH 内核——违背"DSH 内核不能更改"的约束。

## v0.1.2-beta 构成

| 组件 | 来源 | 说明 |
|---|---|---|
| DSH 内核 | 上游 `@deepseek-ai/dsh` 0.3.0-rc.2（npm 锁定） | 内核零修改，补丁仍走上游 runtime/patches |
| Node 运行时 | 上游 Node 24.22.3 linux-arm64 | 与上游 build-runtime.sh 一致 |
| rootfs | 上游 Ubuntu 24.04 base + extra debs | assemble 脚本产出 rootfs-arm64-v8a.tar.xz |
| 启动器 | tawcroot（`libtawcroot.so`，NDK 源码构建） | 免 PRoot 原生启动，上游默认开启（秒加载） |
| root PTY | `libdsh-pty.so`（NDK 源码构建） | 交互式 UID 0 终端 |
| PRoot | 跳过（SKIP_PROOT=1） | termux 主仓已滚动删除 pinned 版本；tawc 为默认启动器，PRoot 仅是回退方案 |
| 网页 UI | `dsh web` 自带原版前端 | 内核未改，网页 UI 即原版 DSH Linux 的 UI |
| Flutter UI | 上游原版 | 仅保留 api_key_page 防卡页修复 |

## 构建链（CI build-apk.yml fork-arm64-apk job）

1. clone upstream → `sed` 版本号 0.1.2-beta
2. `SKIP_PROOT=1 runtime/build-runtime.sh arm64-v8a`（补丁：termux deb 改走 Packages 索引动态解析、ubuntu-ports 镜像切 aliyun、SKIP_PROOT 跳过 proot 并写空 jnilibs 清单）
3. `runtime/tawcroot/build.py` + `runtime/root-pty/build.py`（NDK）
4. `flutter build apk --debug --target-platform android-arm64 --flavor arm64`——fork 的 `android/app/build.gradle.kts` sourceSets 原生拾取 `runtime/out`、`runtime/out-tawcroot`、`runtime/out-root-pty`，无需拷贝资产

## 修复记录

- 引导页 `api_key_page.dart` 的 `_skip`：先跳转再异步落盘（原来 `await SharedPreferences` 挂起会让 "Set up later"/返回按钮卡死——Redroid 与真机均可复现的"退不出去"根因之一）
- PortEngine stub 的 JSON 转义错误、EventSink.emit 引用错误：随 stub 一并废弃
- v0.1.1 遗留的 `/api/remote.mux` ready 握手实现：随 stub 一并废弃

## 版本

- v0.1.2-beta：恢复原生内核 + 原版网页 UI + tawcroot 秒启动

## 签名（v1+v2+v3）

- AGP 对 minSdk 24+ 默认只签 v2/v3，部分国产 ROM 安装器会报"安装包不含证书"
- tools/patch_v1_signing.py 给 debug/low-level signingConfig 补 enableV1Signing = true（与上游 release 签名的做法一致，见上游 build.gradle.kts 注释）
- 验证：jarsigner -verify → jar verified（v1）；apksigner verify → v2/v3 true
- ⚠️ 不要用外部工具重签/重打包：重签会改动 zip 内容，trigger app 内 rootfs 的 SHA-256 校验失败（"内置运行环境未通过 SHA 256 校验"）

## 当前 Release 资产

- dsh-go-port-v0.1.2-beta-arm64-debug.apk，392047626 字节
- sha256 34e31d2589e3456e8666c006dd91299a7d2676b9213839139925983832603ba4
