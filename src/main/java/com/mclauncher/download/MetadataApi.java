package com.mclauncher.download;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * HMCL 下载元数据（zkitefly/metadata）：目前用于 Forge 安装。
 * 索引按 MC 版本列出所有构建号与安装器地址，缓存 24 小时。
 */
public final class MetadataApi {

    public static final String FORGE_INDEX_URL =
            "https://hmcl-dev.github.io/metadata/forge/index.json";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static JsonObject cached;
    private static long cachedAt;

    private MetadataApi() {
    }

    /** 某个 Forge 构建 */
    public record ForgeBuild(String version, String mcVersion, int build, String installerUrl) {
    }

    /** 拉取（或读缓存）Forge 索引 */
    public static synchronized JsonObject forgeIndex() throws Exception {
        long now = System.currentTimeMillis();
        if (cached != null && now - cachedAt < Duration.ofHours(24).toMillis()) {
            return cached;
        }
        Path disk = com.mclauncher.CachePaths.sub("metadata").resolve("forge-index.json");
        try {
            if (Files.isRegularFile(disk)
                    && now - Files.getLastModifiedTime(disk).toMillis()
                    < Duration.ofHours(24).toMillis()) {
                cached = JsonParser.parseString(Files.readString(disk)).getAsJsonObject();
                cachedAt = now;
                return cached;
            }
        } catch (Exception ignored) {
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(FORGE_INDEX_URL))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION)
                .GET().build();
        HttpResponse<String> resp = HTTP.send(req,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() / 100 != 2) {
            throw new java.io.IOException("Forge 元数据请求失败: HTTP " + resp.statusCode());
        }
        JsonObject index = JsonParser.parseString(resp.body()).getAsJsonObject();
        Files.writeString(disk, resp.body());
        cached = index;
        cachedAt = now;
        return index;
    }

    /** 指定 MC 版本可用的 Forge 构建（构建号从新到旧） */
    public static List<ForgeBuild> forgeBuilds(String mcVersion) throws Exception {
        JsonObject index = forgeIndex();
        String webpath = index.get("webpath").getAsString();
        JsonObject numbers = index.getAsJsonObject("number");
        List<ForgeBuild> builds = new ArrayList<>();
        for (var entry : numbers.entrySet()) {
            JsonObject obj = entry.getValue().getAsJsonObject();
            if (!mcVersion.equals(obj.has("mcversion") ? obj.get("mcversion").getAsString() : "")) {
                continue;
            }
            String version = obj.get("version").getAsString();
            int build = obj.get("build").getAsInt();
            // Forge maven 路径规则：<mc>-<forge>/forge-<mc>-<forge>-installer.jar
            String full = mcVersion + "-" + version;
            String url = "https://maven.minecraftforge.net/net/minecraftforge/forge/"
                    + full + "/forge-" + full + "-installer.jar";
            builds.add(new ForgeBuild(version, mcVersion, build, url));
        }
        builds.sort(Comparator.comparingInt(ForgeBuild::build).reversed());
        return builds;
    }


    public static final String OPTIFINE_INDEX_URL =
            "https://hmcl-dev.github.io/metadata/optifine/index.json";
    public static final String CLEANROOM_INDEX_URL =
            "https://hmcl-dev.github.io/metadata/cleanroom/index.json";

    /** OptiFine 构建 */
    public record OptiFineFile(String name, String mcVersion, String filename, String forge) {
    }

    /** 某 MC 版本可用的 OptiFine 版本（含下载地址候选） */
    public static List<OptiFineFile> optifineFor(String mcVersion) throws Exception {
        JsonObject index = cachedIndex("optifine-index.json", OPTIFINE_INDEX_URL);
        JsonArray files = index.getAsJsonArray("file");
        List<OptiFineFile> result = new ArrayList<>();
        for (var el : files) {
            JsonObject o = el.getAsJsonObject();
            if (!mcVersion.equals(o.has("mcversion") ? o.get("mcversion").getAsString() : "")) {
                continue;
            }
            result.add(new OptiFineFile(
                    o.has("name") ? o.get("name").getAsString() : "",
                    mcVersion,
                    o.has("filename") ? o.get("filename").getAsString() : "",
                    o.has("forge") ? o.get("forge").getAsString() : ""));
        }
        return result;
    }

    /** OptiFine 下载地址候选（官方站 + 社区镜像） */
    public static List<String> optifineUrls(String filename) {
        List<String> urls = new ArrayList<>();
        urls.add("https://of-302v.zkitefly.eu.org/file/" + filename);
        urls.add("https://of-302-cf.8mi.edu.pl/file/" + filename);
        urls.add("https://optifine.net/downloadx?f=" + filename);
        return urls;
    }

    /** Cleanroom 版本名列表 */
    public static List<String> cleanroomVersions() throws Exception {
        JsonArray arr = cachedIndexArray("cleanroom-index.json", CLEANROOM_INDEX_URL);
        List<String> names = new ArrayList<>();
        for (var el : arr) {
            if (el.isJsonObject() && el.getAsJsonObject().has("name")) {
                names.add(el.getAsJsonObject().get("name").getAsString());
            }
        }
        return names;
    }

    private static JsonArray wrapArray(com.google.gson.JsonElement parsed) {
        if (parsed.isJsonArray()) {
            return parsed.getAsJsonArray();
        }
        JsonArray arr = new JsonArray();
        arr.add(parsed);
        return arr;
    }

    /** 通用索引缓存（24h） */
    private static JsonObject cachedIndex(String cacheName, String url) throws Exception {
        var el = cachedIndexArray(cacheName, url);
        return el.isEmpty() ? new JsonObject() : el.get(0).getAsJsonObject();
    }

    private static JsonArray cachedIndexArray(String cacheName, String url) throws Exception {
        Path disk = com.mclauncher.CachePaths.sub("metadata").resolve(cacheName);
        long now = System.currentTimeMillis();
        try {
            if (Files.isRegularFile(disk)
                    && now - Files.getLastModifiedTime(disk).toMillis()
                    < Duration.ofHours(24).toMillis()) {
                String text = Files.readString(disk);
                var parsed = JsonParser.parseString(text);
                return wrapArray(parsed);
            }
        } catch (Exception ignored) {
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .header("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION)
                .GET().build();
        HttpResponse<String> resp = HTTP.send(req,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() / 100 != 2) {
            throw new java.io.IOException("元数据请求失败: HTTP " + resp.statusCode());
        }
        Files.writeString(disk, resp.body());
        var parsed = JsonParser.parseString(resp.body());
        return wrapArray(parsed);
    }

    /** MC 版本是否支持 Forge */
    public static boolean supportsForge(String mcVersion) {
        try {
            return !forgeBuilds(mcVersion).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }
}
