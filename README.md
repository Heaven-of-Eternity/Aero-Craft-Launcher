# ACL

Minecraft Java 版启动器，Java 21 + JavaFX，主要面向 Windows。

## 功能

- 安装游戏版本与加载器（Fabric / Quilt / Forge / NeoForge）；
- 从 Modrinth、CurseForge 安装模组、整合包、资源包、光影、数据包；
- 实例管理：独立 `mods` / 存档 / 配置，导入导出整合包，实例与存档备份；
- 账号：微软正版、离线、皮肤站（authlib），支持更换皮肤与披风；
- 联机：FRP 隧道、陶瓦联机；
- 诊断：日志分级、导出诊断包、崩溃分析、一键修复 Java。

## 运行

需要 JDK 21，并设置 `JAVA_HOME`。

```bat
gradlew run
```

## 构建

可运行目录：

```bat
gradlew installDist -PaclVersion=1.4.x
```

产物在 `build\install\MinecraftLauncher\`，整个目录拷走即可运行。

便携包（自动编译 `ACL.exe` 并打包）：

```bat
tools\build-portable.bat 1.4.x
```

输出 `build\ACL-1.4.x-portable.zip`。

安装器由 CI 在推送 `v*` tag 时构建，见 [docs/WORKFLOW.md](docs/WORKFLOW.md)。

## 目录

结构说明见 [docs/STRUCTURE.md](docs/STRUCTURE.md)，已知代码问题见 [docs/REVIEW.md](docs/REVIEW.md)。

## 数据

默认放在启动器旁边的 `ACL-data`，包含配置、日志、缓存和 `minecraft` 游戏目录。账号令牌与 CurseForge Key 落盘前加密，日志中的 token 会被替换为 `***`。

可用 `-Dacl.home=路径` 指定其它位置。

## 已知问题

- 仅在 Windows 11 上验证；
- GitHub 下载地址在部分网络下不稳定，更新与下载可能失败重试；
- 界面仍在打磨，遇到问题欢迎提 issue。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。第三方项目与数据说明见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
