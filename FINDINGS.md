# FINDINGS（清单外问题，登记不修）

记录审查中确认、但不属于当前修复级别的问题。修一条就标「已修复」并注明提交。

## 本轮自查发现并已修复

| 位置 | 问题 | 处理 |
|---|---|---|
| `AppHome.init` 早退分支 | `-Dacl.home` 存在时直接 return，配置/日志迁移从未执行（ACL.exe 总会传该参数） | 两个早退分支都补迁移调用 |
| `AuditLog` | 规则修好后，历史 audit.log 与归档日志里的明文用户名/UUID 仍在 | 启动时 `scrubExisting` 重写；归档文件同步脱敏 |
| `AuditLog.exportBundle` | 只收集 `logs/` 目录，漏掉数据根下的 `game-launch.log`、`download-errors.log` | 补入包内并验证条目 |
| `AccountManager.addMicrosoft` | 重新登录按新条目追加，同一 UUID 出现重复账号且旧账号仍带「令牌损坏」 | 按 UUID 复用并清标记 |
| `ConfigManager.reportFailure` | JavaFX 未初始化时 `Platform.runLater` 抛异常 | 捕获后回退 stderr |
| `ModResourcePage` | 缓存命中不占序号、错误分支不校验序号 | 统一在 `doSearch` 入口占号，错误分支校验 |

## 第五轮质检已修

| 项 | 处理 |
|---|---|
| 签名载荷两份实现 | 抽出 `update/ManifestPayload`，`Updater` 与 `tools/SignManifest` 共用；`ManifestPayloadTest` 锁定编码 |
| `watch` 降噪删掉证据 | `ENTRY_CREATE/DELETE` 恢复 INFO，`ENTRY_MODIFY` 留 DEBUG，启动行恢复 INFO |
| NaN 防护无行为验证 | `TaskItemThreadingTest` 真实跑 FX 线程；`PillGeometryTest` + selftest 开关 |
| `gameDir` 吞异常无注释 | 补注释说明属预期 |
| 长度前缀口径未写文档 | `ManifestPayload` javadoc + `WORKFLOW.md` 注明按 `String.length()` |

## 待处理

| # | 位置 | 问题 | 级别 |
|---|---|---|---|
| 1 | `download/CurseForgeClient.java:325` | `mirrorMode = userKeys.isEmpty()` 未计入构建期注入的 `API_KEYS`，有 Key 仍走降级过滤 | P1 |
| 2 | `version/RuleEvaluator.java:129` | `default -> true == required \|\| required == true` 恒真，`features` 条件永远放行 | P1 |
| 3 | `core/LauncherEngine.java:83,108,120` | classpath 兜底补丁硬编码 `';'`，非 Windows 平台会拼坏 | P1 |
| 4 | `core/LogSanitizer.java:30` | ~~邮箱脱敏只 `toLowerCase`~~ 已改为 `***@domain`；两套实现仍并存 | 已修复 |
| 5 | `tools/installer/Installer.cs:31-46` | 枚举全机 `java.exe/javaw.exe`，命令行含目标路径即 Kill，波及 IDE/CI/其他会话 | P1 |
| 6 | `core/ArgumentsBuilder.java` | 用户参数改为引号感知拆词（`CommandLineTokenizer`），账号字段拒绝控制字符/引号 | 已修复 |
| 7 | `download/` 四套下载实现 | 校验行为不一致：`DownloadManager` 校验 sha1，`HttpFileDownloader`/`DownloadCenter.download()`/`ForgeLibraryPrefetcher` 不校验 | P1 |
| 8 | `version/IntegrityCheck.java` | 基准值本地自生成；已降级文案为「文件缺失/损坏检测」 | 已修复（降级） |
| 9 | `update/Updater.java` | SHA-256 + Ed25519 清单签名（公钥内置，`tools/SignManifest.java` 签发） | 已修复 |
| 10 | `AppHome` / `ConfigManager` | 日志路径已统一走 `AppHome.home()`；数据根仍是两套解析，`ConfigManager.HOME` 为 `static final` | 部分修复 |
| 11 | `styles/theme.css` | 11.8k 行、同名规则重复（`.hmcl-card` 5 次），靠后写覆盖先写 | P2 |
| 12 | `ui/SettingsPage.java` / `HmclSettingsPage.java` | 隔离开关已删；内存滑块与 `recommendedMemoryMb()` 仍两份 | 部分修复 |
| 13 | `update/Updater.java:133-171` | `1.4` 与 `1.04` 判为同版本；`1.4.x` 落字符串比较 | P2 |
| 14 | `ui/AccountPage.java:349`、`ui/IconLoader.java:198` | 死代码：`viewButton`、`clearCache` 无调用 | P2 |
| 15 | 全仓 | 380 处 `catch (... ignored)`，其中 `normalizeGameDir`、`applyWindowOptions` 属用户可感知的静默失败 | P2 |
| 16 | `VersionWatcher` | `ENTRY_MODIFY` 仍会频繁写 DEBUG，日志级别调到 DEBUG 时可能很大 | P2 |
