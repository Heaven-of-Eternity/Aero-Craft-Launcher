package com.mclauncher.version;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mclauncher.download.DownloadManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 版本管理：扫描本地已安装版本 + 拉取远程版本清单（3.3 官方 + BMCLAPI 双源 + 本地 JSON 缓存 + 过期刷新）。
 */
public class VersionManager {

    private final DownloadManager downloadManager;

    public VersionManager(DownloadManager downloadManager) {
        this.downloadManager = downloadManager;
    }

    /** 扫描本地 versions 目录下已安装的版本（按 id 倒序，继承链合并后填充字段） */
    public List<VersionInfo> scanLocal(Path gameDir) {
        List<VersionInfo> versions = new ArrayList<>();
        Path versionsDir = gameDir.resolve("versions");
        if (!Files.isDirectory(versionsDir)) {
            return versions;
        }

        // 第一遍：收集所有目录名与 json 里的 inheritsFrom，判定哪些只是“被依赖的底座”
        java.util.Set<String> parentIds = new java.util.HashSet<>();
        java.util.List<Path> dirs = new java.util.ArrayList<>();
        try (var stream = Files.list(versionsDir)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                if (dir.getFileName().toString().startsWith(".")) {
                    continue;   // .acl-locks / .trash 等内部目录
                }
                dirs.add(dir);
                String id = dir.getFileName().toString();
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json)) {
                    continue;
                }
                try {
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(json)).getAsJsonObject();
                    if (root.has("inheritsFrom")) {
                        parentIds.add(root.get("inheritsFrom").getAsString());
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (IOException ignored) {
        }

        for (Path dir : dirs) {
            String id = dir.getFileName().toString();
            // 注意：fabric-loader-… / quilt-loader-… 就是"装了 Fabric 的实例"，
            // 之前把它们当成中间产物隐藏，导致"下载完成后不见了"。
            // 加载器实例（如 26.3-forge-66.1.9）继承的原版底包不再单独成卡，
            // 合并显示为一张卡：卡片标题是加载器版本，体积包含父版本。
            // 只作为加载器依赖存在的原版底包不单独成卡（对齐 HMCL）；
            // 用户主动下载过的原版带 .acl-user-installed 标记，仍然显示。
            if (parentIds.contains(id)
                    && !Files.exists(dir.resolve(".acl-user-installed"))) {
                continue;
            }
            // 注意：不能因为"被别的版本继承"就隐藏。
            // 用户主动下载的原版（26.3、1.21.8…）往往正是某个 Fabric/整合包实例的父版本，
            // 隐藏后会出现"下载完成却看不到"的情况。这里只过滤加载器中间目录。
            Path json = dir.resolve(id + ".json");
            versions.add(Files.exists(json)
                    ? parseVersionJson(json, id, gameDir)
                    : new VersionInfo(id, "local"));
        }

        // 3.4 版本语义比较器：数字段 + 正式/快照判断（按版本 id 语义排序）
        versions.sort(Comparator.comparing(VersionInfo::getId,
                VersionComparator.INSTANCE).reversed());
        return versions;
    }

    /** 拉取远程版本清单（release / snapshot / latest 标记，镜像感知） */
    public List<VersionInfo> fetchRemote() throws IOException {
        return fetchRemote(false);
    }

    /** 拉取远程版本清单；forceRefresh=true 强制刷新本地缓存（3.3） */
    public List<VersionInfo> fetchRemote(boolean forceRefresh) throws IOException {
        List<VersionInfo> versions = new ArrayList<>();
        JsonObject manifest = downloadManager.fetchVersionManifest(forceRefresh);
        if (manifest == null) {
            return versions;
        }
        JsonArray arr = manifest.getAsJsonArray("versions");
        for (JsonElement e : arr) {
            JsonObject o = e.getAsJsonObject();
            VersionInfo v = new VersionInfo(o.get("id").getAsString(), o.get("type").getAsString());
            v.setManifestUrl(o.get("url").getAsString());
            versions.add(v);
        }
        JsonObject latest = manifest.getAsJsonObject("latest");
        if (latest != null) {
            versions.add(new VersionInfo(
                    latest.get("release").getAsString() + " (latest-release)", "latest"));
            versions.add(new VersionInfo(
                    latest.get("snapshot").getAsString() + " (latest-snapshot)", "latest"));
        }
        return versions;
    }

    /** 解析本地版本 json（versions/{id}/{id}.json，含本地继承链合并） */
    public VersionInfo parseVersionJson(Path jsonPath, String id) {
        return parseVersionJson(jsonPath, id, null);
    }

    /** 解析本地版本 json；gameDir 非空时执行继承链合并（3.2） */
    public VersionInfo parseVersionJson(Path jsonPath, String id, Path gameDir) {
        VersionInfo info = new VersionInfo(id, "local");
        try {
            JsonObject root = JsonParser.parseString(
                    Files.readString(jsonPath, StandardCharsets.UTF_8)).getAsJsonObject();
            if (gameDir != null) {
                root = resolveChain(root, pid -> loadLocalParent(gameDir, pid));
            }
            fillInfo(info, root);
        } catch (Exception ignored) {
            // 解析失败保留默认字段
        }
        return info;
    }

    /** 解析远程版本 json（manifest 中 url 指向的完整 json，含继承链合并） */
    public VersionInfo parseVersionJsonUrl(String url) throws IOException {
        JsonObject root = downloadManager.fetchJson(url);
        root = resolveChain(root, downloadManager::fetchVersionJson);
        VersionInfo info = new VersionInfo(
                root.get("id").getAsString(),
                root.get("type").getAsString());
        fillInfo(info, root);
        return info;
    }

    /** 3.2 继承链合并：递归合并 inheritsFrom 链上的 libraries/arguments/assets */
    private JsonObject resolveChain(JsonObject root,
                                    ChainFetcher fetcher) throws IOException {
        return VersionChain.resolve(root, fetcher::fetch);
    }

    private interface ChainFetcher {
        JsonObject fetch(String id) throws IOException;
    }

    /** 从本地 versions 目录读取父版本 json（不存在返回空对象以终止链） */
    private JsonObject loadLocalParent(Path gameDir, String parentId) {
        Path parentJson = gameDir.resolve("versions").resolve(parentId)
                .resolve(parentId + ".json");
        if (!Files.isRegularFile(parentJson)) {
            return new JsonObject();
        }
        try {
            return JsonParser.parseString(
                    Files.readString(parentJson, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    /** 根据 id 定位本地版本 */
    public Optional<VersionInfo> findLocal(Path gameDir, String id) {
        return scanLocal(gameDir).stream()
                .filter(v -> v.getId().equals(id))
                .findFirst();
    }

    /** 删除本地版本目录 versions/{id}/（jar/json 等全部文件，不涉及共享 libraries）。
     * 调用方须先弹确认提示。返回是否实际删除。
     */
    public boolean deleteLocal(Path gameDir, String id) {
        Path versionDir = gameDir.resolve("versions").resolve(id);
        if (!Files.isDirectory(versionDir)) {
            return false;
        }
        try (var stream = Files.walk(versionDir)) {
            // 先删子文件/子目录，最后删根目录
            stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // 单个文件删除失败时继续尝试其余文件
                }
            });
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** 抽取官方 version json 的核心字段（含继承链合并后的 libraries） */
    private void fillInfo(VersionInfo info, JsonObject root) {
        if (root.has("mainClass")) {
            info.setMainClass(root.get("mainClass").getAsString());
        }
        if (root.has("assets")) {
            info.setAssetsVersion(root.get("assets").getAsString());
        }
        if (root.has("assetIndex")) {
            info.setAssetIndex(root.getAsJsonObject("assetIndex").get("id").getAsString());
        }
        if (root.has("downloads") && root.getAsJsonObject("downloads").has("client")) {
            info.setClientUrl(root.getAsJsonObject("downloads")
                    .getAsJsonObject("client").get("url").getAsString());
        }
        if (root.has("javaVersion")) {
            info.setJavaVersion(root.getAsJsonObject("javaVersion")
                    .get("majorVersion").getAsString());
        }
        // 3.2：继承链合并后的 libraries（rules 已过滤）
        if (root.has("libraries")) {
            info.addLibraries(VersionChain.parseLibraries(
                    root, RuleEvaluator.OsInfo.current()));
        }
    }
}
