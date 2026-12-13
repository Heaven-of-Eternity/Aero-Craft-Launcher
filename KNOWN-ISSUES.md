# 已知问题

已修复内容见 [CHANGELOG.md](CHANGELOG.md)，这里只保留尚未处理或明确不修的项。

## 不修（附理由）

| 位置 | 问题 | 决定 | 理由 |
|---|---|---|---|
| `config/TokenCipher.java` | 令牌加密密钥由 `COMPUTERNAME + USERNAME + 固定盐` 派生，同机其他用户可解 | **不修（1.1）** | 需要改用 DPAPI/系统密钥库并处理迁移；当前方案能阻止配置文件被单独拷走后直接使用。README 不宣称“防同机攻击”。 |
| `tools/installer/Installer.cs` | 安装/卸载时枚举 `java.exe`，命令行包含目标安装路径即结束进程 | **不修** | 安装器要求先退出启动器，匹配范围限定在目标安装目录；改为按进程句柄/模块路径枚举需要 Win32 调用，收益低于风险。 |
| `download/` 多套下载实现 | `DownloadManager` 校验哈希，`HttpFileDownloader` 等辅助路径不校验 | **不修（1.1）** | 主下载路径统一走 `DownloadManager`；辅助路径下载的是资源包/Java 等可重试文件。 |
| `core/LauncherEngine.java`、`version/RuleEvaluator.java`、`update/Updater.java` | classpath 补丁硬编码 `;`；`features` 分支恒真；`1.4` 与 `1.04` 比较相同 | **不修** | 仅支持 Windows；当前不使用 `features` 条件；发布版本号由发布流程约束。 |
| 结构与样式 | `theme.css` 重复规则、双设置页、超大文件、`catch (... ignored)`、死代码 | **不修（1.1）** | 1.0 期间拆分会改变层叠顺序或行为，需要逐页视觉回归。 |

## 待处理

| 位置 | 问题 | 优先级 |
|---|---|---|
| `ui/GameOptionsPage.java:1564` | 下载安装 Java 后列表要重启才刷新（`detectedJavas` 从不清空） | P2 |
| `LauncherApplication.java:209-227` | 关窗依赖 `halt(0)`；非守护线程清理不完整 | P2 |
| `tools/sign-launcher.ps1:28` | 自签证书写入 `LocalMachine\Root`（开发脚本，不随包发布） | P2 |
| `config/ConfigManager.java`、`AppHome.java` | 数据根解析仍有两套实现 | P2 |
| 结构与测试 | `GameOptionsPage` / `InstanceDetailPage` / `LaunchPage` 超大文件；`LaunchPage`、`CurseForgeClient` 等无测试 | P2 |
