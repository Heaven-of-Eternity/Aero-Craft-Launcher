# Aero Craft Launcher

[![Release](https://img.shields.io/github/v/release/Heaven-of-Eternity/Aero-Craft-Launcher)](https://github.com/Heaven-of-Eternity/Aero-Craft-Launcher/releases)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)

> 基于 Java 21 + JavaFX 的 Minecraft 启动器，专注实例隔离与加载器兼容，数据目录跟随程序（便携模式）。

![主界面](docs/screenshots/main.png)
![实例详情](docs/screenshots/instance.png)

## 特性

- 实例独立 `mods` / 存档 / 配置，多个版本互不干扰；
- 安装游戏版本与加载器：Fabric / Quilt / Forge / NeoForge；
- 从 Modrinth、CurseForge 双源安装模组、整合包、资源包、光影、数据包；
- 账号：微软正版、离线、皮肤站（authlib），支持更换皮肤与披风；
- 联机：FRP 隧道、陶瓦联机；
- 诊断：日志分级、导出诊断包、崩溃分析、一键修复 Java；
- 更新清单带 Ed25519 签名，包体校验 SHA-256。

## 快速开始

### 直接使用

从 [Release](https://github.com/Heaven-of-Eternity/Aero-Craft-Launcher/releases) 下载：

四个包按需选择：

| 包 | 形式 | Java 运行时 |
|---|---|---|
| `ACL-<版本>-portable.zip` | 解压即用 | 需要本机 JDK 21（体积小） |
| `ACL-<版本>-portable-with-java.zip` | 解压即用 | **已内置，无需安装 JDK** |
| `ACL-<版本>-Setup.exe` | 安装到当前用户目录 | 需要本机 JDK 21（体积小） |
| `ACL-<版本>-Setup-with-java.exe` | 安装到当前用户目录 | **已内置，无需安装 JDK** |

带 `with-java` 的包体积约 50 MB；不带的约 17 MB，但要求机器上已有 JDK 21。

数据保存在 `ACL.exe` 同级的 `ACL-data`，卸载时直接删除该目录即可。

### 从源码运行

仅从源码构建/运行时需要 JDK 21，并设置 `JAVA_HOME`；直接使用便携包或安装包不需要。

```bat
git clone https://github.com/Heaven-of-Eternity/Aero-Craft-Launcher.git
cd Aero-Craft-Launcher
gradlew run
```

Windows 下也可以直接双击 `run.bat` 运行、`build.bat` 构建。

常见问题：

- 直接使用便携包不会出现“找不到 JAVA_HOME”；只有从源码运行才需要配置 `JAVA_HOME`；
- 下载慢或 SSL 连接失败：在「设置 → 下载」切换下载源/镜像；
- 启动游戏报 Java 版本不符：在「设置 → 游戏」里为实例指定 JDK 21。

## 构建

```bat
gradlew installDist -PaclVersion=<版本>
tools\build-portable.bat <版本>
```

产物在 `build\install\` 与 `build\ACL-<版本>-portable.zip`。

## 开发

```bat
gradlew test
```

- 代码约定见 [AGENTS.md](AGENTS.md)
- 已知问题与不修理由见 [KNOWN-ISSUES.md](KNOWN-ISSUES.md)
- 目录结构见 [docs/STRUCTURE.md](docs/STRUCTURE.md)
- 发布流程见 [docs/WORKFLOW.md](docs/WORKFLOW.md)

## 已知问题

- 仅在 Windows 11 上验证；
- 部分显卡驱动下 Forge/NeoForge 早期窗口报 OpenGL 错误，启动器已自动关闭早期窗口，仍异常时请更新显卡驱动；
- Zulu JDK 25 在部分版本上启动不稳定，推荐使用 JDK 21。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。
