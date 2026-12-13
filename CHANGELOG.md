# 变更记录

## 1.05.3

- 更新检查增加 ghproxy 回退：配置地址与直连都失败时自动走代理，签名校验不变；
- 签名失败改为终态错误，不再尝试其它镜像。

## 1.05.2

- 版本号更新，代码与 1.05.1 相同（用于验证更新链路）。

## 1.05.1

- 修复「缺少前置」对话框被任意警告触发、列表为空且“自动补齐”空转的问题；加载器不匹配等其它警告改为「模组警告」提示。

## 1.05

- `ConfigManager` 改为实例级路径并提供测试构造器；同一 JVM 并发保存时不再抛 `OverlappingFileLockException`；
- 新增 5 个 `config` 包测试（加密往返、坏密文不清空、保存语义、加载损坏、并发保存、数据根解析），测试总数 78 → 92。

## 1.04.11

- 发布拆成四个包：`portable.zip` / `Setup.exe`（需本机 JDK）与 `portable-with-java.zip` / `Setup-with-java.exe`（自带运行时）。

## 1.04.10

- 发布包改为自包含：CI 用 `jlink` 生成运行时，`portable.zip`/`Setup.exe` 内置 Java，用户无需安装 JDK；
- native launcher 优先使用 `runtime\bin\javaw.exe`，找不到时提示「安装包可能不完整」而不是引导安装 JDK；
- README 更新使用/构建说明，不再写死版本号。

## 1.05

- NBT 解析增加嵌套深度（512）与数组/列表长度上限，畸形 `level.dat` 抛 `IOException` 而不是 `StackOverflowError`/OOM；
- `WorldInfo.read` 接住 `Error` 并记录审计日志，存档损坏时返回「读取失败（存档可能损坏）」；
- 新增 `NbtReaderLimitsTest` 覆盖深度攻击、超大数组、负长度；
- `SkinHeadUtil` 头像响应上限 2 MB，`VideoWallpaper` 高度上限 2160；
- `NbtWriter` 增加对称的深度上限（512），避免写出读不回来的 NBT；
- `ModConflictDetector` 两处循环内正则提为 `static final`，与同文件风格统一；
- 启动器 JVM 参数改为 `-Xms96M -Xmx512M -XX:+UseSerialGC -Xss512k`，WorkingSet 从 572 MB 降到 317 MB；
- 图标加载失败写入审计日志，不再静默回退默认图标；
- 透明窗口补 `WS_EX_APPWINDOW` 与窗口类图标（JNA），任务栏按钮正常显示 ACL 图标。

## 1.04.7（2026-12-12）

- 更新清单签名载荷抽出 `ManifestPayload`，签发端与客户端共用同一实现；
- `VersionWatcher` 恢复 `ENTRY_CREATE` / `ENTRY_DELETE` 的 INFO 日志（`ENTRY_MODIFY` 仍为 DEBUG）；
- 新增 TaskItem 线程行为测试，确认后台写入经 FX 线程生效；
- 发布流程增加 CI 失败诊断摘要。

## 1.04.6（2026-12-12）

- 更新清单改用 Ed25519 签名，校验失败拒绝更新；SHA-256 优先；
- 新增 `MIN_SIGNED_VERSION` 逃生阀，避免漏签导致全员断更；
- 公开密钥覆盖开关仅限 `-Dacl.selftest=true`；
- 启动失败面板：区分 `Error`/`Exception`，改用独立窗口，支持导出诊断包；
- 导航滑块 NaN 防护，新增 `-Dacl.selftest.nanPill` 自检开关；
- 下载任务属性写入统一走 `TaskItem.onFx()`；
- 账号令牌解密失败标记 `needsRelogin`，启动前拦截坏令牌；微软重复登录按 UUID 复用；
- 配置保存失败返回 `boolean` 并弹 Toast（`ConfigSaveException`）；
- 审计日志新增 `--username` / `--uuid` / `-Duser.name` 脱敏，启动时清洗历史日志；
- `game-launch.log`、`download-errors.log` 迁移到数据根并纳入诊断包；
- 旧配置、旧日志自动迁移并归档脱敏；
- 搜索请求加入序号，缓存键补 MC 版本，缓存改为 LRU；
- 完整性检测文案降级为「文件缺失/损坏检测」；
- CI 改为 `gradlew build installDist`，发布前跑测试与 `verifyNoPersonalData`。

## 更早

- 更新包校验从 SHA-1 升级为 SHA-256 优先；
- 删除重复的「版本隔离」开关，统一到设置 → 游戏；
- 移除仓库内的构建产物、测试夹具与旧打包脚本。
