# ACL · Aero Craft Launcher

用 Java 21 + JavaFX 写的 Minecraft: Java Edition 启动器，主要面向 Windows。

## 功能

- 实例：创建、复制、重命名、删除、整合包导入与导出
- 下载：游戏版本、加载器（Fabric / Quilt / Forge / NeoForge）、模组、整合包、资源包、光影、数据包
- 下载源：Modrinth、CurseForge（免 Key 镜像）
- 账号：微软、Mojang、离线、authlib 外置登录
- 联机：FRP 隧道、陶瓦联机（Terracotta）
- 维护：实例备份、存档备份、完整性校验、崩溃转储、日志
- 更新：启动器自更新（带镜像回退）

## 运行要求

- Windows 10 / 11
- JDK 21（游戏本身可用其它版本，启动器需要 21）

## 运行源码

```bat
git clone https://github.com/baiqingxia123/222.git
cd 222
run.bat
```

`run.bat` 等价于 `gradlew run`。首次运行需要联网下载依赖。

## 构建

```bat
build.bat
```

产物在 `build\install\MinecraftLauncher\`：

```
bin\MinecraftLauncher.bat
lib\                      应用 jar 与全部依赖
```

把整个目录拷走即可运行，不需要 Gradle。

精简运行时（jlink）：

```bat
gradlew slimImage
```

产物在 `build\slim\`，自带 JRE，对方无需安装 Java。

## 数据目录

默认在启动器同级的 `ACL-data`（便携模式），包含：

```
ACL-data\
├── acl-config.json     设置与账号
├── logs\               审计与崩溃日志
├── cache\              网络缓存
└── minecraft\          游戏目录
```

账号令牌与 CurseForge Key 在写盘前会加密；审计日志会过滤 accessToken / JWT。

上述目录与 `build\`、`dist\` 都不会提交到仓库。

## 许可证

GPL-3.0，见 [LICENSE](LICENSE)。

## 第三方

见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

其中陶瓦联机（Terracotta，AGPL-3.0）由启动器下载官方发行包、以独立进程运行并通过其 HTTP API 交互，未修改其二进制。
