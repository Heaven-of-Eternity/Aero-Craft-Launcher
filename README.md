# ACL · Aero Craft Launcher

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-9C6B7A.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://adoptium.net/)
[![JavaFX](https://img.shields.io/badge/JavaFX-21-5B7C99.svg)](https://openjfx.io/)
[![Release](https://img.shields.io/github/v/release/baiqingxia123/222)](https://github.com/baiqingxia123/222/releases)
[![Platform](https://img.shields.io/badge/platform-Windows-6E6A65.svg)]()
[![Stars](https://img.shields.io/github/stars/baiqingxia123/222?style=flat)](https://github.com/baiqingxia123/222)

> 简洁、快速、可定制的 Minecraft: Java Edition 启动器。  
> 基于 Java 21 + JavaFX，支持实例管理、整合包导入导出、Modrinth / CurseForge 下载、外置登录、联机隧道与自动更新。


一个借鉴 **PCL2 / HMCL** 设计理念的 Minecraft 启动器，基于 **Java 21 + JavaFX**，分层架构。界面为悬浮岛式深色侧栏 + 奶白暖色主题。

纯 Java 桌面程序，**不打包 exe**：对方装一个 JDK 21 就能跑，源码也能直接改。

---

## 快速开始（三种方式，任选其一）

### 方式一：直接运行源码（推荐）

前置：安装 **JDK 21**，确认命令行里 `java -version` 显示 21。

```bat
:: Windows
git clone <你的仓库地址> ACL
cd ACL
run.bat
```

```bash
# Linux / macOS
git clone <你的仓库地址> ACL
cd ACL
chmod +x gradlew run.sh
./run.sh
```

`run.bat` / `run.sh` 内部就是 `gradlew run`：Gradle 会自动解析 JavaFX 与依赖并启动窗口（首次需联网）。

### 方式二：构建成免安装目录

```bat
build.bat          :: 等价于 gradlew.bat installDist
```

产物结构：

```
build\install\MinecraftLauncher\
├── bin\MinecraftLauncher.bat    ← 双击即用
└── lib\                         ← 应用 jar + 全部依赖（含 JavaFX）
```

把整个 `MinecraftLauncher` 目录拷给别人即可，对方只需 JDK 21，**不需要 Gradle、不需要联网**。

### 方式三：IDE 开发

- IntelliJ IDEA：`File → Open` 打开项目根目录（自动识别 Gradle），JDK 选 21；
- 程序入口：`com.mclauncher.LauncherApplication`；
- 直接用 IDEA Run 需要补 JavaFX 模块参数（或直接用 Gradle 面板的 `run` 任务）：
  ```
  --module-path %USERPROFILE%\.gradle\caches\modules-2\files-2.1\org.openjfx --add-modules javafx.controls
  ```

---

## 环境要求

| 项 | 要求 |
| --- | --- |
| JDK | **21+**（Zulu / Temurin / Oracle 均可） |
| 系统 | Windows / Linux / macOS |
| 磁盘 | 源码 + 依赖约 60 MB |
| 网络 | 仅首次构建需要（已配置腾讯云镜像 + Maven Central 回退） |

---


## 自动更新（GitHub Pages + Releases）

项目内置了完整的更新链路，**不需要自建服务器**：

1. 打 tag 发版：`git tag v1.0.1 && git push origin v1.0.1`
2. GitHub Actions（`.github/workflows/release.yml`）自动：
   - 构建 `ACL-1.0.1.jar` 与免安装 zip；
   - 创建 Release 并上传资产；
   - 生成 `update.json`（含 SHA-1）发布到 `gh-pages` 分支。
3. 启动器在「设置 → 更新」里填写更新源地址，例如：
   ```
   https://<用户名>.github.io/<仓库名>/update.json
   ```
   启动时自动检查；也可以在设置页点「检查更新」手动触发。

`update.json` 格式：

```json
{
  "version": "1.0.1",
  "jar": "https://github.com/你/ACL/releases/download/v1.0.1/ACL-1.0.1.jar",
  "jarsha1": "……",
  "force": false,
  "notes": "更新说明"
}
```

更新流程与 HMCL 一致：下载到 `%APPDATA%\ACL\update\` → 校验 SHA-1 →
生成脚本，等主进程退出后替换 `lib/ACL-*.jar` → 自动重启启动器。
`docs/update.json.example` 是手工维护时的模板。

国内访问慢可在「更新源」填镜像地址（如把 jar 放对象存储 / 用 ghproxy 反代），格式不变。

## 常见问题

**构建时提示找不到 JDK**
```bat
set JAVA_HOME=C:\Program Files\Zulu\zulu-21
```

**依赖下载慢**：在 `gradle.properties` 里加代理
```properties
systemProp.https.proxyHost=127.0.0.1
systemProp.https.proxyPort=7890
```

**能打包成 exe 吗**
可以（jpackage / Launch4j），但代价是体积 +40 MB、锁死单一平台、每次更新都要重打包。本项目保持「JDK + jar」形态：跨平台、更新只换 jar、多个 Java 程序共用一个 JDK。

**配置和数据在哪**
- Windows：`%APPDATA%\ACL\acl-config.json`，图标缓存 `%APPDATA%\ACL\cache`
- 游戏目录在「设置 → 实例」里指定（支持版本隔离）

---

## 功能概览

| 模块 | 能力 |
| --- | --- |
| 启动 | 实例卡片轮播、启动/停止、实时日志、崩溃原因分析、缺失前置检测与一键补齐 |
| 实例管理 | 新建/打开详情、模组启用禁用、资源包/数据包/地图列表、回收站（30 天自动清理） |
| 下载 | 游戏版本（正式/快照/全部）、整合包、模组、资源包、光影、数据包；支持 Modrinth + CurseForge 镜像 |
| 整合包 | `.mrpack` / CurseForge zip 解析、自动装对应加载器、Jar-in-Jar 依赖识别 |
| 设置 | Java 自动检测、内存自动/手动分配、JVM 参数、窗口与语言、主题（深浅色/主题色/背景图/字体/透明度） |
| 账号 | 多离线账号增删切换，正版登录预留 |

---

## 项目结构

```
ACL/
├── build.gradle / settings.gradle / gradle.properties
├── gradlew(.bat)          # Gradle Wrapper
├── run.bat / run.sh       # 一键运行
├── build.bat / build.sh   # 一键构建分发目录
└── src/main/
    ├── java/com/mclauncher/
    │   ├── LauncherApplication.java   # 入口（JavaFX Application）
    │   ├── ui/                        # 页面与组件
    │   │   ├── MainView.java          # 主框架：侧栏 + 页面栈 + 全局浮层
    │   │   ├── LaunchPage.java        # 启动页
    │   │   ├── InstancePage.java      # 实例列表
    │   │   ├── InstanceDetailPage.java# 实例详情（模组/资源包/地图/数据包/日志）
    │   │   ├── DownloadPage.java      # 下载页（6 个分类）
    │   │   ├── ModResourcePage.java   # 资源搜索列表（模组/资源包/光影/数据包/整合包）
    │   │   ├── ModVersionPage.java    # 资源版本选择与下载
    │   │   ├── DownloadCenterPage.java# 下载任务中心（卡片 + 进度）
    │   │   ├── SettingsPage.java      # 设置（游戏 / 主题）
    │   │   ├── TrashPage.java         # 回收站
    │   │   ├── GlobalOverlay.java     # 全局遮罩/抽屉
    │   │   └── ...
    │   ├── core/                      # LauncherEngine / ArgumentsBuilder / JavaDetector / ProcessManager
    │   ├── version/                   # 版本解析、继承链合并、加载器安装、LocalTrash
    │   ├── download/                  # 下载器、下载中心、Modrinth/CurseForge 客户端
    │   ├── mod/                       # 模组元数据、冲突检测、整合包导入、依赖修复
    │   ├── config/                    # 配置模型与持久化
    │   └── auth/                      # 离线/正版认证
    └── resources/
        └── styles/theme.css           # 全部界面样式（约 3.7k 行，单文件主题）
```

---

## 架构分层

```
UI (ui/)  →  LauncherEngine / Manager 门面  →  version · download · config · auth
```

- **单向依赖**：UI 只调门面，不碰进程/参数/下载细节；
- **策略模式**：`AuthService` 按账号类型分发 `OfflineAuth` / `MojangAuth`；
- **镜像层**：`ModrinthApi.rewriteCdn` / `CurseForgeClient` 统一处理 CDN 重写，UI 无感知。

---

## 版本与许可

- 版本：1.0.0
- 运行环境：Java 21 + JavaFX 21.0.4
- 依赖：Gson、Jackson Databind、TwelveMonkeys WebP

---

## 许可证

本项目以 **GNU General Public License v3.0** 发布，全文见 [LICENSE](LICENSE)。
你可以自由使用、修改、再分发，但衍生作品需以同一许可证开源，并提供源码。

## 第三方与致谢

完整的第三方组件、许可证与数据来源见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

特别说明：

- **陶瓦联机（Terracotta）**：以未修改的官方 Release 由启动器下载并在独立进程中运行，
  通过其 HTTP API 交互；界面已标注作者 burningtnt。依据其 AGPL-3.0 例外条款使用。
- **HMCL / PCL2 / BlockHelm / Axolotl**：仅作为产品形态与交互参考，未复制其源代码。
- **BMCLAPI / MCIM / MC 百科**：下载镜像与中文元数据来源。

## 数据与隐私

- 账号令牌、CurseForge Key 在写入配置前使用机器绑定的 AES-GCM 加密；
- 审计日志会对 `accessToken`、JWT、Bearer 等敏感字段脱敏；
- `ACL-data/`、`build/`、`dist/` 等运行数据不会提交到仓库（见 `.gitignore`）。
