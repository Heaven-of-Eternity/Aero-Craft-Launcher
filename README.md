# ACL

一个自己写着用的 Minecraft 启动器，Java 21 + JavaFX，只在 Windows 上验证过。

写它主要是想按自己的习惯组织界面：左边切换页面，实例、下载、联机各管各的，不去弹一堆向导。功能上参考了 HMCL 和 PCL 的用法，界面是另外做的。

目前能做的事：

- 装游戏版本和加载器（Fabric / Quilt / Forge / NeoForge）
- 从 Modrinth、CurseForge 装模组、整合包、资源包、光影、数据包
- 导入导出整合包，备份实例和单个存档
- 微软账号、离线账号、皮肤站（authlib）登录
- 开 FRP 隧道，或者用陶瓦联机

## 运行

需要 JDK 21。

```bat
git clone https://github.com/baiqingxia123/222.git
cd 222
gradlew run
```

第一次要联网下依赖。

打包成目录：

```bat
build.bat
```

产物在 `build\install\MinecraftLauncher\`，拷走就能用，不需要 Gradle。

想要自带 Java 的版本：

```bat
gradlew slimImage
```

在 `build\slim\`。

## 数据

默认放在启动器旁边的 `ACL-data`，里面是配置、日志、缓存和 `minecraft` 游戏目录。账号令牌和 CurseForge Key 写盘前会加密，日志里的 token 会被替换成 `***`。

不想用便携目录，可以用 `-Dacl.home=路径` 指定。

## 已知问题

- 只在 Windows 11 上试过，其它系统没验证；
- GitHub 的下载地址在部分网络下会断，更新和下载可能要重试；
- 界面还有不少地方没打磨，遇到难看的直接提。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。

用到的第三方项目、数据和陶瓦联机的许可说明在 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
