package com.mclauncher.version;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 版本 JSON 继承链解析（借鉴 PCL 的版本继承语义，对应 Mojang 官方
 * version json 的 {@code inheritsFrom} 字段）。
 * <p>
 * 递归沿 inheritsFrom 链向上合并 libraries / assets / mainClass 等字段，
 * 子版本字段覆盖父版本；libraries 按路径去重（子版本优先）。
 */
public final class VersionChain {

    /** 合并后的库条目（rules 已按当前环境过滤） */
    public record LibraryInfo(String name, String path, String url,
                              String sha1, long size, boolean allowed) {
    }

    /** 父版本 json 获取器（允许受检异常，便于接入网络/文件 IO） */
    @FunctionalInterface
    public interface JsonFetcher {
        JsonObject fetch(String id) throws IOException;
    }

    private VersionChain() {
    }

    /**
     * 合并继承链：返回以 root 为叶子、向上递归合并后的完整版本对象。
     *
     * @param root    当前版本 json
     * @param fetcher 按版本 id 获取父版本 json（本地或远程，由调用方决定）
     */
    public static JsonObject resolve(JsonObject root, JsonFetcher fetcher) throws IOException {
        JsonObject merged = root.deepCopy();
        String parentId = root.has("inheritsFrom")
                ? root.get("inheritsFrom").getAsString() : "";
        if (parentId.isBlank() || fetcher == null) {
            return merged;
        }
        JsonObject parent = fetcher.fetch(parentId);
        if (parent == null) {
            return merged;
        }
        JsonObject resolvedParent = resolve(parent, fetcher);

        // libraries：父在前、子在后，按 path 去重（子覆盖父）
        JsonArray mergedLibraries = new JsonArray();
        Map<String, JsonObject> byPath = new LinkedHashMap<>();
        JsonArray parentLibs = resolvedParent.has("libraries")
                ? resolvedParent.getAsJsonArray("libraries") : new JsonArray();
        for (JsonElement e : parentLibs) {
            byPath.put(libraryKey(e.getAsJsonObject()), e.getAsJsonObject().deepCopy());
        }
        JsonArray childLibs = merged.has("libraries")
                ? merged.getAsJsonArray("libraries") : new JsonArray();
        for (JsonElement e : childLibs) {
            byPath.put(libraryKey(e.getAsJsonObject()), e.getAsJsonObject().deepCopy());
        }
        for (JsonObject lib : byPath.values()) {
            mergedLibraries.add(lib);
        }
        merged.add("libraries", mergedLibraries);

        // 子版本字段覆盖父版本；无子版本字段时继承父值
        inheritIfAbsent(merged, resolvedParent, "mainClass");
        inheritIfAbsent(merged, resolvedParent, "assets");
        inheritIfAbsent(merged, resolvedParent, "javaVersion");
        inheritIfAbsent(merged, resolvedParent, "assetIndex");
        if (!merged.has("downloads") && resolvedParent.has("downloads")) {
            merged.add("downloads", resolvedParent.get("downloads").deepCopy());
        }
        // 记录继承来源（保留原 inheritsFrom 供调试）
        if (resolvedParent.has("id")) {
            merged.addProperty("_inheritsFromChain", resolvedParent.get("id").getAsString());
        }
        return merged;
    }

    /**
     * 去重键：按 group:artifact[:classifier] —— 同一个库的不同版本只保留子版本的那一份。
     *
     * <p>以前按完整 jar 路径去重，父版本 (fabric-loader 0.19.5) 与子版本 (0.20.1) 路径不同，
     * 两份都会进入 classpath，Fabric 启动时报 "duplicate fabric loader classes"。
     */
    private static String libraryKey(JsonObject lib) {
        if (lib.has("name")) {
            String[] parts = lib.get("name").getAsString().split(":");
            if (parts.length >= 2) {
                StringBuilder key = new StringBuilder(parts[0]).append(':').append(parts[1]);
                if (parts.length >= 4) {
                    key.append(':').append(parts[3]);   // classifier 不同的库是不同文件
                }
                return key.toString();
            }
        }
        if (lib.has("downloads") && lib.getAsJsonObject("downloads").has("artifact")) {
            JsonObject art = lib.getAsJsonObject("downloads").getAsJsonObject("artifact");
            if (art.has("path")) {
                return art.get("path").getAsString();
            }
        }
        return lib.toString();
    }

    private static void inheritIfAbsent(JsonObject merged, JsonObject parent, String field) {
        if (!merged.has(field) && parent.has(field)) {
            merged.add(field, parent.get(field).deepCopy());
        }
    }


    /** group:artifact:version[:classifier][@ext] → maven 相对路径 */
    private static String mavenPath(String name) {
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

    /**
     * 解析合并后版本的 libraries 列表（带 rules 过滤）。
     * natives / classifier 条目暂不处理（LWJGL3 起由游戏自行解压）。
     */
    public static List<LibraryInfo> parseLibraries(JsonObject root,
                                                   RuleEvaluator.OsInfo os) {
        List<LibraryInfo> result = new ArrayList<>();
        if (!root.has("libraries")) {
            return result;
        }
        JsonArray libs = root.getAsJsonArray("libraries");
        for (JsonElement e : libs) {
            JsonObject lib = e.getAsJsonObject();
            JsonObject art = null;
            String path = "";
            if (lib.has("downloads") && lib.getAsJsonObject("downloads").has("artifact")) {
                art = lib.getAsJsonObject("downloads").getAsJsonObject("artifact");
                path = art.has("path") ? art.get("path").getAsString() : "";
            }
            if (path.isBlank()) {
                // 有些整合包只写 maven 坐标（没有 downloads 段，如 fabric-loader 条目）：
                // 按坐标推导路径，否则该库会被整条丢掉，classpath 里缺 loader 又会补错版本
                path = mavenPath(lib.has("name") ? lib.get("name").getAsString() : "");
            }
            if (path.isBlank()) {
                continue;
            }
            boolean allowed = true;
            if (lib.has("rules")) {
                allowed = RuleEvaluator.evaluate(
                        lib.get("rules").toString(), os);
            }
            result.add(new LibraryInfo(
                    lib.has("name") ? lib.get("name").getAsString() : path,
                    path,
                    art != null && art.has("url") ? art.get("url").getAsString() : "",
                    art != null && art.has("sha1") ? art.get("sha1").getAsString() : "",
                    art != null && art.has("size") ? art.get("size").getAsLong() : 0L,
                    allowed));
        }
        return result;
    }
}
