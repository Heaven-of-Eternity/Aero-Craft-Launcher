# 代码审查记录（2026-12）

审查范围：`src/main/java` 全部 183 个类、构建脚本、CI、安装器。
结论按严重度归档，未修复项保留原文与行号，修复后把状态改成「已修复」并注明提交。

## P0

| 问题 | 证据 | 状态 |
|---|---|---|
| 令牌加密失败回退明文 | `config/TokenCipher.java:43-45`，`ConfigManager.java:74-96` | 已修复（失败即中止保存） |
| 解密失败返回空串，账号被静默清空 | `config/TokenCipher.java:60-64` | 已修复（返回 null，保留原密文） |

## P1

| 问题 | 证据 | 状态 |
|---|---|---|
| 更新包 SHA-1 + 未签名清单，清单可走镜像 | `update/Updater.java:73-80, 221-228` | 未修复 |
| 「启用版本隔离」勾选框无效 | `ui/SettingsPage.java:377-381`（已删除），`config/LauncherConfig.java:329` | 已修复（入口只留设置→游戏） |
| 下载 Java 后列表不刷新 | `ui/HmclSettingsPage.java:1565, 1578, 1429` | 未修复 |
| 搜索结果无序号，旧响应覆盖新结果；缓存键缺 MC 版本 | `ui/ModResourcePage.java:560, 564-568, 614-638` | 未修复 |
| 完整性校验基准值由本地自生成 | `version/IntegrityCheck.java:20-28, 39-58` | 未修复 |
| CI 打包不执行测试 | `.github/workflows/release.yml:21-24`（已加 test） | 已修复 |
| 37 个非守护线程靠 `halt()` 收尾 | `LauncherApplication.java:104,117,122` | 未修复 |
| 自签证书写入全机信任根 | `tools/sign-launcher.ps1:28` | 未修复 |
| 审计日志保留 `--username` / `--uuid` | `core/LauncherEngine.java:427`，`AuditLog.java:126-142` | 未修复 |
| 保存配置时按下标还原令牌，可能串账号 | `config/ConfigManager.java:76-77, 99-103` | 未修复 |

## P2

- `HmclSettingsPage` 2,824 行 / 124 方法，`InstanceDetailPage` 2,330 / 114，`LaunchPage` 1,854 / 105，均无测试；
- `styles/theme.css` 11,801 行，`.hmcl-card` 定义 4 次、`.instance-card` 4 次、`.combo-box-popup` 28 处；
- `SettingsPage` 与 `HmclSettingsPage` 双写配置；
- 380 处 `catch (... ignored)`；
- 产品名四套并存（`ACL` / `Aero Craft Launcher` / `MinecraftLauncher` / `TestPackB`）；
- 版本比较把 `1.4` 与 `1.04` 判为相同（`Updater.java:133-171`）；
- 死代码：`AccountPage.java:349`、`IconLoader.java:198`。

## 指标

- 主代码 51,788 行 / 183 类；测试 1,166 行 / 22 类，密度 0.12；
- `new Thread` 103 处，`setDaemon(true)` 66 处；
- 同功能多实现 9 组（设置页、数据根、下载器、动画、脱敏、完整性、Java 选择、加载器安装、实例扫描）。
