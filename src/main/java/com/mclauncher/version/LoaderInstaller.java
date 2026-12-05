package com.mclauncher.version;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 加载器自动安装（参考 HMCL 的安装器思路）：
 * Fabric / Quilt 走「profile json + libraries 下载」，Forge / NeoForge 走官方 installer 的
 * --installClient 无界面安装。
 */
public final class LoaderInstaller {

    public record Result(String loader, String versionId, Path versionDir) {
    }

    public interface Progress {
        void step(String message, double fraction);
    }

    private static final String UA = "ACL/1.0";
    private static final String BMCL = "https://bmclapi2.bangbang93.com";

    private LoaderInstaller() {
    }

    /** 扫描结果：各加载器模组数量 + 推断 */
    public record Detection(String loader, int fabric, int quilt, int forge, int neoforge,
                            int total) {
        public String summary() {
            StringBuilder sb = new StringBuilder();
            if (fabric > 0) {
                sb.append("Fabric ").append(fabric).append(" 个");
            }
            if (quilt > 0) {
                sb.append(sb.length() > 0 ? " / " : "").append("Quilt ").append(quilt).append(" 个");
            }
            if (forge > 0) {
                sb.append(sb.length() > 0 ? " / " : "").append("Forge ").append(forge).append(" 个");
            }
            if (neoforge > 0) {
                sb.append(sb.length() > 0 ? " / " : "").append("NeoForge ").append(neoforge).append(" 个");
            }
            return sb.length() == 0 ? "未识别到模组" : sb.toString();
        }
    }

    /** 统计 mods 目录里各加载器模组的数量（按数量判断，而不是按优先级） */
    public static Detection detect(Path modsDir) {
        int fabric = 0, quilt = 0, forge = 0, neoforge = 0, total = 0;
        if (modsDir != null && Files.isDirectory(modsDir)) {
            try (var stream = Files.list(modsDir)) {
                for (Path jar : stream.filter(p -> p.toString().toLowerCase().endsWith(".jar")).toList()) {
                    total++;
                    try (ZipFile zf = new ZipFile(jar.toFile())) {
                        if (zf.getEntry("fabric.mod.json") != null) {
                            fabric++;
                        }
                        if (zf.getEntry("quilt.mod.json") != null) {
                            quilt++;
                        }
                        if (zf.getEntry("META-INF/neoforge.mods.toml") != null) {
                            neoforge++;
                        }
                        if (zf.getEntry("META-INF/mods.toml") != null) {
                            forge++;
                        }
                    } catch (Exception ignored) {
                        // 坏包跳过
                    }
                }
            } catch (IOException ignored) {
            }
        }
        // 取数量最多的那一种（HMCL 也是按版本实际依赖判断，而不是"看到就选"）
        int max = Math.max(Math.max(fabric, quilt), Math.max(forge, neoforge));
        String loader = "";
        if (max > 0) {
            if (max == neoforge) {
                loader = "neoforge";
            } else if (max == forge) {
                loader = "forge";
            } else if (max == quilt) {
                loader = "quilt";
            } else {
                loader = "fabric";
            }
        }
        return new Detection(loader, fabric, quilt, forge, neoforge, total);
    }

    /** 兼容旧调用：只要加载器名 */
    public static String detectNeeded(Path modsDir) {
        return detect(modsDir).loader();
    }

    /**
     * 推断实例的目标 Minecraft 版本：优先实例 json 的 inheritsFrom，
     * 其次整合包元信息，最后从实例名里提取（如 "1.21.8-fabric" → 1.21.8）。
     */
    public static String resolveMinecraftVersion(Path gameDir, String instanceId) {
        // 沿 inheritsFrom 链往上找真正的 Minecraft 版本（跳过 fabric-loader-… 这类加载器 id）
        String cur = instanceId;
        for (int depth = 0; depth < 8; depth++) {
            Path dir = gameDir.resolve("versions").resolve(cur);
            Path json = dir.resolve(cur + ".json");
            if (!Files.isRegularFile(json)) {
                break;
            }
            try {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    String parent = root.get("inheritsFrom").getAsString();
                    if (isMinecraftVersion(parent)) {
                        return parent;
                    }
                    cur = parent;
                    continue;
                }
                String id = root.has("id") ? root.get("id").getAsString() : cur;
                if (isMinecraftVersion(id)) {
                    return id;
                }
                break;
            } catch (Exception ignored) {
                break;
            }
        }
        var info = com.mclauncher.mod.ModpackImporter.readInfo(
                gameDir.resolve("versions").resolve(instanceId), instanceId);
        if (info != null && info.minecraftVersion() != null && !info.minecraftVersion().isBlank()) {
            return info.minecraftVersion();
        }
        String guess = mcFromText(instanceId);
        return guess;
    }

    /** 从任意文本里取形如 1.21.8 的版本号（按非数字/点分段，取最后一段） */
    private static String mcFromText(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder cur = new StringBuilder();
        String best = "";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '0' && c <= '9') || c == '.') {
                cur.append(c);
            } else {
                if (cur.indexOf(".") > 0) {
                    best = cur.toString();
                }
                cur.setLength(0);
            }
        }
        if (cur.indexOf(".") > 0) {
            best = cur.toString();
        }
        return best;
    }

    private static boolean isMinecraftVersion(String id) {
        return !mcFromText(id).isEmpty() && mcFromText(id).equals(id);
    }

    /**
     * 安装加载器。
     *
     * @param gameDir   游戏目录
     * @param mcVersion 目标 Minecraft 版本
     * @param loader    fabric / quilt / forge / neoforge
     */
    public static Result install(String gameDir, String mcVersion, String loader, Progress p)
            throws IOException {
        return install(gameDir, mcVersion, loader, null, p);
    }

    /**
     * 安装指定版本的加载器（整合包清单里通常写死了版本，HMCL 的 GameBuilder 也是按清单指定的）。
     */
    public static Result install(String gameDir, String mcVersion, String loader,
                                 String loaderVersion, Progress p) throws IOException {
        Path dir = Path.of(gameDir);
        Files.createDirectories(dir.resolve("versions"));
        ensureVanilla(dir, mcVersion, p);
        switch (loader) {
            case "fabric" -> {
                return installFabricLike(dir, mcVersion, "fabric", loaderVersion, p);
            }
            case "quilt" -> {
                return installFabricLike(dir, mcVersion, "quilt", loaderVersion, p);
            }
            case "forge", "neoforge" -> {
                return installInstaller(dir, mcVersion, loader, loaderVersion, p);
            }
            default -> throw new IOException("未知加载器：" + loader);
        }
    }

    /** 删除同 MC 版本下、旧的且没有模组的加载器目录 */
    private static void purgeOldLoaderDirs(Path gameDir, String mc, String keepId) {
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return;
        }
        String suffix = "-" + mc;
        try (var stream = Files.list(versions)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String name = dir.getFileName().toString();
                if (name.equals(keepId) || !name.endsWith(suffix)) {
                    continue;
                }
                boolean loaderDir = name.startsWith("fabric-loader-")
                        || name.startsWith("quilt-loader-");
                if (!loaderDir) {
                    continue;
                }
                Path mods = dir.resolve("mods");
                long count = 0;
                if (Files.isDirectory(mods)) {
                    try (var m = Files.list(mods)) {
                        count = m.count();
                    } catch (IOException ignored) {
                    }
                }
                if (count > 0) {
                    continue;   // 里面装了模组，可能正在用，保留
                }
                try (var walk = Files.walk(dir)) {
                    for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(p);
                    }
                } catch (Exception ignored) {
                    com.mclauncher.AuditLog.write("loader", "cleanup failed: " + ignored);
                }
            }
        } catch (IOException ignored) {
        }
    }

    /* ---------------- 原版底包 ---------------- */

    private static void ensureVanilla(Path gameDir, String mc, Progress p) throws IOException {
        Path json = gameDir.resolve("versions").resolve(mc).resolve(mc + ".json");
        if (Files.isRegularFile(json)) {
            return;
        }
        p.step("正在安装原版 " + mc + "…", 0.02);
        com.mclauncher.download.DownloadManager dm = new com.mclauncher.download.DownloadManager();
        dm.setCacheDir(gameDir.resolve("launcher-cache"));
        dm.installVersion(mc, gameDir, (msg, pct) -> p.step(msg, 0.02 + 0.4 * pct / 100.0));
    }

    /* ---------------- Fabric / Quilt ---------------- */

    private static Result installFabricLike(Path gameDir, String mc, String loader,
                                            String wantedVersion, Progress p) throws IOException {
        String metaBase = "fabric".equals(loader)
                ? BMCL + "/fabric-meta" : "https://meta.quiltmc.org";
        p.step("获取 " + ("fabric".equals(loader) ? "Fabric" : "Quilt") + " 版本列表…", 0.45);
        JsonArray loaders = fetchArray(metaBase + "/v3/versions/loader/" + mc);
        if (loaders == null) {
            loaders = fetchArray(metaBase + "/v2/versions/loader/" + mc);
        }
        if (loaders == null || loaders.isEmpty()) {
            throw new IOException("该版本没有可用的 " + loader + " 加载器（" + mc + "）");
        }
        String loaderVersion = null;
        // 清单指定了版本且确实存在 → 用它，否则退到最新的稳定版
        // 卡片偶尔会把"Fabric API 的版本号"（形如 0.9.3+build.207）当成 loader 版本，
        // 这类值带 '+' 且通常极旧，装上去根本启动不了 26.3。带 '+' 的一律视为无效。
        if (wantedVersion != null && wantedVersion.contains("+")) {
            wantedVersion = null;
        }
        if (wantedVersion != null && !wantedVersion.isBlank()) {
            for (JsonElement e : loaders) {
                JsonObject o = e.getAsJsonObject();
                JsonObject l = o.has("loader") ? o.getAsJsonObject("loader") : o;
                if (l.has("version") && wantedVersion.equals(l.get("version").getAsString())) {
                    loaderVersion = wantedVersion;
                    break;
                }
            }
        }
        for (JsonElement e : loaders) {
            if (loaderVersion != null) {
                break;
            }
            JsonObject o = e.getAsJsonObject();
            JsonObject l = o.has("loader") ? o.getAsJsonObject("loader") : o;
            boolean stable = !l.has("stable") || l.get("stable").getAsBoolean();
            if (stable && l.has("version")) {
                loaderVersion = l.get("version").getAsString();
                break;
            }
        }
        if (loaderVersion == null) {
            throw new IOException("未找到稳定的 " + loader + " 版本");
        }
        p.step("获取安装配置…", 0.55);
        String profileUrl = metaBase + "/v3/versions/loader/" + mc + "/" + loaderVersion
                + "/profile/json";
        JsonObject profile = fetchObject(profileUrl);
        if (profile == null) {
            profile = fetchObject(metaBase + "/v2/versions/loader/" + mc + "/" + loaderVersion
                    + "/profile/json");
        }
        if (profile == null) {
            throw new IOException("获取加载器 profile 失败");
        }
        String id = profile.has("id") ? profile.get("id").getAsString()
                : loader + "-loader-" + loaderVersion + "-" + mc;
        Path vdir = gameDir.resolve("versions").resolve(id);
        Files.createDirectories(vdir);
        // 关闭自动清理：曾出现"装了 Fabric 后整个实例消失"，
        // 在查清原因前不再自动删除任何版本目录（用户可手动清理）。
        com.mclauncher.AuditLog.write("loader", "keep " + id + "（自动清理已禁用）");
        Files.writeString(vdir.resolve(id + ".json"), profile.toString(), StandardCharsets.UTF_8);
        p.step("写入版本配置：" + id, 0.6);

        // libraries：按 maven 坐标下载到 libraries/
        if (profile.has("libraries")) {
            JsonArray libs = profile.getAsJsonArray("libraries");
            int i = 0;
            for (JsonElement el : libs) {
                i++;
                JsonObject lib = el.getAsJsonObject();
                String name = lib.has("name") ? lib.get("name").getAsString() : "";
                if (name.isBlank()) {
                    continue;
                }
                String base = lib.has("url") ? lib.get("url").getAsString()
                        : ("fabric".equals(loader)
                        ? "https://maven.fabricmc.net/" : "https://maven.quiltmc.org/repository/release/");
                if (base.contains("maven.fabricmc.net")) {
                    base = BMCL + "/maven/";
                }
                String rel = mavenPath(name);
                Path target = gameDir.resolve("libraries").resolve(rel);
                if (Files.isRegularFile(target) && Files.size(target) > 0) {
                    continue;
                }
                Files.createDirectories(target.getParent());
                try {
                    download(base + rel, target);
                } catch (IOException ignored) {
                    // 单个库失败不阻塞
                }
                p.step("下载加载器组件 " + i + "/" + libs.size(), 0.6 + 0.35 * i / libs.size());
            }
        }
        NeoForgeFixup.ensure(gameDir, id);
        p.step("加载器安装完成", 1.0);
        return new Result(loader, id, vdir);
    }

    /* ---------------- Forge / NeoForge ---------------- */

    /** 创云镜像的最新 NeoForge 构建号（拿不到返回 null） */
    private static String neoforgeFromCoreyun(String mc) {
        try {
            JsonObject root = fetchObject("https://mirrors.coreyun.net/api/v1/types/neoforge/versions/" + mc);
            if (root == null || !root.has("builds")) {
                return null;
            }
            JsonArray builds = root.getAsJsonArray("builds");
            for (JsonElement e : builds) {
                if (e.isJsonObject() && e.getAsJsonObject().has("build")) {
                    return e.getAsJsonObject().get("build").getAsString();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 安装器需要 launcher_profiles.json 才肯继续 */
    private static void ensureLauncherProfiles(Path gameDir) {
        Path f = gameDir.resolve("launcher_profiles.json");
        // 安装器对旧 profiles 内容敏感：每次重置为最小合法结构
        try {
            Files.deleteIfExists(f);
            Files.writeString(f, "{\"profiles\":{},\"settings\":{\"enableSnapshots\":false},"
                    + "\"version\":3}");
        } catch (IOException ignored) {
        }
    }

    /** 按版本 json 的 javaVersion 选 Java，避免用启动器自身的 21 跑需要 25 的安装器 */
    public static String pickJavaForMc(Path gameDir, String mc) {
        int needed = 21;
        try {
            Path json = gameDir.resolve("versions").resolve(mc).resolve(mc + ".json");
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("javaVersion")) {
                    needed = root.getAsJsonObject("javaVersion")
                            .get("majorVersion").getAsInt();
                }
            }
        } catch (Exception ignored) {
        }
        com.mclauncher.core.JavaDetector.JavaInfo best = null;
        for (var info : com.mclauncher.core.JavaDetector.detectAll()) {
            if (info.majorVersion() < needed) {
                continue;
            }
            if (best == null || info.majorVersion() < best.majorVersion()) {
                best = info;
            }
        }
        if (best != null) {
            try {
                return Path.of(best.path()).getParent().getParent().toString();
            } catch (Exception ignored) {
            }
        }
        return System.getProperty("java.home");
    }

    /** 缓存里已有的安装器版本（文件名 forge-<ver>-installer.jar） */
    private static String findCachedInstaller(Path gameDir, String loader) {
        Path dir = gameDir.resolve("launcher-cache").resolve("installers");
        if (!Files.isDirectory(dir)) {
            return null;
        }
        String prefix = loader + "-";
        String suffix = "-installer.jar";
        try (var stream = Files.list(dir)) {
            return stream.map(p -> p.getFileName().toString())
                    .filter(n -> n.startsWith(prefix) && n.endsWith(suffix))
                    .map(n -> n.substring(prefix.length(), n.length() - suffix.length()))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static Result installInstaller(Path gameDir, String mc, String loader, String wantedVersion, Progress p)
            throws IOException {
        String installerUrl;
        String version;
        if ("neoforge".equals(loader)) {
            // NeoForge 版本号形如 21.1.x（对应 1.21.1），用 maven 元数据按前缀匹配
            String prefix = mc.startsWith("1.") ? mc.substring(2) : mc;
            String[] parts = prefix.split("\\.");
            String major = parts.length > 1 ? parts[0] + "." + parts[1] : prefix;
            // 优先走创云镜像（maven.neoforged.net 在国内基本不可达）
            String coreyun = neoforgeFromCoreyun(mc);
            if (coreyun != null) {
                version = coreyun;
                installerUrl = "https://mirrors.coreyun.net/dl/NeoForge/" + mc + "/"
                        + version + "/neoforge-" + version + "-installer.jar";
            } else {
                JsonObject meta = fetchObject("https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge");
                if (meta == null || !meta.has("versions")) {
                    throw new IOException("获取 NeoForge 版本列表失败");
                }
                List<String> candidates = new ArrayList<>();
                for (JsonElement e : meta.getAsJsonArray("versions")) {
                    String v = e.getAsString();
                    if (v.startsWith(major + ".")) {
                        candidates.add(v);
                    }
                }
                if (candidates.isEmpty()) {
                    throw new IOException("没有适配 " + mc + " 的 NeoForge 版本");
                }
                version = candidates.get(candidates.size() - 1);
                installerUrl = "https://maven.neoforged.net/releases/net/neoforged/neoforge/"
                        + version + "/neoforge-" + version + "-installer.jar";
            }
        } else {
            // 有缓存安装器就不查版本列表（镜像挂掉时仍能离线/半离线安装）
            String cachedForge = findCachedInstaller(gameDir, "forge");
            if (cachedForge != null) {
                version = cachedForge;
                installerUrl = "";
            } else {
            JsonObject promos = null;
            for (String promoUrl : new String[]{
                    "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json",
                    BMCL + "/forge/promotions_slim.json",
                    "https://bmclapi2.bangbang93.com/minecraftforge/promotions_slim.json"}) {
                promos = fetchObject(promoUrl);
                if (promos != null && promos.has("promos")) {
                    break;
                }
            }
            if (promos == null || !promos.has("promos")) {
                throw new IOException("获取 Forge 版本列表失败");
            }
            JsonObject promosObj = promos.getAsJsonObject("promos");
            String key = mc + "-recommended";
            if (!promosObj.has(key) && !promosObj.has(mc + "-latest")) {
                throw new IOException("没有适配 " + mc + " 的 Forge 版本");
            }
            version = promosObj.get(promosObj.has(key) ? key : mc + "-latest").getAsString();
            installerUrl = "https://maven.minecraftforge.net/net/minecraftforge/forge/"
                    + mc + "-" + version + "/forge-" + mc + "-" + version + "-installer.jar";
            }
        }

        Path cache = gameDir.resolve("launcher-cache").resolve("installers");
        Files.createDirectories(cache);
        Path jar = cache.resolve(loader + "-" + version + "-installer.jar");
        p.step("下载 " + loader + " 安装器 " + version + "…", 0.5);
        if (!Files.isRegularFile(jar) || Files.size(jar) < 1024) {
            download(installerUrl, jar);
        }
        // 直接跑官方安装器：内置的 profile 解析器在部分网络下会长时间卡住，
        // 而且安装器本身已经带 creeperhost 镜像，成功率更高。
        p.step("正在运行安装器（这一步较慢）…", 0.6);
        Path modsBackup = null;
        // 清掉残留的旧版本目录（上次失败可能留下只读/被占用的文件）
        for (String name : new String[]{mc + "-" + loader + "-" + version,
                loader + "-" + version}) {
            Path old = gameDir.resolve("versions").resolve(name);
            if (Files.isDirectory(old)) {
                Path m = old.resolve("mods");
                if (modsBackup == null && Files.isDirectory(m)) {
                    try {
                        Path backup = old.getParent().resolve(".mods-" + old.getFileName());
                        if (Files.exists(backup)) {
                            try (var w = Files.walk(backup)) {
                                for (Path q2 : w.sorted(java.util.Comparator.reverseOrder()).toList()) {
                                    Files.deleteIfExists(q2);
                                }
                            }
                        }
                        Files.move(m, backup);
                        modsBackup = backup;
                    } catch (Exception ignored) {
                        modsBackup = null;
                    }
                }
                try (var walk = Files.walk(old)) {
                    for (Path q : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        try {
                            q.toFile().setWritable(true);
                        } catch (Exception ignored) {
                        }
                        Files.deleteIfExists(q);
                    }
                } catch (Exception ignored) {
                }
            }
        }
        // NeoForge 的 patched 库若上次写了一半/只读，安装器会 UncheckedIOException
        if ("neoforge".equals(loader)) {
            Path patched = gameDir.resolve("libraries").resolve("net/neoforged")
                    .resolve("minecraft-client-patched").resolve(version);
            if (Files.isDirectory(patched)) {
                try (var walk = Files.walk(patched)) {
                    for (Path q : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        try {
                            q.toFile().setWritable(true);
                        } catch (Exception ignored) {
                        }
                        try {
                            Files.deleteIfExists(q);
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        ensureLauncherProfiles(gameDir);
        String javaHome = pickJavaForMc(gameDir, mc);
        Path javaExe = Path.of(javaHome, "bin", "java.exe");
        if (!Files.isRegularFile(javaExe)) {
            javaExe = Path.of(javaHome, "bin", "java");
        }
        ProcessBuilder pb = new ProcessBuilder(javaExe.toString(), "-jar", jar.toString(),
                "--installClient", gameDir.toAbsolutePath().toString());
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        StringBuilder out = new StringBuilder();
        try (var reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append('\n');
                if (line.contains("Installing") || line.contains("Downloading")) {
                    p.step(line.trim(), 0.75);
                }
            }
        }
        int code;
        try {
            code = proc.waitFor();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("安装被中断", ie);
        }
        if (code != 0) {
            throw new IOException(loader + " 安装器退出码 " + code + "："
                    + out.toString().substring(Math.max(0, out.length() - 300)));
        }
        // 安装器会生成 versions/<mc>-<loader>-<version>/
        String expected = mc + "-" + loader + "-" + version;
        Path vdir = gameDir.resolve("versions").resolve(expected);
        if (!Files.isDirectory(vdir)) {
            // 宽松匹配
            try (var s = Files.list(gameDir.resolve("versions"))) {
                String lower = loader.toLowerCase(java.util.Locale.ROOT);
                vdir = s.filter(Files::isDirectory)
                        .filter((java.nio.file.Path d) -> {
                            String n = d.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                            return n.startsWith(mc + "-" + lower) || n.startsWith(lower + "-");
                        })
                        .filter((java.nio.file.Path d) -> java.nio.file.Files.isRegularFile(
                                d.resolve(d.getFileName().toString() + ".json")))
                        .max(java.util.Comparator.comparing(
                                (java.nio.file.Path d) -> d.resolve(d.getFileName().toString() + ".json").toFile().lastModified()))
                        .orElse(vdir);
            }
        }
        if (modsBackup != null) {
            try {
                Path targetMods = vdir.resolve("mods");
                if (Files.exists(targetMods)) {
                    try (var w = Files.walk(targetMods)) {
                        for (Path q : w.sorted(java.util.Comparator.reverseOrder()).toList()) {
                            Files.deleteIfExists(q);
                        }
                    }
                }
                Files.createDirectories(vdir);
                Files.move(modsBackup, targetMods);
            } catch (Exception ignored) {
            }
        }
        NeoForgeFixup.ensure(gameDir, vdir.getFileName().toString());
        p.step("加载器安装完成", 1.0);
        return new Result(loader, vdir.getFileName().toString(), vdir);
    }

    /**
     * 把安装好的加载器绑定到某个实例目录：复制 version json 并改 id，
     * 这样实例自身就是一个 fabric/forge 版本，可以直接启动。
     */
    public static void bindToInstance(Path gameDir, String instanceId, Result installed)
            throws IOException {
        Path srcJson = installed.versionDir().resolve(installed.versionId() + ".json");
        if (!Files.isRegularFile(srcJson)) {
            // 安装器生成的目录名可能与版本号不同，找任意 json
            try (var s = Files.list(installed.versionDir())) {
                var any = s.filter(p -> p.toString().endsWith(".json")).findFirst().orElse(null);
                if (any != null) {
                    srcJson = any;
                }
            }
        }
        if (!Files.isRegularFile(srcJson)) {
            throw new IOException("找不到加载器版本配置：" + srcJson);
        }
        JsonObject root = JsonParser.parseString(Files.readString(srcJson, StandardCharsets.UTF_8))
                .getAsJsonObject();
        root.addProperty("id", instanceId);
        Path instanceDir = gameDir.resolve("versions").resolve(instanceId);
        Path target = instanceDir.resolve(instanceId + ".json");
        Files.createDirectories(target.getParent());
        Files.writeString(target, root.toString(), StandardCharsets.UTF_8);

        // 加载器底座目录只是临时产物：把 mods 合并进实例后删除，
        // 否则实例列表会同时出现“fabric-loader-…”和自定义实例两个 Fabric。
        Path baseDir = installed.versionDir();
        if (!baseDir.equals(instanceDir)) {
            Path baseMods = baseDir.resolve("mods");
            if (Files.isDirectory(baseMods)) {
                Path instMods = instanceDir.resolve("mods");
                Files.createDirectories(instMods);
                try (var s = Files.walk(baseMods)) {
                    for (Path file : s.filter(Files::isRegularFile).toList()) {
                        Path out = instMods.resolve(baseMods.relativize(file).toString());
                        Files.createDirectories(out.getParent());
                        if (!Files.exists(out)) {
                            Files.copy(file, out);
                        }
                    }
                }
            }
            if (!isInheritedByOthers(gameDir, installed.versionId(), instanceId)) {
                deleteRecursively(baseDir);
            }
        }
    }

    /** 是否还有其他版本继承自该加载器版本（有的话不能删底座） */
    private static boolean isInheritedByOthers(Path gameDir, String baseId, String exceptId) {
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return false;
        }
        try (var dirs = Files.list(versions)) {
            for (Path dir : dirs.toList()) {
                String name = dir.getFileName().toString();
                // 跳过实例本身和加载器底座自身，否则底座永远被自己"引用"，删不掉
                if (name.equals(exceptId) || name.equals(baseId)) {
                    continue;
                }
                Path json = dir.resolve(name + ".json");
                if (Files.isRegularFile(json)
                        && Files.readString(json).contains("\"" + baseId + "\"")) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private static void deleteRecursively(Path dir) {
        try (var s = Files.walk(dir)) {
            for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (Exception ignored) {
        }
    }

    /** 未开启版本隔离时，把实例里的 mods/config 合并到游戏根目录，保证能加载 */
    public static void mergeIntoGameDir(Path gameDir, String instanceId) throws IOException {
        Path instance = gameDir.resolve("versions").resolve(instanceId);
        for (String sub : new String[]{"mods", "config", "resourcepacks", "shaderpacks",
                "datapacks", "defaultconfigs"}) {
            Path src = instance.resolve(sub);
            if (!Files.isDirectory(src)) {
                continue;
            }
            Path dst = gameDir.resolve(sub);
            Files.createDirectories(dst);
            try (var s = Files.walk(src)) {
                for (Path p : s.filter(Files::isRegularFile).toList()) {
                    Path rel = src.relativize(p);
                    Path out = dst.resolve(rel);
                    Files.createDirectories(out.getParent());
                    if (!Files.exists(out)) {
                        Files.copy(p, out, StandardCopyOption.COPY_ATTRIBUTES);
                    }
                }
            }
        }
    }

    /* ---------------- maven / HTTP 工具 ---------------- */

    private static String mavenPath(String name) {
        String ext = "jar";
        String n = name;
        int at = n.indexOf('@');
        if (at > 0) {
            ext = n.substring(at + 1);
            n = n.substring(0, at);
        }
        String[] parts = n.split(":");
        if (parts.length < 3) {
            return name;
        }
        String group = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length > 3 ? "-" + parts[3] : "";
        return group + "/" + artifact + "/" + version + "/" + artifact + "-" + version
                + classifier + "." + ext;
    }

    private static JsonArray fetchArray(String url) {
        try {
            return JsonParser.parseString(get(url)).getAsJsonArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static JsonObject fetchObject(String url) {
        try {
            return JsonParser.parseString(get(url)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static String get(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(30_000);
        conn.setRequestProperty("User-Agent", UA);
        try {
            if (conn.getResponseCode() / 100 != 2) {
                throw new IOException("HTTP " + conn.getResponseCode() + " (" + url + ")");
            }
            try (InputStream in = conn.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static void download(String url, Path target) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("User-Agent", UA);
        conn.setInstanceFollowRedirects(true);
        try {
            if (conn.getResponseCode() / 100 != 2) {
                throw new IOException("HTTP " + conn.getResponseCode() + " (" + url + ")");
            }
            Path tmp = target.resolveSibling(target.getFileName() + ".part");
            try (InputStream in = conn.getInputStream()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            conn.disconnect();
        }
    }
}
