package com.mclauncher.core;

import com.mclauncher.AppInfo;
import com.mclauncher.auth.AuthResult;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.crash.CrashAnalyzer;
import com.mclauncher.version.VersionInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 核心启动引擎：串联 认证 -> 窗口设置 -> 参数生成 -> 进程管理。
 * UI 层只与本类交互，不接触底层细节。
 */
public class LauncherEngine {

    private final ArgumentsBuilder argumentsBuilder;
    private final ProcessManager processManager = new ProcessManager();

    /** 崩溃回调：退出码非 0 时把分析结果与日志尾部交给 UI（弹窗 + 导出） */
    public interface CrashHandler {
        void onCrash(int exitCode, com.mclauncher.crash.CrashAnalyzer.CrashAnalysis analysis,
                     java.util.List<String> tail);
    }

    private volatile CrashHandler crashHandler;

    public void setCrashHandler(CrashHandler handler) {
        this.crashHandler = handler;
    }

    public LauncherEngine(ArgumentsBuilder argumentsBuilder) {
        this.argumentsBuilder = argumentsBuilder;
    }

    /** 把游戏输出同时写到文件，便于崩溃后离线排查 */
    private static synchronized void appendLaunchLog(String line) {
        try {
            java.nio.file.Path f = com.mclauncher.AppHome.home()
                    .resolve("game-launch.log");
            java.nio.file.Files.writeString(f, line + System.lineSeparator(),
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    public ProcessManager getProcessManager() {
        return processManager;
    }

    /**
     * 启动游戏（异步返回，进程在后台运行）。
     *
     * @param auth 由 UI 层根据当前账号生成的认证结果
     * @throws IllegalArgumentException 前置校验失败（版本缺失、客户端 jar 缺失等）
     */
    /**
     * 兜底：mainClass 指向 Fabric/Forge 时，确保对应加载器 jar 一定在 -cp 里。
     * 整合包实例的 json 有时只写库坐标而 classpath 构建漏掉（表现为 ClassNotFoundException KnotClient）。
     */
    private static void patchLoaderClasspath(List<String> params, Path gameDir, String versionId,
                                             String mainClass, Path clientJar) {
        if (params == null || mainClass == null) {
            return;
        }
        int cpIndex = params.indexOf("-cp");
        if (cpIndex < 0 || cpIndex + 1 >= params.size()) {
            return;
        }
        String cp = params.get(cpIndex + 1);
        StringBuilder extra = new StringBuilder();
        if (mainClass.startsWith("net.fabricmc.") && !cp.contains("fabric-loader")) {
            Path loader = newestJar(gameDir.resolve("libraries/net/fabricmc/fabric-loader"));
            if (loader != null) {
                extra.append(';').append(loader);
            }
        }
        // 直接读实例 json 的 libraries，把缺失的 jar 补进 classpath（实例自带的 asm/mixin 等）
        Path versionJson = gameDir.resolve("versions").resolve(versionId)
                .resolve(versionId + ".json");
        if (Files.isRegularFile(versionJson)) {
            try {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(versionJson)).getAsJsonObject();
                if (root.has("libraries")) {
                    for (var el : root.getAsJsonArray("libraries")) {
                        String name = el.getAsJsonObject().has("name")
                                ? el.getAsJsonObject().get("name").getAsString() : "";
                        String rel = mavenPathFromName(name);
                        if (rel.isEmpty()) {
                            continue;
                        }
                        // Forge 26.x：6.0-alpha-3 的模块名是 joptsimple，会与 jopt.simple 冲突
                        boolean forge = versionId.toLowerCase(java.util.Locale.ROOT).contains("forge");
                        if (forge && rel.contains("jopt-simple/6.0-alpha-3")) {
                            continue;
                        }
                        Path jar = gameDir.resolve("libraries").resolve(rel);
                        if (Files.isRegularFile(jar) && !cp.contains(jar.toString())) {
                            extra.append(';').append(jar);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        // 客户端 jar（原版/父版本）：Fabric 需要；但 Forge 26.x 的 bootstrap 自己装配
        // 游戏 jar，再塞原版 jar 会引起模块/包冲突，必须跳过。
        boolean forgeInstance = versionId.toLowerCase(java.util.Locale.ROOT).contains("forge");
        if (!forgeInstance && clientJar != null && Files.isRegularFile(clientJar)
                && !cp.contains(clientJar.toString())) {
            extra.append(';').append(clientJar);
        }
        if (!extra.isEmpty()) {
            params.set(cpIndex + 1, ArgumentsBuilder.dedupeClasspath(cp + extra));
        }
    }

    /** group:artifact:version[:classifier] → maven 相对路径 */
    private static String mavenPathFromName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String n = name;
        String ext = "jar";
        int at = n.indexOf('@');
        if (at > 0) {
            ext = n.substring(at + 1);
            n = n.substring(0, at);
        }
        String[] parts = n.split(":");
        if (parts.length < 3) {
            return "";
        }
        String group = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length > 3 ? "-" + parts[3] : "";
        return group + "/" + artifact + "/" + version + "/" + artifact + "-" + version
                + classifier + "." + ext;
    }

    /** 在 group/artifact/version/ 下找最新的 jar */
    private static Path newestJar(Path artifactDir) {
        if (!Files.isDirectory(artifactDir)) {
            return null;
        }
        try (var versions = Files.list(artifactDir)) {
            return versions.filter(Files::isDirectory)
                    .sorted(java.util.Comparator.comparing(
                            (Path p) -> p.getFileName().toString()).reversed())
                    .map(dir -> {
                        try (var jars = Files.list(dir)) {
                            return jars.filter(p -> p.toString().endsWith(".jar"))
                                    .findFirst().orElse(null);
                        } catch (Exception e) {
                            return null;
                        }
                    })
                    .filter(java.util.Objects::nonNull)
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    /** 沿 inheritsFrom 链向上找客户端 jar（实例 → 加载器 → 原版） */
    private static Path resolveParentJar(Path gameDir, Path versionDir, String versionId) {
        Path dir = versionDir;
        String id = versionId;
        for (int depth = 0; depth < 8; depth++) {
            Path json = dir.resolve(id + ".json");
            if (!Files.isRegularFile(json)) {
                return null;
            }
            try {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (!root.has("inheritsFrom")) {
                    return null;
                }
                String parent = root.get("inheritsFrom").getAsString();
                Path parentDir = gameDir.resolve("versions").resolve(parent);
                Path parentJar = parentDir.resolve(parent + ".jar");
                if (Files.isRegularFile(parentJar)) {
                    return parentJar;
                }
                dir = parentDir;
                id = parent;
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    /** authlib-injector：缺失时下载到 .minecraft/authlib-injector.jar */
    private Path ensureAuthlibInjector(Path gameDir) {
        Path target = gameDir.resolve("authlib-injector.jar");
        try {
            if (java.nio.file.Files.exists(target) && java.nio.file.Files.size(target) > 100_000) {
                return target;
            }
            java.net.URL url = java.net.URI.create(
                    "https://authlib-injector.yushi.moe/artifact/latest/authlib-injector.jar").toURL();
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
            if (conn.getResponseCode() != 200) {
                return null;
            }
            try (java.io.InputStream in = conn.getInputStream()) {
                java.nio.file.Files.copy(in, target,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            conn.disconnect();
            return target;
        } catch (Exception e) {
            return null;
        }
    }

    public void launch(LauncherConfig config, VersionInfo version, AuthResult auth,
                       Consumer<String> log, Runnable onExit) throws Exception {
        launch(config, version, auth, null, log, onExit);
    }

    /**
     * @param authlibServer 皮肤站 API 根地址；非空时注入 authlib-injector 并让游戏走该账号体系
     */
    public void launch(LauncherConfig config, VersionInfo version, AuthResult auth,
                       String authlibServer, Consumer<String> log, Runnable onExit) throws Exception {
        requireSafeArgument("用户名", auth.username(), 64);
        requireSafeArgument("UUID", auth.uuid(), 64);
        requireSafeArgument("访问令牌", auth.accessToken(), 8192);
        if (auth.accessToken() != null && auth.accessToken().startsWith("enc:v1:")) {
            throw new IllegalArgumentException(
                    "账号令牌无法解密（更换过计算机名或用户名？）。请到账号页重新登录后再启动。");
        }
        Path gameDir = Path.of(config.getGameDir());
        Path versionDir = gameDir.resolve("versions").resolve(version.getId());
        if (!Files.isDirectory(versionDir)) {
            throw new IllegalArgumentException("本地不存在版本 " + version.getId()
                    + "，请先安装或选择已安装版本");
        }
        // 完整性检查：客户端 jar 不能是空文件，libraries 目录必须存在
        if (config.isSkipGameIntegrityCheck()) {
            log.accept("[" + AppInfo.SHORT + "] 已按设置跳过游戏完整性检查");
        } else {
            Path libs = Path.of(config.getGameDir()).resolve("libraries");
            if (!java.nio.file.Files.isDirectory(libs)) {
                throw new IllegalArgumentException("游戏库目录缺失：" + libs
                        + "（可在设置中关闭完整性检查）");
            }
            String integrity = com.mclauncher.version.IntegrityCheck.verify(
                    versionDir, version.getId());
            if (integrity != null) {
                throw new IllegalArgumentException("游戏文件缺失或损坏：" + integrity
                        + "（本地完整性检测，可在设置中关闭）");
            }
            Path maybeJar = versionDir.resolve(version.getId() + ".jar");
            if (java.nio.file.Files.isRegularFile(maybeJar)
                    && java.nio.file.Files.size(maybeJar) == 0) {
                throw new IllegalArgumentException("客户端 jar 为空：" + maybeJar
                        + "（请重新安装该版本，或在设置中关闭完整性检查）");
            }
        }

        Path clientJar = versionDir.resolve(version.getId() + ".jar");
        if (!Files.exists(clientJar)) {
            // 整合包/加载器实例只有 json（inheritsFrom 指向原版），client jar 用父版本的
            Path parentJar = resolveParentJar(gameDir, versionDir, version.getId());
            if (parentJar != null) {
                clientJar = parentJar;
            } else {
                throw new IllegalArgumentException("缺少客户端 jar：" + clientJar
                        + "，请先在「下载」页安装所选版本");
            }
        }

        // LWJGL natives 解压到 versions/<id>/natives：官方启动器同样是“落地 dll + java.library.path”，
        // 缺失时游戏会在加载 lwjgl.dll 阶段静默退出，且不产生 logs/latest.log
        if (config.isNoLibraryReplace()) {
            log.accept("[" + AppInfo.SHORT + "] 已跳过 natives 解压（不尝试自动替换本地库）");
        } else {
            try {
                int dll = NativesExtractor.extract(gameDir, version.getId());
                log.accept("[" + AppInfo.SHORT + "] 已解压 natives: " + dll + " 个 dll");
            } catch (Exception e) {
                log.accept("[" + AppInfo.SHORT + "] natives 解压失败: " + e.getMessage());
            }
        }

        // 实例级设置（Java/内存/窗口/额外参数/前置命令）：临时套用到全局配置，
        // 进程退出后还原，避免污染 acl-config.json
        com.mclauncher.version.InstanceSettings overrides =
                com.mclauncher.version.InstanceSettings.load(gameDir, version.getId());
        com.mclauncher.version.InstanceSettingsApplier.Snapshot configSnapshot =
                com.mclauncher.version.InstanceSettingsApplier.apply(config, overrides);

        // 版本隔离：--gameDir 指向 versions/<id>，libraries/assets 仍用根目录
        Path instanceDir = config.isVersionIsolation()
                ? versionDir
                : gameDir;
        try {
            java.nio.file.Files.createDirectories(instanceDir);
        } catch (Exception ignored) {
        }
        applyWindowOptions(config, instanceDir);

        // 1.3 Java 实跑校验：校验所选 java（带缓存），获取主版本用于分版本 JVM 默认集
        JavaDetector.JavaInfo javaInfo = JavaDetector.verify(config.getJavaPath());
        if (javaInfo == null) {
            throw new IllegalArgumentException("未检测到可用的 Java 运行时，请在「设置」页配置 Java 路径");
        }
        // FML（Forge/NeoForge 1.20.5+）在 Java 22+ 上会在 UnionFileSystem 的
        // Field.setAccessible 处直接崩：这里把加载器实例限制到 Java 21。
        // NeoForge：启动前自愈清单属性（修复过一次就不再重复写）
        if (version.getId().toLowerCase(java.util.Locale.ROOT).startsWith("neoforge-")) {
            com.mclauncher.version.NeoForgeFixup.ensure(gameDir, version.getId());
        }
        int requiredJava = requiredJavaFor(gameDir, version);
        // 必须在「所需版本」的范围内挑选，不能一律钳到 21：
        //   · NeoForge/MC 26.3 明确要求 Java 25 —— 钳到 21 会直接拒绝启动
        //   · 老的 Forge（要求 21）在 Java 22+ 上会崩 —— 这时才降到 21
        String vidLower = version.getId().toLowerCase(java.util.Locale.ROOT);
        if (requiredJava > 0 && javaInfo.majorVersion() < requiredJava) {
            JavaDetector.JavaInfo better = resolveJavaAtLeast(requiredJava);
            if (better != null) {
                log.accept("[" + AppInfo.SHORT + "] 该版本需要 Java " + requiredJava
                        + "，已切换到 Java " + better.majorVersion());
                javaInfo = better;
            }
        } else if (isZulu(javaInfo.path()) && javaInfo.majorVersion() >= 25) {
            // Zulu 25.0.4 在 MC 26.3 切换语言/重载资源时会于 jvm.dll 原生崩溃；
            // 同版本优先换成非 Zulu 的 JDK（如 Oracle / Temurin）。
            JavaDetector.JavaInfo alt = resolveJavaAtLeast(
                    requiredJava > 0 ? requiredJava : 25);
            if (alt != null && !isZulu(alt.path()) && alt.majorVersion() >= 25) {
                log.accept("[" + AppInfo.SHORT + "] Zulu 25 与 MC 26.3 存在原生崩溃风险，"
                        + "已改用 Java " + alt.majorVersion() + "（" + alt.path() + "）");
                javaInfo = alt;
            }
        } else if (vidLower.contains("forge") && requiredJava > 0 && requiredJava <= 21
                && javaInfo.majorVersion() > 21) {
            JavaDetector.JavaInfo j21 = resolveJava21();
            if (j21 != null) {
                log.accept("[" + AppInfo.SHORT + "] Java " + javaInfo.majorVersion()
                        + " 与 " + version.getId() + " 不兼容，改用 Java 21");
                javaInfo = j21;
            }
        }
        int javaMajor = javaInfo.majorVersion();
        // 「检查 Java 虚拟机与游戏的兼容性」：要求的最低版本不满足时给出明确提示
        if (!config.isSkipJvmCompatibilityCheck()) {
            int required = 0;
            try {
                required = Integer.parseInt(version.getJavaVersion());
            } catch (Exception ignored) {
            }
            if (required > 0 && javaMajor > 0 && javaMajor < required) {
                throw new IllegalArgumentException("该版本需要 Java " + required
                        + " 或更高，当前使用的是 Java " + javaMajor
                        + "（可在设置中关闭兼容性检查）");
            }
        }
        if (config.isHighPerformanceGpu()) {
            com.mclauncher.core.GpuPreference.apply(javaInfo.path(), true);
        }
        List<String> params = argumentsBuilder.build(version, config, auth, gameDir, instanceDir, javaMajor);
        if (authlibServer != null && !authlibServer.isBlank()) {
            Path injector = ensureAuthlibInjector(gameDir);
            if (injector != null) {
                params.add(0, "-javaagent:" + injector + "=" + authlibServer);
                params.add(1, "-Dauthlibinjector.side=client");
                log.accept("[" + AppInfo.SHORT + "] 皮肤站认证: " + authlibServer);
            } else {
                log.accept("[" + AppInfo.SHORT + "] authlib-injector 下载失败，皮肤站登录可能无效");
            }
        }
        patchLoaderClasspath(params, gameDir, version.getId(), version.getMainClass(), clientJar);
        // 实例级额外游戏参数（追加在最后，不影响主类位置）
        if (overrides.extraGameArgs != null && !overrides.extraGameArgs.isBlank()) {
            for (String arg : com.mclauncher.core.UserCommands.split(overrides.extraGameArgs)) {
                if (!arg.isBlank()) {
                    params.add(arg);
                }
            }
        }

        log.accept("[" + AppInfo.SHORT + "] 账号: " + auth.username() + "（"
                + (auth.userType().equals("legacy") ? "离线模式" : "正版") + "）");
        log.accept("[" + AppInfo.SHORT + "] 内存: " + config.getMinMemory() + "M ~ " + config.getMaxMemory() + "M");
        log.accept("[" + AppInfo.SHORT + "] Java: " + javaInfo);
        log.accept("[" + AppInfo.SHORT + "] 启动命令: " + String.join(" ", params));

        // 自定义命令：游戏启动前
        UserCommands.run(config.getPreLaunchCommand(), "启动前", log);

        // 启动命令首位注入 java 可执行文件（可被「包装命令」包裹，如 optirun）
        List<String> command = new ArrayList<>();
        for (String token : UserCommands.split(config.getWrapperCommand())) {
            command.add(token);
        }
        command.add(javaInfo.path());
        command.addAll(params);
        String fullCommand = String.join(" ", command);
        appendLaunchLog("CMD: " + fullCommand);
        log.accept("[" + AppInfo.SHORT + "] 命令行长度: " + fullCommand.length() + " 字符");
        com.mclauncher.AuditLog.write("launch", "command length " + fullCommand.length());
        if (commandTooLong(fullCommand.length())) {
            com.mclauncher.AuditLog.write("launch",
                    "WARN command length " + fullCommand.length()
                            + " exceeds Windows 32767 limit headroom");
        }

        // 1.5 崩溃日志实时捕获：维护最近 200 行尾部缓冲，进程退出后按退出码判定崩溃
        // 5.3 崩溃分析器：退出码非 0 时匹配规则表（OOM / GL / Java 不兼容 / 类加载 / Mod）
        List<String> tail = new ArrayList<>();
        Consumer<String> tailLog = line -> {
            synchronized (tail) {
                tail.add(line);
                if (tail.size() > 200) {
                    tail.remove(0);
                }
            }
            log.accept(line);
            appendLaunchLog(line);
        };
        stopRequested = false;
        // 记录完整命令行，便于排查 "参数被当成类名" 之类的启动失败
        try {
            com.mclauncher.AuditLog.write("cmd", String.join(" ", command));
        } catch (Exception ignored) {
        }
        processManager.setWorkDir(gameDir);
        processManager.launchWithExitCode(command, tailLog, code -> {
            // 玩家在启动器里点了「停止」：退出码非 0 也不弹崩溃窗
            if (stopRequested) {
                log.accept("[" + AppInfo.SHORT + "] 游戏已由启动器结束");
                if (onExit != null) {
                    onExit.run();
                }
                return;
            }
            // 玩家自己关窗口/退出游戏时，Minecraft 有时返回 1；只有日志里真的出现异常
            // 或退出码是明确的错误码时才算崩溃，避免"正常退出也弹崩溃窗"
            boolean looksLikeCrash = false;
            synchronized (tail) {
                for (String line : tail) {
                    String l = line.toLowerCase(java.util.Locale.ROOT);
                    if (l.contains("exception") || l.contains("error:") || l.contains("caused by")
                            || l.contains("crash report") || l.contains("fatal")) {
                        looksLikeCrash = true;
                        break;
                    }
                }
            }
            if (code != null && code != 0 && looksLikeCrash) {
                CrashAnalyzer.CrashAnalysis analysis = CrashAnalyzer.analyze(tail, gameDir, code);
                log.accept(analysis.summary());
                log.accept("[" + AppInfo.SHORT + "] 游戏进程异常退出（退出码 " + code
                        + "），如需完整日志请查看上方「启动日志」");
                CrashHandler handler = crashHandler;
                if (handler != null) {
                    java.util.List<String> snapshot;
                    synchronized (tail) {
                        snapshot = new java.util.ArrayList<>(tail);
                    }
                    int exit = code;
                    javafx.application.Platform.runLater(
                            () -> handler.onCrash(exit, analysis, snapshot));
                }
            }
            // 自定义命令：游戏结束后
            UserCommands.run(config.getPostExitCommand(), "结束后", log);
            if (!overrides.postLaunchCommand.isBlank()) {
                UserCommands.run(overrides.postLaunchCommand, "结束后（实例）", log);
            }
            configSnapshot.restore(config);
            if (onExit != null) {
                onExit.run();
            }
        });
    }

    /** 沿 inheritsFrom 链找版本 json 的 javaVersion（加载器实例自身通常没写） */
    private static int requiredJavaFor(Path gameDir, com.mclauncher.version.VersionInfo version) {
        String id = version.getId();
        for (int depth = 0; depth < 5 && id != null && !id.isBlank(); depth++) {
            Path json = gameDir.resolve("versions").resolve(id).resolve(id + ".json");
            if (!java.nio.file.Files.isRegularFile(json)) {
                break;
            }
            try {
                var root = com.google.gson.JsonParser.parseString(
                        java.nio.file.Files.readString(json)).getAsJsonObject();
                if (root.has("javaVersion")) {
                    var jv = root.getAsJsonObject("javaVersion");
                    if (jv.has("majorVersion")) {
                        return jv.get("majorVersion").getAsInt();
                    }
                }
                id = root.has("inheritsFrom") ? root.get("inheritsFrom").getAsString() : null;
            } catch (Exception e) {
                break;
            }
        }
        try {
            return Integer.parseInt(version.getJavaVersion());
        } catch (Exception e) {
            return 0;
        }
    }

    /** 找到主版本 >= needed 的 Java（取满足条件里最旧的一个，避免过新） */
    private static JavaDetector.JavaInfo resolveJavaAtLeast(int needed) {
        java.util.List<JavaDetector.JavaInfo> candidates = new java.util.ArrayList<>();
        for (JavaDetector.JavaInfo info : JavaDetector.detectAll()) {
            if (info.majorVersion() >= needed) {
                candidates.add(info);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        // 同主版本优先非 Zulu：实测 Zulu 25.0.4 与 MC 26.3 会在 jvm.dll 原生崩溃
        candidates.sort(java.util.Comparator
                .comparingInt(JavaDetector.JavaInfo::majorVersion)
                .thenComparingInt(info -> isZulu(info.path()) ? 1 : 0));
        return candidates.get(0);
    }

    /** 拒绝控制字符/引号，避免参数被命令行解析器改写 */
    static void requireSafeArgument(String label, String value, int maxLength) {
        if (value == null) {
            return;
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(label + "过长（" + value.length() + " 字符）");
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7f || c == '"') {
                throw new IllegalArgumentException(label + "包含非法字符（第 "
                        + (i + 1) + " 位）");
            }
        }
    }

    /** Windows CreateProcess 上限 32767，留 4.7k 余量 */
    static boolean commandTooLong(int length) {
        return length > 28000;
    }

    private static boolean isZulu(String path) {
        return path != null && path.toLowerCase(java.util.Locale.ROOT).contains("zulu");
    }

    /** 找到一个 Java 21：先问探测器，再扫常见安装目录（Zulu/JDK/Zulu-21 等） */
    private static JavaDetector.JavaInfo resolveJava21() {
        JavaDetector.JavaInfo recommended = JavaDetector.recommend();
        if (recommended != null && recommended.majorVersion() == 21) {
            return recommended;
        }
        String[] guesses = {
                "C:\\Program Files\\Zulu\\zulu-21\\bin\\java.exe",
                "C:\\Program Files\\Java\\jdk-21\\bin\\java.exe",
                "C:\\Program Files\\Eclipse Adoptium\\jdk-21\\bin\\java.exe",
                "C:\\Program Files\\Microsoft\\jdk-21\\bin\\java.exe",
                "C:\\Program Files\\BellSoft\\LibericaJDK-21\\bin\\java.exe"
        };
        for (String guess : guesses) {
            Path candidate = Path.of(guess);
            if (!java.nio.file.Files.isRegularFile(candidate)) {
                continue;
            }
            JavaDetector.JavaInfo info = JavaDetector.verify(candidate.toString());
            if (info != null && info.majorVersion() == 21) {
                return info;
            }
        }
        return recommended;
    }

    /** 按空白切分命令（支持引号包裹的一段） */
    private static List<String> splitCommand(String raw) {
        return com.mclauncher.core.CommandLineTokenizer.split(raw);
    }

    /** 执行用户自定义命令：Windows 走 cmd /c，其它走 sh -c；输出写入日志 */
    private void runUserCommand(String raw, String stage, Consumer<String> log) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        try {
            boolean windows = System.getProperty("os.name", "").toLowerCase()
                    .contains("win");
            List<String> cmd = windows
                    ? List.of("cmd.exe", "/c", raw)
                    : List.of("sh", "-c", raw);
            log.accept("[" + AppInfo.SHORT + "] 执行" + stage + "命令: " + raw);
            Process process = new ProcessBuilder(cmd)
                    .redirectErrorStream(true)
                    .start();
            try (var reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    log.accept("  │ " + line);
                }
            }
            int code = process.waitFor();
            log.accept("[" + AppInfo.SHORT + "] " + stage + "命令结束（退出码 " + code + "）");
        } catch (Exception e) {
            log.accept("[" + AppInfo.SHORT + "] " + stage + "命令执行失败: " + e.getMessage());
        }
    }

    /** 将窗口大小 / 全屏设置写入 options.txt（启动前生效，不影响既有键值） */
    private void applyWindowOptions(LauncherConfig config, Path gameDir) {
        Path options = gameDir.resolve("options.txt");
        try {
            Map<String, String> map = new LinkedHashMap<>();
            if (Files.exists(options)) {
                for (String line : Files.readAllLines(options)) {
                    int i = line.indexOf(':');
                    if (i > 0) {
                        map.put(line.substring(0, i), line.substring(i + 1));
                    }
                }
            }
            map.put("width", String.valueOf(config.getWindowWidth()));
            map.put("height", String.valueOf(config.getWindowHeight()));
            boolean fullscreen = "fullscreen".equals(config.getWindowType())
                    || config.isFullscreen();
            map.put("fullscreen", String.valueOf(fullscreen));
            // 「允许启动器修改游戏」+「自动切换游戏语言」同时开启才改语言（HMCL 语义）
            String language = config.getGameLanguage();
            if (config.isAllowGamePatches() && config.isAutoSwitchGameLanguage()
                    && language != null && !language.isBlank()) {
                map.put("lang", language);
            }
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, String> e : map.entrySet()) {
                lines.add(e.getKey() + ":" + e.getValue());
            }
            Files.write(options, lines);
        } catch (Exception ignored) {
        }
    }

    public boolean isRunning() {
        return processManager.isRunning();
    }

    /** 是否由启动器主动结束（手动停止 / 关闭游戏）：这种情况下不算崩溃 */
    private volatile boolean stopRequested;

    public void stopGame() {
        stopRequested = true;
        processManager.stop();
    }
}
