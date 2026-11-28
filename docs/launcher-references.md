# 参考过的启动器（ACL 借鉴清单）

> 记录时间：2026-11-28。以后做功能对照时先看这里，避免重复研究。

## 1. HMCL（真读过源码）

- 仓库：https://github.com/HMCL-dev/HMCL （Java / JavaFX，GPL）
- 读过的文件：
  - `HMCL/src/main/java/org/jackhuang/hmcl/ui/export/ModpackFileSelectionPage.java`
    - 导出用整目录 CheckBoxTree；隐藏 `.DS_Store`、`Thumbs.db`、`._*`、`natives*`、实例自身 `<id>.json/.jar`（ModAdviser）。
  - `HMCLCore/src/main/java/org/jackhuang/hmcl/modpack/ModpackExportInfo.java`
    - 元信息：whitelist、name/author/version/description/url、forceUpdate、packWithLauncher、minMemory、supportedJavaVersions、launchArguments/javaArguments、authlibInjectorServer。
- 整合包格式：`mcbbs.packmeta`、`modrinth.index.json`、`mmc-pack.json`、`server.json`、`manifest.json`（CurseForge）。
- CurseForge Key 优先级：`-Dhmcl.curseforge.apikey` → jar 内 `META-INF/hmcl.curseforge.properties` → 旧配置 → 空（走镜像）。

ACL 已借鉴：导出文件树与隐藏规则、导出元信息（部分）、Key 优先级、四种整合包格式。

## 2. BlockHelm-Launcher（C#/WPF，314★）

- 仓库：https://github.com/zqq-699/BlockHelm-Launcher
- 观察到的东西：
  - authlib-injector 外置登录（`AuthlibInjectorServerDropParser`）
  - 皮肤管理（`SkinManagerDialogView` / `SkinModelDialogView`）
  - 实例级并发冲突（`GameInstanceMutationConflictException`）
  - 禁止分发文件的手动下载清单（`DownloadModpackManualDownloadsDialogView`）
  - 本地整合包导入对话框（`DownloadLocalImportDialogView`）
  - 自更新服务、下载并发/限速状态、浮动消息、诊断、Minecraft 目录切换

ACL 已借鉴：暂无（外置登录/皮肤 ACL 已另有实现，见下）；待借鉴：实例锁、导入流程、目录切换 UI。

## 3. Axolotl（美西螈启动器，Rust + Tauri，911★）

- 仓库：https://github.com/Axolotl-Launcher/Axolotl （基于 Modrinth App，GPL-3.0）
- 结构：`packages/{api-client, content-management, daedalus, launcher-mcp, launcher-observability, server, ui}`
- 特点：统一内容管理模型、i18n、跨平台（Win/macOS/Linux）、启动器 MCP 工具 + 可观测性、设计系统契约文档。

ACL 待借鉴：内容管理统一模型、i18n、跨平台打包、MCP/可观测性。

## 4. MultiMC / Prism（仅格式层面）

- `mmc-pack.json` 组件模型、`instance.cfg`、`.minecraft/` 布局。
- 待借鉴：组件模型、实例锁、实例校验/修复。

## 5. PCL2（闭源，仅行为层面）

- 多清单兼容（一个包放多份 manifest，任何启动器都能认）
- 整合包导入向导、Java 管理。

## ACL 现状核对（2026-11-28）

已存在，不要再说“没有”：

- 外置登录：`AccountManager.addAuthlib` + `LauncherEngine` 下载 authlib-injector.jar 并注入 `-javaagent`；另有微软 / Mojang / 离线登录。
- 皮肤：`auth/SkinUploader`、`LittleSkinService`、`SkinPreview2D`。
- 整合包导入：`mod/ModpackImporter` 支持 `.mrpack`、CurseForge `manifest.json`、普通 mods zip；入口 `ModpackDropZone`（实例页/启动页拖入）。
- 整合包导出：mcbbs / curseforge / modrinth / multimc / server；curseforge 选项同时写 `mcbbs.packmeta`。
- 联机：`ui/TunnelPage`（frpc 隧道：创建/编辑/日志）+ Terracotta（`net/TerracottaManager`）。
- 完整性：`version/IntegrityCheck.verify` 启动时校验、安装后 `record`。
- 下载：多线程 + Range 回退、断点续传（.part + meta）、限速、源偏好（官方/镜像）、托盘通知、历史（含图标）、诊断包、日志轮转、网络测速。
- 其他：单实例锁、自更新 check/download/markPending + 启动 applyPending（已用本地 manifest 验证）、slimImage（jlink，约 63–66MB）。

明确缺失（截至 2026-11-28）：

1. 整合包导入不支持 mcbbs / MultiMC / server.json（导出支持，导入不支持，不对称）
2. 无 i18n
3. 无 Java 自动下载/管理
4. 无服务端部署
5. 无云同步
6. 无 DPAPI 级凭据保护（TokenCipher 为机器绑定 AES-GCM，仅混淆级）
7. 无实例级锁 / 并发修改检测（只有启动器级 SingleInstance）
8. 无 MCP / 可观测性
9. 跨平台未打包（slim 仅 Windows bat）
10. 导出元信息缺：url、minMemory、supportedJavaVersions、launchArguments、javaArguments、authlib 服务器
