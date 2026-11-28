package com.mclauncher.version;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Forge / NeoForge 安装：按 HMCL 的做法解析 installer 里的 {@code install_profile.json}，
 * 复制 maven/ 内自带件、下载 libraries，然后自己执行 processors（java -cp ... mainClass args），
 * 而不是去跑 installer 的 GUI/CLI。失败时调用方可以退回 installer --installClient。
 */
public final class ForgeProfileInstaller {

    public record Result(String versionId, Path versionDir) {
    }

    private static final String UA = "ACL/1.0";

    private ForgeProfileInstaller() {
    }

    public static Result install(Path gameDir, Path installerJar, LoaderInstaller.Progress p)
            throws IOException {
        JsonObject profile;
        JsonObject versionJson;
        String versionJsonPath;
        try (ZipFile zip = new ZipFile(installerJar.toFile())) {
            ZipEntry entry = zip.getEntry("install_profile.json");
            if (entry == null) {
                throw new IOException("installer 内没有 install_profile.json");
            }
            profile = JsonParser.parseString(read(zip, entry)).getAsJsonObject();
            versionJsonPath = profile.has("json") ? profile.get("json").getAsString()
                    : (profile.has("spec") ? "version.json" : "");
            if (versionJsonPath.isEmpty()) {
                throw new IOException("无法确定版本 json 路径");
            }
            ZipEntry vj = zip.getEntry(versionJsonPath.startsWith("/")
                    ? versionJsonPath.substring(1) : versionJsonPath);
            if (vj == null) {
                throw new IOException("installer 内缺少 " + versionJsonPath);
            }
            versionJson = JsonParser.parseString(read(zip, vj)).getAsJsonObject();
        }

        String id = versionJson.has("id") ? versionJson.get("id").getAsString()
                : "forge-install";
        Path vdir = gameDir.resolve("versions").resolve(id);
        Files.createDirectories(vdir);

        // 1) maven/ 自带件 → libraries/
        p.step("复制安装器内置文件…", 0.55);
        try (ZipFile zip = new ZipFile(installerJar.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = e.getName();
                if (e.isDirectory() || !name.startsWith("maven/")) {
                    continue;
                }
                Path out = gameDir.resolve("libraries").resolve(name.substring("maven/".length()));
                Files.createDirectories(out.getParent());
                try (InputStream in = zip.getInputStream(e)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }

        // 2) profile.libraries 里带 url 的补下载（8 线程并发：BMCLAPI maven 单连接
        //    只有 ~35 KB/s，串行下载十几个库要几分钟，这也是 NeoForge 安装慢的主因）
        if (profile.has("libraries")) {
            JsonArray libs = profile.getAsJsonArray("libraries");
            java.util.List<Runnable> tasks = new java.util.ArrayList<>();
            for (JsonElement el : libs) {
                JsonObject lib = el.getAsJsonObject();
                String url = null;
                if (lib.has("downloads") && lib.getAsJsonObject("downloads").has("artifact")) {
                    JsonObject art = lib.getAsJsonObject("downloads").getAsJsonObject("artifact");
                    if (art.has("url")) {
                        url = art.get("url").getAsString();
                    }
                }
                String coord = lib.has("name") ? lib.get("name").getAsString() : "";
                if (url == null || coord.isBlank()) {
                    continue;
                }
                final String finalUrl = mirror(url);
                final Path out = gameDir.resolve("libraries").resolve(mavenPath(coord));
                tasks.add(() -> {
                    if (Files.isRegularFile(out)) {
                        return;
                    }
                    try {
                        Files.createDirectories(out.getParent());
                        IOException last = null;
                        for (String candidate : alternates(finalUrl)) {
                            try {
                                download(candidate, out);
                                last = null;
                                break;
                            } catch (IOException e) {
                                last = e;
                            }
                        }
                        if (last != null) {
                            throw last;
                        }
                    } catch (Exception ignored) {
                        // 由 processors 阶段再兜底
                    }
                });
            }
            java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.ExecutorService pool =
                    java.util.concurrent.Executors.newFixedThreadPool(8);
            try {
                java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
                for (Runnable r : tasks) {
                    futures.add(pool.submit(() -> {
                        r.run();
                        int n = done.incrementAndGet();
                        p.step("准备安装组件 " + n + "/" + tasks.size(),
                                0.6 + 0.15 * n / Math.max(1, tasks.size()));
                    }));
                }
                for (var f : futures) {
                    try {
                        f.get();
                    } catch (Exception ignored) {
                    }
                }
            } finally {
                pool.shutdown();
            }
        }

        // 3) 变量表
        Map<String, String> vars = new LinkedHashMap<>();
        if (profile.has("data")) {
            JsonObject data = profile.getAsJsonObject("data");
            for (String key : data.keySet()) {
                JsonElement v = data.get(key);
                String raw = v.isJsonObject() && v.getAsJsonObject().has("client")
                        ? v.getAsJsonObject().get("client").getAsString()
                        : v.getAsString();
                vars.put(key, resolveValue(raw, gameDir, installerJar, vdir));
            }
        }
        String mcJar = gameDir.resolve("versions").resolve(id).resolve(id + ".jar").toString();
        // 优先使用继承的原版 jar
        String inherits = versionJson.has("inheritsFrom")
                ? versionJson.get("inheritsFrom").getAsString() : "";
        if (!inherits.isEmpty()) {
            Path base = gameDir.resolve("versions").resolve(inherits).resolve(inherits + ".jar");
            if (Files.isRegularFile(base)) {
                mcJar = base.toString();
            }
        }
        vars.put("SIDE", "client");
        vars.put("MINECRAFT_JAR", mcJar);
        vars.put("MINECRAFT_VERSION", mcJar);
        vars.put("ROOT", gameDir.toAbsolutePath().toString());
        vars.put("INSTALLER", installerJar.toAbsolutePath().toString());
        vars.put("LIBRARY_DIR", gameDir.resolve("libraries").toAbsolutePath().toString());

        // 4) processors
        if (profile.has("processors")) {
            JsonArray procs = profile.getAsJsonArray("processors");
            int total = procs.size();
            int done = 0;
            for (JsonElement el : procs) {
                done++;
                JsonObject proc = el.getAsJsonObject();
                if (proc.has("sides") && !containsClient(proc.getAsJsonArray("sides"))) {
                    continue;
                }
                runProcessor(gameDir, proc, vars, done, total, p);
            }
        }

        // 5) 补全 libraries：install_profile 里的条目（如 neoforge:…:universal）
        //    不会出现在 version.json 中，但它们必须进 classpath，
        //    否则 FML 会报 "Your NeoForge installation is corrupted"。
        JsonObject profileLibraries = profile.has("libraries")
                ? profile : installProfileLibraries(installerJar);
        if (profileLibraries != null && profileLibraries.has("libraries")) {
            JsonArray current = versionJson.has("libraries")
                    ? versionJson.getAsJsonArray("libraries") : new JsonArray();
            java.util.Set<String> names = new java.util.HashSet<>();
            for (JsonElement el : current) {
                if (el.isJsonObject() && el.getAsJsonObject().has("name")) {
                    names.add(el.getAsJsonObject().get("name").getAsString());
                }
            }
            for (JsonElement el : profileLibraries.getAsJsonArray("libraries")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject lib = el.getAsJsonObject();
                String libName = lib.has("name") ? lib.get("name").getAsString() : "";
                if (libName.isBlank() || names.contains(libName)) {
                    continue;
                }
                // 只补本地确实存在的构件，避免把下载型依赖塞进 classpath
                Path file = gameDir.resolve("libraries").resolve(mavenPath(libName));
                if (Files.isRegularFile(file)) {
                    current.add(lib);
                    names.add(libName);
                }
            }
            versionJson.add("libraries", current);
        }

        // 6) 写版本 json
        Files.writeString(vdir.resolve(id + ".json"), versionJson.toString(), StandardCharsets.UTF_8);
        p.step("加载器安装完成", 1.0);
        return new Result(id, vdir);
    }

    /** 从 installer 里读出 install_profile.json（部分安装器 profile 变量为空时用） */
    private static JsonObject installProfileLibraries(Path installer) {
        try (var zip = new java.util.zip.ZipFile(installer.toFile())) {
            var entry = zip.getEntry("install_profile.json");
            if (entry == null) {
                return null;
            }
            try (var in = zip.getInputStream(entry)) {
                return com.google.gson.JsonParser.parseString(
                        new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /* ---------------- processor ---------------- */

    private static void runProcessor(Path gameDir, JsonObject proc, Map<String, String> vars,
                                     int index, int total, LoaderInstaller.Progress p)
            throws IOException {
        String jarCoord = proc.has("jar") ? proc.get("jar").getAsString() : "";
        Path jarPath = gameDir.resolve("libraries").resolve(mavenPath(jarCoord));
        if (!Files.isRegularFile(jarPath)) {
            throw new IOException("安装组件缺失：" + jarCoord);
        }
        String mainClass;
        try (java.util.jar.JarFile jf = new java.util.jar.JarFile(jarPath.toFile())) {
            mainClass = jf.getManifest() == null ? null
                    : jf.getManifest().getMainAttributes().getValue("Main-Class");
        }
        if (mainClass == null || mainClass.isBlank()) {
            throw new IOException("安装组件没有 Main-Class：" + jarPath);
        }

        List<String> cp = new ArrayList<>();
        if (proc.has("classpath")) {
            for (JsonElement c : proc.getAsJsonArray("classpath")) {
                cp.add(gameDir.resolve("libraries")
                        .resolve(mavenPath(c.getAsString())).toString());
            }
        }
        cp.add(jarPath.toString());

        List<String> cmd = new ArrayList<>();
        cmd.add(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString());
        cmd.add("-cp");
        cmd.add(String.join(";", cp));
        cmd.add(mainClass);
        if (proc.has("args")) {
            for (JsonElement a : proc.getAsJsonArray("args")) {
                cmd.add(arg(a.getAsString(), vars, gameDir));
            }
        }
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process proc2 = pb.start();
        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(proc2.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append('\n');
            }
        }
        int code;
        try {
            code = proc2.waitFor();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("安装被中断", ie);
        }
        if (code != 0) {
            String tail = out.length() > 400 ? out.substring(out.length() - 400) : out.toString();
            throw new IOException("安装组件退出码 " + code + "：" + tail);
        }
        p.step("执行安装步骤 " + index + "/" + total, 0.75 + 0.2 * index / Math.max(1, total));
    }

    private static boolean containsClient(JsonArray sides) {
        for (JsonElement e : sides) {
            if ("client".equalsIgnoreCase(e.getAsString())) {
                return true;
            }
        }
        return false;
    }

    /** 解析 {VAR} / [maven] / 字面量 */
    private static String arg(String raw, Map<String, String> vars, Path gameDir) {
        String s = raw;
        if (s.startsWith("{") && s.endsWith("}")) {
            return vars.getOrDefault(s.substring(1, s.length() - 1), "");
        }
        if (s.startsWith("[") && s.endsWith("]")) {
            return gameDir.resolve("libraries")
                    .resolve(mavenPath(s.substring(1, s.length() - 1))).toString();
        }
        for (Map.Entry<String, String> e : vars.entrySet()) {
            s = s.replace("{" + e.getKey() + "}", e.getValue());
        }
        return s;
    }

    /** data 里的值：'literal' / [maven] / {VAR} / 以 / 开头表示"安装器 jar 内的文件" */
    private static String resolveValue(String raw, Path gameDir, Path installer, Path vdir) {
        if (raw.startsWith("'") && raw.endsWith("'")) {
            return raw.substring(1, raw.length() - 1);
        }
        // 例："/data/client.lzma" —— 必须先从 installer.jar 里解出来，
        // 否则 processor 会报"系统找不到指定的路径"
        if (raw.startsWith("/")) {
            try {
                String entryName = raw.substring(1);
                Path out = gameDir.resolve(".forge-install").resolve(entryName);
                java.nio.file.Files.createDirectories(out.getParent());
                if (!java.nio.file.Files.isRegularFile(out)) {
                    try (var zip = new java.util.zip.ZipFile(installer.toFile())) {
                        var entry = zip.getEntry(entryName);
                        if (entry == null) {
                            entry = zip.getEntry(raw);
                        }
                        if (entry != null) {
                            try (var in = zip.getInputStream(entry)) {
                                java.nio.file.Files.copy(in, out,
                                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                            }
                        }
                    }
                }
                return out.toAbsolutePath().toString();
            } catch (Exception e) {
                return raw;
            }
        }
        if (raw.startsWith("[") && raw.endsWith("]")) {
            return gameDir.resolve("libraries")
                    .resolve(mavenPath(raw.substring(1, raw.length() - 1))).toString();
        }
        return raw;
    }

    /* ---------------- 工具 ---------------- */

    private static String mavenPath(String coord) {
        if (coord == null || coord.isBlank()) {
            return "";
        }
        String ext = "jar";
        String n = coord;
        int at = n.indexOf('@');
        if (at > 0) {
            ext = n.substring(at + 1);
            n = n.substring(0, at);
        }
        String[] parts = n.split(":");
        if (parts.length < 3) {
            return coord;
        }
        String group = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = parts.length > 3 ? "-" + parts[3] : "";
        return group + "/" + artifact + "/" + version + "/" + artifact + "-" + version
                + classifier + "." + ext;
    }

    private static String mirror(String url) {
        // BMCLAPI 的 /maven 会 302 到不可用节点；files.minecraftforge.net 实测可用
        // 实测：files.minecraftforge.net 可用；NeoForge 的构件在 BMCLAPI maven 有存档
        return url.replace("https://maven.minecraftforge.net",
                        "https://files.minecraftforge.net/maven")
                // NeoForge：官方 CDN 最快（实测 1.2 MB/s），失败再退镜像/BMCLAPI
                .replace("https://maven.neoforged.net/releases",
                        "https://neoforged.forgecdn.net/releases");
    }

    /** 同一构件的备用源（主源失败时依次尝试） */
    private static java.util.List<String> alternates(String url) {
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(url);
        if (url.contains("neoforged.forgecdn.net")) {
            out.add(url.replace("https://neoforged.forgecdn.net/releases",
                    "https://mirror.shenv.top/mc-neoforge"));
            out.add(url.replace("https://neoforged.forgecdn.net/releases",
                    "https://bmclapi2.bangbang93.com/maven"));
        }
        return out;
    }

    private static void download(String url, Path target) throws IOException {
        var conn = (java.net.HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("User-Agent", UA);
        conn.setInstanceFollowRedirects(true);
        try {
            if (conn.getResponseCode() / 100 != 2) {
                throw new IOException("HTTP " + conn.getResponseCode());
            }
            try (InputStream in = conn.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static String read(ZipFile zip, ZipEntry e) throws IOException {
        try (InputStream in = zip.getInputStream(e)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
