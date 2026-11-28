# 加载器启动规则（实测结论）

> 2026-11 本机验证：Fabric 0.20.1、Quilt 0.30.2、Forge 26.3-66.1.9、NeoForge 26.3.0.115 均可启动。
> 修改 `ArgumentsBuilder` / `LauncherEngine` / `LoaderInstaller` 前请先读这一页，避免重蹈覆辙。

## Forge 26.x（66.x）

1. 安装：官方 installer CLI + **预取 install_profile 的库**（forgecdn / files.minecraftforge.net）。
   直接跑 installer 会访问 `maven.neoforged.net`（本机不可达）。
2. classpath **不能包含 `versions/<id>/<id>.jar`** —— Forge bootstrap 自己装配游戏本体。
3. jopt-simple 只保留 **5.0.4**（模块名 `jopt.simple`）；**6.0-alpha-3 的模块名是 `joptsimple`**，
   两者共存会报 `Module jopt.simple not found` 或 `export package joptsimple` 冲突。
4. gson 必须 **2.11+**（`com.google.gson.Strictness`）。Forge 安装器写 2.10.1，需按磁盘最高版本覆盖。
5. `net/minecraftforge/forge/<ver>/` 下的 client / shim / universal 是**不同 classifier**，
   不能被 classpath 去重合并（合并会丢 client jar → `Could not find .forge_patched_minecraft`）。
6. `LauncherEngine.patchLoaderClasspath` 的兜底补全必须遵守第 2、3 条，否则会把原版 jar
   与 6.0-alpha-3 重新加回 classpath。

## NeoForge 26.3

1. 官方 installer + forgecdn 预取库，生成
   `libraries/net/neoforged/minecraft-client-patched/<ver>/…jar`。
2. 补丁 jar 的 MANIFEST 必须含：
   - `Minecraft-Dists: client`（**不能**是 `client,server`）
   - `Minecraft-Version: <原版版本号>`
   由 `NeoForgeFixup` 自动补写（安装后 + 启动前，幂等）。
3. 版本 json 的 `libraries` 必须含 `net.neoforged:minecraft-client-patched:<ver>`。
4. `arguments.jvm` 里的 `--add-opens` 必须保留（重复 flag 不能在去重时丢弃），
   且这些参数要插在 **main class 之前**。
5. Java 版本按版本 json 的 `javaVersion` 选择：NeoForge 26.3 需要 Java 25；
   老 Forge 需要 Java 21（Java 22+ 会在 `UnionFileSystem` 的 `setAccessible` 崩）。

## 其它固定规则

- 崩溃分析：`java.lang.module.FindException` / `BootstrapLauncher` / patched jar / dev environment
  应归类为“加载器模块缺失”，不是显卡问题。
- 数据目录用 `-Dacl.home` 指向外部；`installDist` 是 Sync 任务，会删掉安装目录里的 `ACL-data`。
- classpath 去重仅对“真正存在多版本”的库生效（asm / gson / slf4j / fastutil）；
  已有回归测试 `ClasspathDedupeTest` 覆盖。
