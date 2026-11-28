package com.mclauncher.mod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 本地整合包导入（参考 HMCL 的 zip 整合包安装思路）：
 * 支持 Modrinth .mrpack、CurseForge manifest.json，以及"直接是 mods/ 目录"的普通压缩包。
 * 只处理离线内容（overrides / mods / config 等）；加载器本体仍需在下载页安装。
 */
public final class ModpackImporter {

    /** 整合包内文件下载并发度：模组文件普遍很小，串行等 RTT 才是瓶颈 */
    private static final java.util.concurrent.ExecutorService DL_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(16);

    /** 导入结果 */
    public record Result(String instanceId, Path instanceDir, String packName,
                         String minecraftVersion, String loader, int fileCount,
                         String note) {
    }

    public interface Progress {
        void step(String message, double percent);
    }

    /** 把统一 Task 适配成旧的 Progress 接口，供调用方平滑迁移 */
    public static Progress fromTask(com.mclauncher.core.Task task) {
        return (message, percent) -> {
            if (task == null) {
                return;
            }
            task.setMessage(message);
            task.setProgress(percent);
        };
    }

    private ModpackImporter() {
    }

    public static Result importZip(Path zipFile, Path gameDir, Progress progress) throws IOException {
        return importZip(zipFile, gameDir, progress, null);
    }

    public static Result importZip(Path zipFile, Path gameDir, Progress progress,
                                   String preferredName) throws IOException {
        if (!Files.isRegularFile(zipFile)) {
            throw new IOException("文件不存在：" + zipFile);
        }
        String baseName = zipFile.getFileName().toString().replaceAll("(?i)\\.(mrpack|zip)$", "");
        baseName = baseName.replaceAll("[\\\\/:*?\"<>|]", "-").trim();
        if (baseName.isEmpty()) {
            baseName = "modpack";
        }
        String packSha1 = sha1Of(zipFile);
        // 同一个整合包重复导入时复用现有实例，不再新建
        Path existing = findByPackSha1(gameDir, packSha1);
        if (existing != null) {
            String id = existing.getFileName().toString();
            var meta = readInfo(existing);
            return new Result(id, existing, meta.getOrDefault("name", id),
                    meta.getOrDefault("minecraft", ""), meta.getOrDefault("loader", ""), 0,
                    "该整合包已导入过，复用现有实例");
        }
        // 实例目录：versions/<名字>，重名时加后缀
        Path versions = gameDir.resolve("versions");
        Files.createDirectories(versions);
        String instanceId = baseName;
        int n = 2;
        while (Files.exists(versions.resolve(instanceId))) {
            instanceId = baseName + "-" + n++;
        }
        Path instanceDir = versions.resolve(instanceId);
        // 先验证压缩包，避免失败后留下空实例目录
        try (ZipFile probe = openZip(zipFile)) {
            rejectServerPack(probe);
        } catch (IOException ex) {
            throw ex;
        }
        Files.createDirectories(instanceDir);

        Result result;
        try (ZipFile zip = openZip(zipFile)) {
            extractIcon(zip, instanceDir);
            progress.step("正在读取整合包…", 0.05);
            ZipEntry mrpack = zip.getEntry("modrinth.index.json");
            ZipEntry cfManifest = zip.getEntry("manifest.json");
            ZipEntry mcbbs = zip.getEntry("mcbbs.packmeta");
            ZipEntry serverJson = zip.getEntry("server.json");
            ZipEntry mmc = zip.getEntry("mmc-pack.json");
            if (mrpack != null) {
                result = importModrinth(zip, mrpack, instanceDir, instanceId, progress);
                appendHash(instanceDir, packSha1);
                return result;
            }
            if (cfManifest != null) {
                result = importCurseForge(zip, cfManifest, instanceDir, instanceId, progress);
                appendHash(instanceDir, packSha1);
                return result;
            }
            if (mcbbs != null) {
                result = importMcbbs(zip, mcbbs, instanceDir, instanceId, progress);
                appendHash(instanceDir, packSha1);
                return result;
            }
            if (serverJson != null) {
                result = importMcbbs(zip, serverJson, instanceDir, instanceId, progress);
                appendHash(instanceDir, packSha1);
                return result;
            }
            if (mmc != null) {
                result = importMultiMc(zip, mmc, instanceDir, instanceId, progress);
                appendHash(instanceDir, packSha1);
                return result;
            }
            result = importPlain(zip, instanceDir, instanceId, progress);
            appendHash(instanceDir, packSha1);
            return result;
        } catch (IOException ex) {
            try (var stream = Files.list(instanceDir)) {
                if (stream.findAny().isEmpty()) {
                    Files.deleteIfExists(instanceDir);
                }
            } catch (Exception ignored) {
            }
            throw ex;
        }
    }

    /** 服务端包（有 eula/server.properties/服务端 jar）不能当客户端实例导入 */
    private static void rejectServerPack(ZipFile zip) throws IOException {
        boolean eula = zip.getEntry("eula.txt") != null;
        boolean props = zip.getEntry("server.properties") != null;
        boolean serverJar = zip.getEntry("fabric-server-launch.jar") != null
                || zip.getEntry("server.jar") != null;
        if (eula && props || serverJar) {
            throw new IOException("这是服务端整合包，不能作为客户端实例导入");
        }
    }

    /** 打开 zip：优先 UTF-8，失败后用 GBK / Latin-1 兼容旧压缩工具 */
    public static ZipFile openZip(Path zipFile) throws IOException {
        try {
            return new ZipFile(zipFile.toFile());
        } catch (java.util.zip.ZipException first) {
            for (String charset : new String[]{"GBK", "ISO-8859-1"}) {
                try {
                    return new ZipFile(zipFile.toFile(), java.nio.charset.Charset.forName(charset));
                } catch (Exception ignored) {
                }
            }
            throw first;
        }
    }

    /** 从整合包内抽取封面作为实例图标：icon.png / pack.png（含 overrides 内） */
    private static void extractIcon(ZipFile zip, Path instanceDir) {
        String[] candidates = {"icon.png", "pack.png", "logo.png",
                "overrides/icon.png", "overrides/pack.png"};
        for (String name : candidates) {
            ZipEntry entry = zip.getEntry(name);
            if (entry == null || entry.isDirectory()) {
                continue;
            }
            try (var in = zip.getInputStream(entry)) {
                Files.copy(in, instanceDir.resolve("icon.png"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException ignored) {
            }
        }
    }

    /* ---------------- Modrinth .mrpack ---------------- */
    private static Result importModrinth(ZipFile zip, ZipEntry index, Path instanceDir,
                                         String instanceId, Progress progress) throws IOException {
        JsonObject root = JsonParser.parseString(readEntry(zip, index)).getAsJsonObject();
        String mc = "";
        String loader = "";
        String loaderVersion = "";
        if (root.has("dependencies")) {
            JsonObject deps = root.getAsJsonObject("dependencies");
            if (deps.has("minecraft")) {
                mc = deps.get("minecraft").getAsString();
            }
            if (deps.has("fabric-loader")) {
                loader = "fabric";
                loaderVersion = deps.get("fabric-loader").getAsString();
            } else if (deps.has("quilt-loader")) {
                loader = "quilt";
                loaderVersion = deps.get("quilt-loader").getAsString();
            } else if (deps.has("neoforge")) {
                loader = "neoforge";
                loaderVersion = deps.get("neoforge").getAsString();
            } else if (deps.has("forge")) {
                loader = "forge";
                loaderVersion = deps.get("forge").getAsString();
            }
        }
        String packName = root.has("name") ? root.get("name").getAsString() : instanceId;

        // overrides/ 与 client-overrides/ 直接铺到实例根目录
        progress.step("正在解压 overrides…", 0.15);
        int copied = extractDir(zip, "overrides/", instanceDir);
        copied += extractDir(zip, "client-overrides/", instanceDir);

        // files[]：需要联网下载（模组、资源包等）
        int downloaded = 0;
        int disabledCount = 0;
        int skippedExisting = 0;
        java.util.List<java.util.concurrent.Future<?>> pending = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger dlOk =
                new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger dlDisabled =
                new java.util.concurrent.atomic.AtomicInteger();
        if (root.has("files") && root.getAsJsonArray("files").size() > 0) {
            JsonArray files = root.getAsJsonArray("files");
            int total = files.size();
            int i = 0;
            for (var el : files) {
                JsonObject f = el.getAsJsonObject();
                String path = f.has("path") ? f.get("path").getAsString() : "";
                String url = "";
                if (f.has("downloads")) {
                    JsonArray d = f.getAsJsonArray("downloads");
                    if (!d.isEmpty()) {
                        url = d.get(0).getAsString();
                    }
                }
                i++;
                if (path.isEmpty() || url.isEmpty()) {
                    continue;
                }
                // 按 mrpack 规范：client=unsupported 的文件不该装到客户端
                if (f.has("env") && f.get("env").isJsonObject()) {
                    JsonObject env = f.getAsJsonObject("env");
                    if (env.has("client")
                            && "unsupported".equalsIgnoreCase(env.get("client").getAsString())) {
                        progress.step("跳过仅服务端文件 " + i + "/" + total + "…",
                                0.2 + 0.7 * i / Math.max(1, total));
                        continue;
                    }
                }
                boolean disabled = path.endsWith(".disabled");
                Path target = instanceDir.resolve(path).normalize();
                // 防路径穿越
                if (!target.startsWith(instanceDir.normalize())) {
                    continue;
                }
                // 对齐 HMCL ModManager.hasSimpleMod：无论启用还是 .disabled 变体，
                // 只要已存在就不再覆盖，避免把整合包预置的禁用模组重新下载成启用态
                if (hasSimpleMod(instanceDir.resolve("mods"), target.getFileName().toString())) {
                    skippedExisting++;
                    continue;
                }
                try {
                    Files.createDirectories(target.getParent());
                    final String dlUrl = com.mclauncher.download.ModrinthApi.rewriteCdn(url);
                    final Path dlTarget = target;
                    final boolean isDisabled = disabled;
                    pending.add(DL_POOL.submit(() -> {
                        try {
                            download(dlUrl, dlTarget);
                            if (isDisabled) {
                                dlDisabled.incrementAndGet();
                            } else {
                                dlOk.incrementAndGet();
                            }
                        } catch (Exception ignored) {
                            // 单个文件失败不阻塞整体导入，但要留痕
                            com.mclauncher.AuditLog.write("modpack",
                                    "download failed: " + dlUrl + " -> " + ignored);
                            try {
                                java.nio.file.Files.writeString(
                                        instanceDir.resolve("manual-downloads.txt"),
                                        dlTarget.getFileName() + "	" + dlUrl
                                                + System.lineSeparator(),
                                        java.nio.file.StandardOpenOption.CREATE,
                                        java.nio.file.StandardOpenOption.APPEND);
                            } catch (Exception ignored2) {
                            }
                        }
                    }));
                } catch (Exception ignored) {
                    com.mclauncher.AuditLog.write("modpack",
                            "prepare failed: " + target + " -> " + ignored);
                }
                progress.step("正在下载整合包文件 " + i + "/" + total + "…",
                        0.2 + 0.7 * i / Math.max(1, total));
            }
        }
        for (java.util.concurrent.Future<?> fu : pending) {
            try {
                fu.get();
            } catch (Exception ignored) {
            }
        }
        downloaded += dlOk.get();
        disabledCount += dlDisabled.get();
        writeInfo(instanceDir, packName, mc, loader);
        String loaderNote = installLoader(gameDirOf(instanceDir), instanceId, mc, loader,
                loaderVersion, progress);
        ensureInstanceJson(gameDirOf(instanceDir), instanceId, mc, loader, loaderVersion);
        progress.step("完成", 1.0);
        return new Result(instanceId, instanceDir, packName, mc, loader,
                copied + downloaded,
                (disabledCount > 0 ? "已保留 " + disabledCount + " 个禁用状态的模组；" : "")
                        + loaderNote);
    }

    /* ---------------- CurseForge manifest.json ---------------- */
    private static Result importCurseForge(ZipFile zip, ZipEntry manifest, Path instanceDir,
                                           String instanceId, Progress progress) throws IOException {
        JsonObject root = JsonParser.parseString(readEntry(zip, manifest)).getAsJsonObject();
        String mc = "";
        String loader = "";
        String loaderVersion = "";
        if (root.has("minecraft")) {
            JsonObject m = root.getAsJsonObject("minecraft");
            if (m.has("version")) {
                mc = m.get("version").getAsString();
            }
            if (m.has("modLoaders")) {
                JsonArray arr = m.getAsJsonArray("modLoaders");
                if (!arr.isEmpty()) {
                    String id = arr.get(0).getAsJsonObject().get("id").getAsString();
                    if (id.contains("fabric")) {
                        loader = "fabric";
                        loaderVersion = id.substring(id.indexOf("fabric-") + 7);
                    } else if (id.contains("neoforge")) {
                        loader = "neoforge";
                        loaderVersion = id.substring(id.indexOf("neoforge-") + 9);
                    } else if (id.contains("forge")) {
                        loader = "forge";
                        loaderVersion = id.substring(id.indexOf("forge-") + 6);
                    } else if (id.contains("quilt")) {
                        loader = "quilt";
                        loaderVersion = id.substring(id.indexOf("quilt-") + 6);
                    }
                }
            }
        }
        String packName = root.has("name") ? root.get("name").getAsString() : instanceId;
        progress.step("正在解压 overrides…", 0.15);
        int copied = extractDir(zip, "overrides/", instanceDir);

        // files[]：只有 projectID/fileID，需要逐条查 API 拿下载地址，并按 classId 分目录
        int downloaded = 0;
        int failed = 0;
        if (root.has("files")) {
            JsonArray files = root.getAsJsonArray("files");
            int total = files.size();
            var cf = new com.mclauncher.download.CurseForgeClient("");
            int index = 0;
            for (var el : files) {
                JsonObject f = el.getAsJsonObject();
                String projectId = f.has("projectID") ? f.get("projectID").getAsString() : "";
                String fileId = f.has("fileID") ? f.get("fileID").getAsString() : "";
                index++;
                progress.step("正在下载整合包文件 " + index + "/" + total + "…",
                        0.15 + 0.8 * index / Math.max(1, total));
                if (projectId.isEmpty() || fileId.isEmpty()) {
                    continue;
                }
                try {
                    var meta = cf.fileOf(projectId, fileId);
                    if (meta == null || meta.fileName().isBlank()) {
                        failed++;
                        continue;
                    }
                    String folder = folderOf(cf.classIdOf(projectId));
                    Path target = instanceDir.resolve(folder).resolve(meta.fileName());
                    Files.createDirectories(target.getParent());
                    if (hasSimpleMod(instanceDir.resolve(folder), meta.fileName())) {
                        continue;
                    }
                    String url = meta.downloadUrl();
                    if (url == null || url.isBlank()) {
                        url = forgeCdn(meta.id(), meta.fileName());
                    }
                    // 官方 CDN 换成 MCIM 文件镜像
                    url = url.replace("https://edge.forgecdn.net", "https://mod.mcimirror.top")
                            .replace("https://mediafilez.forgecdn.net", "https://mod.mcimirror.top");
                    download(url, target);
                    downloaded++;
                } catch (Exception ignored) {
                    failed++;
                }
            }
        }
        writeInfo(instanceDir, packName, mc, loader);
        String loaderNote = installLoader(gameDirOf(instanceDir), instanceId, mc, loader,
                loaderVersion, progress);
        progress.step("完成", 1.0);
        String note = failed > 0
                ? "有 " + failed + " 个文件未能下载（可能已删除或需要作者授权）；" + loaderNote
                : loaderNote;
        return new Result(instanceId, instanceDir, packName, mc, loader, copied + downloaded, note);
    }

    /* ---------------- MCBBS / server.json ---------------- */
    private static Result importMcbbs(ZipFile zip, ZipEntry manifest, Path instanceDir,
                                      String instanceId, Progress progress) throws IOException {
        JsonObject root = JsonParser.parseString(readEntry(zip, manifest)).getAsJsonObject();
        String mc = root.has("gameVersion") ? root.get("gameVersion").getAsString() : "";
        String packName = root.has("name") ? root.get("name").getAsString() : instanceId;
        String loader = root.has("loader") ? root.get("loader").getAsString() : "";
        String loaderVersion = root.has("loaderVersion")
                ? root.get("loaderVersion").getAsString() : "";
        progress.step("正在解压 overrides…", 0.15);
        int copied = extractDir(zip, "overrides/", instanceDir);
        writeInfo(instanceDir, packName, mc, loader);
        String loaderNote = mc.isBlank()
                ? "无法从清单读取游戏版本，请手动安装对应版本"
                : installLoader(gameDirOf(instanceDir), instanceId, mc, loader,
                        loaderVersion, progress);
        ensureInstanceJson(gameDirOf(instanceDir), instanceId, mc, loader, loaderVersion);
        progress.step("完成", 1.0);
        return new Result(instanceId, instanceDir, packName, mc, loader, copied,
                loader.isBlank() ? "已导入，但清单未声明加载器，请在下载页安装" : loaderNote);
    }

    /** 若所有条目都在同一个顶层目录下，返回该目录前缀（带 /），否则空串 */
    private static String singleRootPrefix(ZipFile zip) {
        String root = null;
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            String name = e.getName();
            if (name.isEmpty()) {
                continue;
            }
            int slash = name.indexOf('/');
            if (slash <= 0) {
                return "";
            }
            String top = name.substring(0, slash);
            if (root == null) {
                root = top;
            } else if (!root.equals(top)) {
                return "";
            }
        }
        return root == null ? "" : root + "/";
    }

    /* ---------------- MultiMC（mmc-pack.json + .minecraft/） ---------------- */
    private static Result importMultiMc(ZipFile zip, ZipEntry manifest, Path instanceDir,
                                        String instanceId, Progress progress) throws IOException {
        JsonObject root = JsonParser.parseString(readEntry(zip, manifest)).getAsJsonObject();
        String mc = "";
        String loader = "";
        String loaderVersion = "";
        if (root.has("components")) {
            for (var el : root.getAsJsonArray("components")) {
                JsonObject c = el.getAsJsonObject();
                String uid = c.has("uid") ? c.get("uid").getAsString() : "";
                String ver = c.has("version") ? c.get("version").getAsString() : "";
                switch (uid) {
                    case "net.minecraft" -> mc = ver;
                    case "net.fabricmc.fabric-loader" -> {
                        loader = "fabric";
                        loaderVersion = ver;
                    }
                    case "org.quiltmc.quilt-loader" -> {
                        loader = "quilt";
                        loaderVersion = ver;
                    }
                    case "net.minecraftforge" -> {
                        loader = "forge";
                        loaderVersion = ver;
                    }
                    case "net.neoforged" -> {
                        loader = "neoforge";
                        loaderVersion = ver;
                    }
                    default -> {
                    }
                }
            }
        }
        String packName = instanceId;
        ZipEntry cfg = zip.getEntry("instance.cfg");
        if (cfg != null) {
            for (String line : readEntry(zip, cfg).split("\n")) {
                if (line.startsWith("name=")) {
                    packName = line.substring("name=".length()).trim();
                }
            }
        }
        progress.step("正在解压 .minecraft…", 0.15);
        int copied = extractDir(zip, ".minecraft/", instanceDir);
        writeInfo(instanceDir, packName, mc, loader);
        String loaderNote = mc.isBlank()
                ? "无法从 mmc-pack.json 读取 Minecraft 版本"
                : installLoader(gameDirOf(instanceDir), instanceId, mc, loader,
                        loaderVersion, progress);
        ensureInstanceJson(gameDirOf(instanceDir), instanceId, mc, loader, loaderVersion);
        progress.step("完成", 1.0);
        return new Result(instanceId, instanceDir, packName, mc, loader, copied, loaderNote);
    }

    /** 导入完成后补一份可启动的实例 json：指向已安装的加载器版本或原版 */
    static void ensureInstanceJson(Path gameDir, String instanceId, String mc,
                                           String loader, String loaderVersion) {
        try {
            Path instDir = gameDir.resolve("versions").resolve(instanceId);
            Path json = instDir.resolve(instanceId + ".json");
            if (Files.isRegularFile(json) || mc == null || mc.isBlank()) {
                return;
            }
            java.util.List<String> candidates = new java.util.ArrayList<>();
            if (loader != null && !loader.isBlank() && loaderVersion != null
                    && !loaderVersion.isBlank()) {
                candidates.add(loader + "-loader-" + loaderVersion + "-" + mc);
                candidates.add(loader + "-" + loaderVersion + "-" + mc);
            }
            candidates.add(mc);
            String base = null;
            for (String c : candidates) {
                if (Files.isDirectory(gameDir.resolve("versions").resolve(c))) {
                    base = c;
                    break;
                }
            }
            if (base == null) {
                return;
            }
            var root = new com.google.gson.JsonObject();
            root.addProperty("id", instanceId);
            root.addProperty("inheritsFrom", base);
            Files.writeString(json, root.toString());
            com.mclauncher.AuditLog.write("modpack",
                    "instance json created: " + instanceId + " <- " + base);
        } catch (Exception ignored) {
        }
    }

    /* ---------------- 普通 zip（直接含 mods/ 或 .minecraft/） ---------------- */
    private static Result importPlain(ZipFile zip, Path instanceDir, String instanceId,
                                      Progress progress) throws IOException {
        progress.step("正在解压整合包…", 0.2);
        String prefix = singleRootPrefix(zip);
        int copied = extractDir(zip, prefix, instanceDir);
        writeInfo(instanceDir, instanceId, "", "");
        progress.step("完成", 1.0);
        return new Result(instanceId, instanceDir, instanceId, "", "", copied,
                "未检测到整合包清单，已按普通压缩包解压到实例目录");
    }

    /**
     * 对齐 HMCL 的 ModManager.hasSimpleMod：目录里存在同名文件，
     * 或者它带 .disabled 后缀（禁用态），都算"已经有了"。
     */
    private static boolean hasSimpleMod(Path dir, String fileName) {
        if (dir == null || fileName == null || fileName.isBlank()) {
            return false;
        }
        String base = fileName.endsWith(".disabled")
                ? fileName.substring(0, fileName.length() - ".disabled".length())
                : fileName;
        return Files.exists(dir.resolve(base)) || Files.exists(dir.resolve(base + ".disabled"));
    }

    /** classId → 实例内子目录 */
    private static String folderOf(int classId) {
        return switch (classId) {
            case 12 -> "resourcepacks";
            case 6552 -> "shaderpacks";
            case 6945 -> "datapacks";
            case 17 -> "saves";
            default -> "mods";
        };
    }

    /** 没有 downloadUrl 时按 forgecdn 规则拼地址 */
    private static String forgeCdn(String fileId, String fileName) {
        try {
            long id = Long.parseLong(fileId);
            return "https://mod.mcimirror.top/files/" + (id / 1000) + "/" + (id % 1000)
                    + "/" + java.net.URLEncoder.encode(fileName, StandardCharsets.UTF_8)
                    .replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }


    /** 导入收尾：按清单安装加载器并绑定到实例（HMCL 的 GameBuilder 行为） */
    private static String installLoader(Path gameDir, String instanceId, String mc, String loader,
                                        String loaderVersion, Progress progress) {
        if (mc == null || mc.isBlank() || loader == null || loader.isBlank()) {
            return "未能从清单识别加载器，请在下载页手动安装";
        }
        try {
            progress.step("正在安装 " + loader + " " + loaderVersion + "…", 0.86);
            var result = com.mclauncher.version.LoaderInstaller.install(
                    gameDir.toString(), mc, loader,
                    loaderVersion == null || loaderVersion.isBlank() ? null : loaderVersion,
                    (msg, pct) -> progress.step("安装加载器：" + msg, 0.86 + 0.1 * Math.max(0, pct)));
            com.mclauncher.version.LoaderInstaller.bindToInstance(gameDir, instanceId, result);
            // 实例 json 指向加载器版本，避免加载器目录在实例列表里单独露出来
            Path instDir = gameDir.resolve("versions").resolve(instanceId);
            Path instJson = instDir.resolve(instanceId + ".json");
            var root = new com.google.gson.JsonObject();
            root.addProperty("id", instanceId);
            root.addProperty("inheritsFrom", result.versionId());
            Files.writeString(instJson, root.toString());
            progress.step("加载器已安装并绑定", 1.0);
            return "加载器 " + loader + " " + loaderVersion + " 已自动安装并绑定到实例";
        } catch (Exception e) {
            progress.step("加载器安装失败：" + e.getMessage(), 1.0);
            return "加载器安装失败：" + e.getMessage() + "，可在下载页手动安装";
        }
    }

    static String sha1Of(Path file) {
        try (var in = Files.newInputStream(file)) {
            var md = java.security.MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    static java.util.Map<String, String> readInfo(Path instanceDir) {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        Path f = instanceDir.resolve("acl-modpack.txt");
        if (!Files.isRegularFile(f)) {
            return map;
        }
        try {
            for (String line : Files.readAllLines(f)) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    map.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    static void appendHash(Path instanceDir, String sha1) {
        if (sha1 == null || sha1.isBlank()) {
            return;
        }
        try {
            Path f = instanceDir.resolve("acl-modpack.txt");
            String text = Files.isRegularFile(f) ? Files.readString(f) : "";
            if (!text.contains("packsha1=")) {
                Files.writeString(f, text + "packsha1=" + sha1 + "\n");
            }
        } catch (Exception ignored) {
        }
    }

    static Path findByPackSha1(Path gameDir, String sha1) {
        if (sha1 == null || sha1.isBlank()) {
            return null;
        }
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return null;
        }
        try (var stream = Files.list(versions)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                if (sha1.equals(readInfo(dir).get("packsha1"))) {
                    return dir;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 实例目录 → 游戏根目录（实例位于 <gameDir>/versions/<id>） */
    private static Path gameDirOf(Path instanceDir) {
        Path versions = instanceDir.getParent();
        return versions == null ? instanceDir : versions.getParent();
    }

    /* ---------------- 工具 ---------------- */
    private static int extractDir(ZipFile zip, String prefix, Path targetRoot) throws IOException {
        int count = 0;
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            if (e.isDirectory()) {
                continue;
            }
            String name = e.getName().replace('\\', '/');
            if (!prefix.isEmpty() && !name.startsWith(prefix)) {
                continue;
            }
            String rel = name.substring(prefix.length());
            if (rel.isEmpty() || rel.startsWith("META-INF/")) {
                continue;
            }
            Path out = targetRoot.resolve(rel);
            // 防 Zip Slip
            if (!out.normalize().startsWith(targetRoot.normalize())) {
                continue;
            }
            Files.createDirectories(out.getParent());
            try (InputStream in = zip.getInputStream(e)) {
                Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
            }
            count++;
        }
        return count;
    }

    private static void writeInfo(Path instanceDir, String name, String mc, String loader)
            throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("name=").append(name).append('\n');
        sb.append("minecraft=").append(mc == null ? "" : mc).append('\n');
        sb.append("loader=").append(loader == null ? "" : loader).append('\n');
        String id = instanceDir.getFileName().toString();
        Path json = instanceDir.resolve(id + ".json");
        if (!Files.isRegularFile(json) && mc != null && !mc.isBlank()) {
            var root = new com.google.gson.JsonObject();
            root.addProperty("id", id);
            root.addProperty("inheritsFrom", mc);
            Files.writeString(json, root.toString());
        }
        Files.writeString(instanceDir.resolve("acl-modpack.txt"), sb.toString(),
                StandardCharsets.UTF_8);
    }

    private static String readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 整合包内文件下载：流式写入并计入全局速度计（小于 1 MB 的模组文件不需要分段） */
    private static void download(String url, Path target) throws IOException {
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                java.net.URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(60_000);
        conn.setRequestProperty("User-Agent", "ACL/1.0");
        if (conn.getResponseCode() / 100 != 2) {
            throw new IOException("HTTP " + conn.getResponseCode());
        }
        try (InputStream in = conn.getInputStream();
             java.io.OutputStream out = Files.newOutputStream(target,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                     StandardOpenOption.WRITE)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                com.mclauncher.download.SpeedMeter.addBytes(n);
            }
        } finally {
            conn.disconnect();
        }
    }

    /** 读取实例的整合包信息（不存在返回 null） */
    public static Result readInfo(Path instanceDir, String instanceId) {
        Path f = instanceDir.resolve("acl-modpack.txt");
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
            String name = instanceId, mc = "", loader = "";
            for (String line : lines) {
                int i = line.indexOf('=');
                if (i <= 0) {
                    continue;
                }
                String k = line.substring(0, i), v = line.substring(i + 1);
                switch (k) {
                    case "name" -> name = v;
                    case "minecraft" -> mc = v;
                    case "loader" -> loader = v;
                    default -> { }
                }
            }
            return new Result(instanceId, instanceDir, name, mc, loader, 0, "");
        } catch (IOException e) {
            return null;
        }
    }

    /** 支持的扩展名 */
    public static List<String> extensions() {
        return new ArrayList<>(List.of("*.zip", "*.mrpack"));
    }
}
