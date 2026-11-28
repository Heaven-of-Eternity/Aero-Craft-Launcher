# 加载器启动规则

改 `ArgumentsBuilder`、`LauncherEngine`、`LoaderInstaller` 前先看这一页。
验证范围：Fabric 0.20.1、Quilt 0.30.2、Forge 26.3 / 66.1.9、NeoForge 26.3.0.115。

## Forge 26.x

1. 用官方 installer CLI，并预取 `install_profile` 里的库（forgecdn / files.minecraftforge.net）。直接运行 installer 会访问 `maven.neoforged.net`，部分网络环境不可达。
2. classpath 不能包含 `versions/<id>/<id>.jar`，Forge bootstrap 会自行装配游戏本体。
3. jopt-simple 只保留 5.0.4（模块名 `jopt.simple`）。6.0-alpha-3 的模块名是 `joptsimple`，共存会冲突。
4. gson 需要 2.11+（`com.google.gson.Strictness`）。安装器写入的 2.10.1 需要按磁盘最高版本替换。
5. `net/minecraftforge/forge/<ver>/` 下 client、shim、universal 是不同 classifier，classpath 去重不能合并它们。
6. `patchLoaderClasspath` 兜底补全时也要遵守第 2、3 条。

## NeoForge 26.3

1. 官方 installer + forgecdn 预取库，生成 `libraries/net/neoforged/minecraft-client-patched/<ver>/…jar`。
2. 补丁 jar 的 MANIFEST 需包含 `Minecraft-Dists: client` 与 `Minecraft-Version: <原版版本号>`，由 `NeoForgeFixup` 补写。
3. 版本 json 的 `libraries` 需包含 `net.neoforged:minecraft-client-patched:<ver>`。
4. `arguments.jvm` 里的 `--add-opens` 不能丢，且要放在 main class 之前。
5. Java 版本按版本 json 的 `javaVersion` 选择：NeoForge 26.3 用 Java 25，老 Forge 用 Java 21。

## 其它

- `java.lang.module.FindException`、`BootstrapLauncher`、patched jar 相关问题归入“加载器模块缺失”，不是显卡问题。
- `installDist` 是 Sync 任务，会清掉安装目录里的 `ACL-data`，运行时用 `-Dacl.home` 指向外部目录。
- classpath 去重只对确实存在多版本的库生效（asm / gson / slf4j / fastutil），有 `ClasspathDedupeTest` 覆盖。
