package com.mclauncher.core;

import com.mclauncher.auth.AuthResult;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.version.VersionChain;
import com.mclauncher.version.VersionInfo;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 启动参数生成（借鉴 PCL 的启动参数模板化策略）。
 * <p>
 * 采用 <b>${xxx} 占位符模板字典</b>：所有参数行集中定义在 {@link #TEMPLATE}，
 * 构建时构造占位符值字典，一次性逐行 replaceAll 展开。
 * 新增参数只需修改字典（TEMPLATE 加一行 + VALUES 逻辑补值），无需改动拼接流程。
 */
public class ArgumentsBuilder {

    /**
     * 参数模板字典。新增启动参数在此追加模板行，并在 build() 的字典中提供占位符值。
     * 整行恰好为一个占位符的条目（如 ${jvm.defaults}）会被展开为多个参数 token。
     */
    private static final List<String> TEMPLATE = List.of(
            "-Xmx${memory.max}M",
            "-Xms${memory.min}M",
            "-Dlog4j2.formatMsgNoLookups=true",
            "${jvm.defaults}",
            "${user.jvm.args}",
            "${graphics.props}",
            "${native.props}",
            "-Djava.library.path=${natives.path}",
            "${launcher.identity}",
            "-cp",
            "${classpath}",
            "${main.class}",
            "--username", "${username}",
            "--version", "${version.id}",
            "--gameDir", "${game.dir}",
            "--assetsDir", "${assets.dir}",
            "--assetIndex", "${asset.index}",
            "--uuid", "${uuid}",
            "--accessToken", "${access.token}",
            "--userType", "${user.type}",
            "--versionType", "${version.type}"
    );

    /**
     * 生成完整启动参数（不含 java 可执行文件本身，由启动器在命令最前注入）。
     *
     * @param version        版本元数据（含继承链合并后的库列表）
     * @param config         启动器配置
     * @param auth           认证结果
     * @param gameDir        游戏根目录
     * @param javaMajor      实际使用的 Java 主版本（用于 1.2 分版本默认集；<=0 时跳过）
     */
    /**
     * version json 的 arguments.jvm：加载器（尤其 NeoForge）在这里声明
     * --add-opens / --add-exports，缺了会在 UnionFileSystem 处因
     * InaccessibleObjectException 崩溃。这里按 ${library_directory} 等占位符替换后追加。
     */
    private void appendJsonJvmArguments(List<String> args, Path gameDir, String versionId) {
        try {
            Path json = gameDir.resolve("versions").resolve(versionId).resolve(versionId + ".json");
            if (!java.nio.file.Files.isRegularFile(json)) {
                return;
            }
            var root = com.google.gson.JsonParser.parseString(
                    java.nio.file.Files.readString(json)).getAsJsonObject();
            if (!root.has("arguments") || !root.get("arguments").isJsonObject()) {
                return;
            }
            var arguments = root.getAsJsonObject("arguments");
            if (!arguments.has("jvm") || !arguments.get("jvm").isJsonArray()) {
                return;
            }
            String libDir = gameDir.resolve("libraries").toAbsolutePath().toString();
            for (var el : arguments.getAsJsonArray("jvm")) {
                if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                    continue;
                }
                String value = el.getAsString()
                        .replace("${library_directory}", libDir)
                        .replace("${classpath_separator}", java.io.File.pathSeparator)
                        .replace("${version_name}", versionId);
                if (value.contains("${") || value.contains("natives") || value.isBlank()) {
                    continue;
                }
                // 注意：`--add-opens` 这类开关会连续出现多次，去重时必须保留，
                // 否则会出现"一个开关后面跟两个值"，JVM 把第二个值当成主类。
                if (value.startsWith("-") || !args.contains(value)) {
                    args.add(value);
                }
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 现代版本（1.13+ / Forge 1.20.2+）把启动参数放在 version json 的
     * {@code arguments.game} 里，例如 Forge 的 {@code --launchTarget forgeclient}。
     * 模板无法表达这些由加载器自己生成的内容，这里统一追加进游戏参数。
     */
    private void appendJsonGameArguments(List<String> args, Path gameDir, String versionId) {
        try {
            Path json = gameDir.resolve("versions").resolve(versionId).resolve(versionId + ".json");
            if (!java.nio.file.Files.isRegularFile(json)) {
                return;
            }
            var root = com.google.gson.JsonParser.parseString(
                    java.nio.file.Files.readString(json)).getAsJsonObject();
            if (!root.has("arguments") || !root.get("arguments").isJsonObject()) {
                return;
            }
            var arguments = root.getAsJsonObject("arguments");
            if (!arguments.has("game") || !arguments.get("game").isJsonArray()) {
                return;
            }
            for (var el : arguments.getAsJsonArray("game")) {
                // 只处理纯字符串；带 ${...} 的占位符由模板负责，避免重复替换
                if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                    String value = el.getAsString();
                    if (!value.contains("${")) {
                        args.add(value);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public List<String> build(VersionInfo version, LauncherConfig config,
                              AuthResult auth, Path gameDir, int javaMajor) {
        return build(version, config, auth, gameDir, gameDir, javaMajor);
    }

    /**
     * @param gameDir     游戏根目录（libraries / assets / versions 都从这里找）
     * @param instanceDir 实际作为 --gameDir 的目录（版本隔离时是 versions/&lt;id&gt;）
     */
    public List<String> build(VersionInfo version, LauncherConfig config,
                              AuthResult auth, Path gameDir, Path instanceDir, int javaMajor) {
        // 占位符值字典（多值占位符用 List 承载，单值用字符串）
        Map<String, List<String>> dict = new LinkedHashMap<>();
        dict.put("memory.max", one(config.getMaxMemory() + ""));
        dict.put("memory.min", one(config.getMinMemory() + ""));

        // 1.2 JVM 默认集：Log4Shell 防护已内联到模板，此处追加分版本参数
        // 「添加默认的 JVM 参数」：关闭后不注入内置默认集
        List<String> defaults = new ArrayList<>();
        if (config.isAddDefaultJvmArgs() && javaMajor > 0) {
            defaults.addAll(JvmDefaults.byJavaVersion(javaMajor));
        }
        // 「自动添加 JVM 虚拟机优化参数」：附加 G1 调优参数
        if (config.isAddOptimizedJvmArgs() && javaMajor >= 17) {
            defaults.addAll(List.of(
                    "-XX:+UnlockExperimentalVMOptions",
                    "-XX:+UseG1GC",
                    "-XX:G1NewSizePercent=20",
                    "-XX:G1ReservePercent=20",
                    "-XX:MaxGCPauseMillis=50",
                    "-XX:G1HeapRegionSize=32M"));
        }
        dict.put("jvm.defaults", defaults);

        // 用户自定义 JVM 参数（默认含 G1GC 优化参数）
        // 用户自定义 JVM 参数：旧字段 + 「Java 虚拟机参数」合并
        List<String> userJvm = new ArrayList<>();
        for (String raw : new String[]{config.getJvmArgs(), config.getExtraJvmArgs()}) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            for (String arg : raw.trim().split("\\s+")) {
                if (!arg.isBlank()) {
                    userJvm.add(arg);
                }
            }
        }

        // FML（Forge/NeoForge）的早期加载窗口依赖 OpenGL，在部分显卡/远程桌面下
        // 会报 "GlProgram: Missing uniform" 直接退出；关掉早期窗口即可绕过。
        String versionIdLower = version.getId().toLowerCase(java.util.Locale.ROOT);
        if (versionIdLower.contains("forge")) {
            userJvm.add("-Dfml.earlyprogresswindow=false");
            userJvm.add("-Dfml.ignoreInvalidMinecraftCertificates=true");
        }
        dict.put("user.jvm.args", userJvm);

        Path natives = gameDir.resolve("versions")
                .resolve(version.getId()).resolve("natives");
        try {
            Files.createDirectories(natives);
        } catch (Exception ignored) {
        }
        dict.put("natives.path", one(natives.toAbsolutePath().toString()));
        // 「允许启动器修改游戏」：决定是否向游戏声明启动器标识（HMCL 语义：关闭则完全不动游戏）
        // 图形设置：传给游戏的 JVM 属性（默认值不注入，避免影响原版行为）
        List<String> graphics = new ArrayList<>();
        String api = config.getGraphicsApi();
        if (api != null && !"default".equals(api) && !api.isBlank()) {
            graphics.add("-Dminecraft.graphics.api=" + api);
        }
        if (config.getOpenGlRenderer() != null && !config.getOpenGlRenderer().isBlank()
                && !"default".equals(config.getOpenGlRenderer())) {
            graphics.add("-Dminecraft.opengl.renderer=" + config.getOpenGlRenderer());
        }
        if (config.getVulkanRenderer() != null && !config.getVulkanRenderer().isBlank()
                && !"default".equals(config.getVulkanRenderer())) {
            graphics.add("-Dminecraft.vulkan.renderer=" + config.getVulkanRenderer());
        }
        dict.put("graphics.props", graphics);

        // 「输出调试日志」：让 Log4j2 输出调试级日志
        if (config.isOutputDebugLog()) {
            graphics.add("-Dlog4j2.debug=true");
        }

        // 本地库开关透传：系统 GLFW / OpenAL（主要在 Linux/FreeBSD 上生效）
        List<String> nativeProps = new ArrayList<>();
        if (config.isUseSystemGlfw()) {
            nativeProps.add("-Dorg.lwjgl.glfw.libname=glfw");
            nativeProps.add("-Dacl.systemGlfw=true");
        }
        if (config.isUseSystemOpenal()) {
            nativeProps.add("-Dorg.lwjgl.openal.libname=openal");
            nativeProps.add("-Dacl.systemOpenal=true");
        }
        dict.put("native.props", nativeProps);

        dict.put("launcher.identity", config.isAllowGamePatches()
                ? List.of("-Dminecraft.launcher.brand=marvis-launcher",
                          "-Dminecraft.launcher.version=1.0.0")
                : List.of());
        dict.put("classpath", one(buildClassPath(version, gameDir, config)));
        dict.put("main.class", one(version.getMainClass()));
        dict.put("username", one(auth.username()));
        dict.put("version.id", one(version.getId()));
        dict.put("game.dir", one(instanceDir.toAbsolutePath().toString()));
        dict.put("assets.dir", one(gameDir.resolve("assets").toAbsolutePath().toString()));
        dict.put("asset.index", one(version.getAssetIndex()));
        dict.put("uuid", one(auth.uuid()));
        dict.put("access.token", one(auth.accessToken()));
        dict.put("user.type", one(auth.userType()));
        dict.put("version.type", one(version.getType()));

        // 一次性模板展开
        List<String> args = new ArrayList<>();
        for (String template : TEMPLATE) {
            String key = singlePlaceholderKey(template);
            if (key != null) {
                List<String> values = dict.get(key);
                if (values != null) {
                    args.addAll(values);
                }
            } else {
                args.add(replaceAll(template, dict));
            }
        }
        // 快速进入：server:<地址> 走多人模式，其余按存档名走单人
        String quickPlay = config.getQuickPlayTarget();
        if (quickPlay != null && !quickPlay.isBlank()) {
            if (quickPlay.startsWith("server:")) {
                String address = quickPlay.substring("server:".length()).trim();
                if (!address.isBlank()) {
                    args.add("--quickPlayMultiplayer");
                    args.add(address);
                }
            } else {
                // 实例隔离：只有该实例的 saves/ 下确实存在这个世界时才快速进入，否则游戏会报
                // "无法找到具有指定标识符的世界"
                Path world = gameDir.resolve("versions").resolve(version.getId())
                        .resolve("saves").resolve(quickPlay);
                if (Files.isDirectory(world)) {
                    args.add("--quickPlaySingleplayer");
                    args.add(quickPlay);
                } else {
                    com.mclauncher.AuditLog.write("launch",
                            "skip quickPlay（实例里没有世界）: " + quickPlay);
                }
            }
        }
        // NeoForge：patched 客户端 jar 必须放进模块路径（-p），否则 FML 会认为缺 jar
        String vidLower2 = version.getId().toLowerCase(java.util.Locale.ROOT);
        if (vidLower2.contains("neoforge")) {
            String nfVersion = version.getId().substring("neoforge-".length());
            Path patched = gameDir.resolve("libraries").resolve("net/neoforged/minecraft-client-patched")
                    .resolve(nfVersion).resolve("minecraft-client-patched-" + nfVersion + ".jar");
            // 不再注入 -p：把 patched jar 放到 versions/<id>/<id>.jar，
            // 由模块系统按 "minecraft" 模块识别（官方启动器同款布局）
            if (Files.isRegularFile(patched)) {
                com.mclauncher.AuditLog.write("neoforge", "patched jar present: " + patched);
            }
        }
        String vidForge = version.getId().toLowerCase(java.util.Locale.ROOT);
        if (vidForge.contains("forge")) {
            Path jopt5 = gameDir.resolve("libraries")
                    .resolve("net/sf/jopt-simple/jopt-simple/5.0.4/jopt-simple-5.0.4.jar");
            if (Files.isRegularFile(jopt5)) {
                int pIdx = args.indexOf("-p");
                if (pIdx >= 0 && pIdx + 1 < args.size()) {
                    args.set(pIdx + 1, args.get(pIdx + 1) + File.pathSeparator
                            + jopt5.toAbsolutePath());
                } else {
                    args.add(0, "-p");
                    args.add(1, jopt5.toAbsolutePath().toString());
                }
            }
        }
        List<String> extraJvm = new ArrayList<>();
        appendJsonJvmArguments(extraJvm, gameDir, version.getId());
        if (!extraJvm.isEmpty()) {
            int mainIdx = args.indexOf(version.getMainClass());
            if (mainIdx > 0) {
                args.addAll(mainIdx, extraJvm);
            } else {
                args.addAll(0, extraJvm);
            }
        }
        appendJsonGameArguments(args, gameDir, version.getId());
        return args;
    }

    /**
     * 拼接 classpath（借鉴 PCL：OptiFine 固定倒数第二位，Minecraft 主 jar 倒数第一）。
     * 库条目来自版本元数据（已含 inheritsFrom 继承链合并与 rules 过滤）。
     */
    private String buildClassPath(VersionInfo version, Path gameDir,
                                  LauncherConfig config) {
        List<String> regular = new ArrayList<>();
        String optifine = null;
        // 「使用自定义本地库」：库目录可指向别处（例如共享的 .minecraft/libraries）
        Path libsRoot = gameDir.resolve("libraries");
        if (config.isUseCustomLibDir() && !config.getCustomLibDir().isBlank()) {
            Path custom = Path.of(config.getCustomLibDir());
            if (Files.isDirectory(custom)) {
                libsRoot = custom;
            }
        }
        for (VersionChain.LibraryInfo lib : version.getLibraries()) {
            if (!lib.allowed() || lib.path().isBlank()) {
                continue;
            }
            Path jar = libsRoot.resolve(lib.path());
            if (!Files.isRegularFile(jar)) {
                continue;
            }
            // NeoForge：原版客户端 jar 通过模块系统加载（module "minecraft"），
            // 若再塞进 classpath 会出现
            // "Module minecraft contains package …, module _1._21._8 exports …"
            if (version.getId().toLowerCase(java.util.Locale.ROOT).contains("neoforge")
                    && jar.toString().contains("versions")) {
                continue;
            }
            // patched 客户端 jar 必须作为模块（module "minecraft"）加载，
            // 放进 classpath 会让 FML 误判成 dev 环境
            if (lib.name().toLowerCase(java.util.Locale.ROOT).contains("minecraft-client-patched")) {
                continue;
            }
            // Forge 26.x 的 bootstrap 需要模块 jopt.simple：
            // jopt-simple 6.0-alpha-3 的模块名是 joptsimple，必须换成 5.0.4
            if (version.getId().toLowerCase(java.util.Locale.ROOT).contains("forge")
                    && jar.toString().contains("jopt-simple") && jar.toString().contains("6.0-alpha-3")) {
                Path jopt5 = libsRoot.resolve(
                        "net/sf/jopt-simple/jopt-simple/5.0.4/jopt-simple-5.0.4.jar");
                if (Files.isRegularFile(jopt5)) {
                    regular.add(jopt5.toAbsolutePath().toString());
                }
                continue;
            }
            String abs = jar.toAbsolutePath().toString();
            if (lib.name().toLowerCase().contains("optifine")) {
                optifine = abs;
            } else {
                regular.add(abs);
            }
        }
        // NeoForge 兜底：version.json 与 install_profile.json 是两份清单，
        // 漏掉 net.neoforged:neoforge:<ver>:universal 会让 FML 报
        // "Your NeoForge installation is corrupted"。这里自愈补进 classpath。
        String vid = version.getId();
        if (vid.toLowerCase(java.util.Locale.ROOT).startsWith("neoforge-")) {
            String nfVer = vid.substring("neoforge-".length());
            Path universal = libsRoot.resolve("net/neoforged/neoforge")
                    .resolve(nfVer).resolve("neoforge-" + nfVer + "-universal.jar");
            if (Files.isRegularFile(universal)) {
                String abs = universal.toAbsolutePath().toString();
                if (!regular.contains(abs)) {
                    regular.add(abs);
                }
            }
        }
        Path clientJar = gameDir.resolve("versions")
                .resolve(version.getId())
                .resolve(version.getId() + ".jar");
        if (Files.isRegularFile(clientJar)) {
            regular.add(clientJar.toAbsolutePath().toString());
        }
        // 关键依赖统一取磁盘最高版本：安装器写进 json 的版本往往偏旧
        // （Forge 26.3 写 gson 2.10.1，而游戏需要 2.11+ 才有 Strictness 类）
        // 只在 Forge/NeoForge 上升级关键库；Fabric 必须用加载器指定的 ASM，
        // 否则 Mixin 遇到大方法会抛 ASM LimitExceededException（Xaero 地图等）
        boolean forgeLike = version.getId().toLowerCase(java.util.Locale.ROOT).contains("forge");
        if (forgeLike) {
            upgradeCriticalLibraries(regular, libsRoot);
        }
        // 旧的 gson 专用逻辑保留作兜底（若无更高版本）
        if (version.getId().toLowerCase(java.util.Locale.ROOT).contains("forge")) {
            Path gsonDir = libsRoot.resolve("com/google/code/gson/gson");
            if (Files.isDirectory(gsonDir)) {
                Path newest = null;
                try (var stream = Files.list(gsonDir)) {
                    for (Path verDir : stream.toList()) {
                        Path jar = verDir.resolve("gson-" + verDir.getFileName() + ".jar");
                        if (!Files.isRegularFile(jar)) {
                            continue;
                        }
                        if (newest == null) {
                            newest = jar;
                        } else {
                            String a = verDir.getFileName().toString();
                            String b = newest.getParent().getFileName().toString();
                            if (compareVersion(a, b) > 0) {
                                newest = jar;
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
                if (newest != null) {
                    String abs = newest.toAbsolutePath().toString();
                    regular.removeIf(p2 -> p2.contains("gson"));
                    regular.add(abs);
                }
            }
        }
        // Forge：jopt-simple 只能留 5.0.4（模块名 jopt.simple）；
        // 6.0-alpha-3 的模块名是 joptsimple，两者共存会导致
        // "Modules jopt.simple and joptsimple export package ..."
        if (version.getId().toLowerCase(java.util.Locale.ROOT).contains("forge")) {
            regular.removeIf(p2 -> p2.contains("jopt-simple") && p2.contains("6.0-alpha-3"));
        }
        // Forge / NeoForge（Modern）：classpath 里不能出现 versions/ 下的原版 jar，
        // 它们自带 patched client jar，重复会导致 FML 报 "patched Minecraft jar is missing"
        if (version.getId().toLowerCase(java.util.Locale.ROOT).contains("forge")) {
            regular.removeIf(p -> p.contains("versions" + File.separator));
        }
        if (optifine != null) {
            // 倒数第二位：插在 client jar 之前；无普通库时直接追加
            if (regular.isEmpty()) {
                regular.add(optifine);
            } else {
                regular.add(regular.size() - 1, optifine);
            }
        }
        return String.join(File.pathSeparator, regular);
    }

    /** 关键库取磁盘最高版本，避免安装器 json 里的旧版本覆盖游戏所需版本 */
    private static void upgradeCriticalLibraries(List<String> regular, Path libsRoot) {
        String[] artifacts = {
                "com/google/code/gson/gson",
                "org/ow2/asm/asm",
                "org/ow2/asm/asm-tree",
                "org/ow2/asm/asm-commons",
                "org/ow2/asm/asm-util",
                "org/ow2/asm/asm-analysis",
                "org/slf4j/slf4j-api",
                "it/unimi/dsi/fastutil"
        };
        for (String rel : artifacts) {
            Path dir = libsRoot.resolve(rel);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            String artifact = rel.substring(rel.lastIndexOf('/') + 1);
            Path newest = null;
            try (var stream = Files.list(dir)) {
                for (Path verDir : stream.toList()) {
                    if (!Files.isDirectory(verDir)) {
                        continue;
                    }
                    String ver = verDir.getFileName().toString();
                    Path jar = verDir.resolve(artifact + "-" + ver + ".jar");
                    if (!Files.isRegularFile(jar)) {
                        continue;
                    }
                    if (newest == null
                            || compareVersion(ver, newest.getParent().getFileName().toString()) > 0) {
                        newest = jar;
                    }
                }
            } catch (Exception ignored) {
            }
            if (newest == null) {
                continue;
            }
            String abs = newest.toAbsolutePath().toString();
            // 必须按完整路径段匹配，否则 "asm" 会误删 "asm-tree/asm-commons"
            String needle = "/" + rel + "/";
            boolean had = regular.removeIf(p2 -> p2.replace(java.io.File.separatorChar, '/').contains(needle));
            if (had) {
                regular.add(abs);
            }
        }
    }

    /** 同一 artifact 只保留最高版本，避免 asm/gson 等重复类冲突 */
    public static String dedupeClasspath(String cp) {
        if (cp == null || cp.isBlank()) {
            return cp;
        }
        String sep = java.io.File.pathSeparator;
        java.util.Map<String, String> best = new java.util.LinkedHashMap<>();
        java.util.Map<String, String> bestVer = new java.util.HashMap<>();
        for (String entry : cp.split(java.util.regex.Pattern.quote(sep))) {
            if (entry.isBlank()) {
                continue;
            }
            java.nio.file.Path path = java.nio.file.Path.of(entry);
            java.nio.file.Path parent = path.getParent();
            if (parent == null || parent.getParent() == null) {
                best.putIfAbsent(entry, entry);
                continue;
            }
            String key = parent.getParent().toString().replace(java.io.File.separatorChar, '/');
            // 只对"同一 artifact 多版本"的库去重；Forge/NeoForge 的同一版本目录里
            // 有 client/shim/universal 多个 jar，不能当成重复项合并
            boolean dedupeTarget = key.contains("/org/ow2/asm/")
                    || key.endsWith("/com/google/code/gson/gson")
                    || key.endsWith("/org/slf4j/slf4j-api")
                    || key.endsWith("/it/unimi/dsi/fastutil");
            if (!dedupeTarget) {
                best.put(entry, entry);
                continue;
            }
            String ver = parent.getFileName().toString();
            String prev = bestVer.get(key);
            if (prev == null || compareVersion(ver, prev) > 0) {
                bestVer.put(key, ver);
                best.put(key, entry);
            }
        }
        return String.join(sep, best.values());
    }

    private static int compareVersion(String a, String b) {
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length && !pa[i].isBlank() ? Integer.parseInt(pa[i]) : 0;
            int y = i < pb.length && !pb[i].isBlank() ? Integer.parseInt(pb[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    /** 若模板行恰好是一个完整占位符（如 ${jvm.defaults}），返回其 key；否则 null */
    private static String singlePlaceholderKey(String template) {
        if (template.startsWith("${") && template.endsWith("}")
                && template.indexOf('}') == template.length() - 1) {
            return template.substring(2, template.length() - 1);
        }
        return null;
    }

    /** 字符串级一次替换：对每个 ${key} 用字典单值替换 */
    private static String replaceAll(String template, Map<String, List<String>> dict) {
        String result = template;
        for (Map.Entry<String, List<String>> e : dict.entrySet()) {
            String placeholder = "${" + e.getKey() + "}";
            if (result.contains(placeholder) && !e.getValue().isEmpty()) {
                result = result.replace(placeholder, e.getValue().get(0));
            }
        }
        return result;
    }

    private static List<String> one(String value) {
        return List.of(value);
    }
}
