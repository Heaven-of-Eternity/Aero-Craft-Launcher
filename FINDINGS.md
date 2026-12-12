# 已知问题与决定

只保留"明确不修"的项，每条给出理由。已修复项见 [CHANGELOG.md](CHANGELOG.md)。

| 位置 | 问题 | 决定 | 理由 |
|---|---|---|---|
| `config/TokenCipher.java` | 令牌加密密钥由 `COMPUTERNAME + USERNAME + 固定盐` 派生，同机其他用户可解 | **不修（1.1）** | 需要改用 DPAPI/系统密钥库并处理迁移，属于密钥管理改造；当前方案仍能阻止配置文件被单独拷走后直接使用。README 不宣称"防同机攻击"。 |
| `tools/installer/Installer.cs` | 安装/卸载时枚举 `java.exe`，命令行包含目标安装路径即结束进程 | **不修** | 安装器要求先退出启动器，匹配范围限定在目标安装目录；改为按进程句柄/模块路径枚举需要 Win32 调用，收益低于风险。 |
| `download/` 多套下载实现 | `DownloadManager` 校验哈希，`HttpFileDownloader` 等辅助路径不校验 | **不修（1.1）** | 主下载路径统一走 `DownloadManager`；辅助路径下载的是资源包/Java 等可重试文件，1.1 再收敛为一个入口。 |
| `core/LauncherEngine.java`、`version/RuleEvaluator.java`、`update/Updater.java` | 平台/规则类小问题：classpath 补丁硬编码 `;`；`features` 分支恒真；`1.4` 与 `1.04` 比较相同 | **不修** | 本项目仅支持 Windows；当前不使用任何 `features` 条件；发布版本号固定为 `1.04.x`，由发布流程约束。 |
| 结构与样式 | `theme.css` 重复规则、双设置页、超大文件、`catch (... ignored)`、死代码 | **不修（1.1）** | 1.0 期间拆分会改变层叠顺序或行为，需要逐页视觉回归；留到 1.1 有真实反馈后统一处理。 |
