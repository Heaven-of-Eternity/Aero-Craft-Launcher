package com.mclauncher.download;

import com.mclauncher.AppInfo;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Modrinth API 客户端（仅 Modrinth 源）。
 * <p>
 * 提供：搜索（project_type / versions facet + index 排序 + 分页）、
 * 取项目最新稳定版下载文件（files[0].url）、图标 CDN URL 拼接。
 * 全部为同步方法，调用方负责放入后台线程。
 */
public final class ModrinthApi {

    public static final String USER_AGENT = AppInfo.ID + "/" + AppInfo.VERSION;

    /** MCIM 镜像（mod.mcimirror.top/modrinth 对应 api.modrinth.com） */
    public static final String API_MIRROR = "https://mod.mcimirror.top/modrinth";
    public static final String CDN_MIRROR = "https://mod.mcimirror.top";
    private static final String API_OFFICIAL = "https://api.modrinth.com";
    private static final String CDN_OFFICIAL = "https://cdn.modrinth.com";
    private static String searchUrl() {
        return (ApiMirror.isEnabled() ? API_MIRROR : API_OFFICIAL) + "/v2/search";
    }

    private static String versionsUrl(String id) {
        return (ApiMirror.isEnabled() ? API_MIRROR : API_OFFICIAL)
                + "/v2/project/" + id + "/version";
    }
    private static final String CDN_URL = CDN_MIRROR + "/data/%s/%s";

    private ModrinthApi() {
    }

    /** 进程内缓存：同一个项目反复进入详情页时不再重复请求 */
    private static final java.util.concurrent.ConcurrentHashMap<String, Project> PROJECT_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, List<ModVersion>> VERSIONS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 搜索命中项：iconUrl 为归一化 PNG 地址，rawIconUrl 为接口原始 icon_url（可能为 WebP） */
    public record Hit(String projectId, String title, String description,
                      String iconUrl, String rawIconUrl, String author, long downloads,
                      String dateModified, List<String> categories) {
    }

    /** 搜索结果：命中列表 + 总数（用于分页） */
    public record SearchResult(List<Hit> hits, long totalHits) {
    }

    /** 可下载文件信息 */
    public record DownloadFile(String url, String filename, long size) {
    }

    /** 依赖声明：type 为 required / optional / incompatible / embedded */
    public record Dep(String projectId, String versionId, String type) {
    }

    /** 单个可下载版本 */
    public record ModVersion(String id, String name, String versionNumber, String versionType,
                             List<String> gameVersions, List<String> loaders, String datePublished,
                             String fileName, String fileUrl, long fileSize, List<Dep> dependencies,
                             int downloads) {
    }

    /** 项目基础信息 */
    public record Project(String id, String slug, String title, String description, String iconUrl,
                          List<String> categories, List<String> loaders) {
    }

    /**
     * 搜索项目。
     *
     * @param query       关键词（可为空字符串，空时返回热门）
     * @param projectType project_type：mod / resourcepack / shaderpack / world
     * @param mcVersion   Minecraft 版本号（如 1.21），为空则不加 versions facet
     * @param index       排序：relevance / downloads / updated / title / author
     * @param page        页码（从 1 开始）
     * @param limit       每页条数
     */
    public static SearchResult search(String query, String projectType,
                                      String mcVersion, String index,
                                      int page, int limit) throws IOException {
        StringBuilder facets = new StringBuilder();
        facets.append("[[\"project_type:").append(projectType).append("\"]");
        if (mcVersion != null && !mcVersion.isBlank()) {
            facets.append(",[\"versions:").append(mcVersion).append("\"]");
        }
        facets.append("]");
        String url = searchUrl()
                + "?query=" + urlEncode(query == null ? "" : query)
                + "&facets=" + urlEncode(facets.toString())
                + "&index=" + urlEncode(index == null ? "relevance" : index)
                + "&limit=" + limit
                + "&offset=" + ((page - 1) * limit);
        JsonObject obj = getJson(url);
        long total = obj.has("total_hits") && !obj.get("total_hits").isJsonNull()
                ? obj.get("total_hits").getAsLong() : 0L;
        List<Hit> hits = new ArrayList<>();
        JsonArray arr = obj.has("hits") ? obj.getAsJsonArray("hits") : null;
        if (arr != null) {
            for (JsonElement e : arr) {
                JsonObject h = e.getAsJsonObject();
                String projectId = str(h, "project_id");
                List<String> cats = new ArrayList<>();
                JsonArray c = h.has("categories") ? h.getAsJsonArray("categories") : null;
                if (c != null) {
                    for (JsonElement ce : c) {
                        cats.add(ce.getAsString());
                    }
                }
                // JavaFX 21 的 Image 不支持 WebP 解码，而 Modrinth 返回的 icon_url
                // 绝大多数是 {hash}_96.webp 缩略图，直接使用会导致加载失败落灰色占位。
                // 统一归一化为标准 PNG 图标地址（实测返回 200 且为有效 PNG，可直接解码）。
                String rawIcon = str(h, "icon_url");
                String fullIcon = (projectId != null && !projectId.isBlank())
                        ? String.format(CDN_URL, projectId, "icon.png") : null;
                hits.add(new Hit(projectId, str(h, "title"), str(h, "description"),
                        fullIcon, rawIcon, str(h, "author"),
                        h.has("downloads") && !h.get("downloads").isJsonNull()
                                ? h.get("downloads").getAsLong() : 0L,
                        str(h, "date_modified"), cats));
            }
        }
        return new SearchResult(hits, total);
    }

    /**
     * 取项目最新稳定（release）版本的可下载文件；无 release 版本时回退到版本列表第一个。
     *
     * @param projectIdOrSlug 项目 id 或 slug
     * @return 可下载文件；版本列表为空或 files 为空时返回 null
     */
    /** 按实例的 MC 版本挑文件：避免给 26.3 的实例下 mc26.2 的构建 */
    public static DownloadFile latestReleaseFileFor(String projectIdOrSlug, String mcVersion)
            throws IOException {
        return latestReleaseFileFor(projectIdOrSlug, mcVersion, null);
    }

    /** 指定 MC 版本 + 加载器（fabric/forge/neoforge/quilt），避免给 Fabric 实例下 NeoForge 构建 */
    public static DownloadFile latestReleaseFileFor(String projectIdOrSlug, String mcVersion,
                                                    String loader) throws IOException {
        if (mcVersion == null || mcVersion.isBlank()) {
            return latestReleaseFile(projectIdOrSlug);
        }
        // 不要用 String.format 拼：URL 编码后的 "%5B%22…" 会被当成格式说明符
        // （曾抛 IllegalFormatPrecisionException: 3）
        String auto = versionsUrl("__PROJECT__");
        String url = auto.replace("__PROJECT__", urlEncode(projectIdOrSlug))
                + "?game_versions=" + urlEncode("[\"" + mcVersion + "\"]");
        if (loader != null && !loader.isBlank()) {
            url += "&loaders=" + urlEncode("[\"" + loader + "\"]");
        }
        JsonArray arr = getJsonArray(url);
        if (arr == null || arr.isEmpty()) {
            // 不能退回"最新版本"：那会给 Fabric 实例装 NeoForge 构建
            return null;
        }
        DownloadFile best = null;
        DownloadFile anyType = null;
        for (JsonElement e : arr) {
            JsonObject v = e.getAsJsonObject();
            if (!v.has("files") || !v.get("files").isJsonArray()
                    || v.getAsJsonArray("files").isEmpty()) {
                continue;
            }
            JsonObject f0 = v.getAsJsonArray("files").get(0).getAsJsonObject();
            DownloadFile file = new DownloadFile(str(f0, "url"), str(f0, "filename"),
                    f0.has("size") && !f0.get("size").isJsonNull()
                            ? f0.get("size").getAsLong() : 0L);
            // 再用文件名兜底校验一次加载器，防止接口返回混杂构建
            boolean loaderOk = true;
            if (loader != null && !loader.isBlank()) {
                String fn = file.filename() == null ? "" : file.filename().toLowerCase(java.util.Locale.ROOT);
                loaderOk = switch (loader.toLowerCase(java.util.Locale.ROOT)) {
                    case "fabric" -> !fn.contains("forge") && !fn.contains("neoforge");
                    case "quilt" -> !fn.contains("forge") || fn.contains("quilt");
                    case "forge" -> fn.contains("forge") && !fn.contains("neoforge");
                    case "neoforge" -> fn.contains("neoforge");
                    default -> true;
                };
            }
            if (!loaderOk) {
                continue;
            }
            if ("release".equals(str(v, "version_type"))) {
                // 取版本号最大的 release，不能直接取数组第一个（API 按时间排序）
                if (best == null || versionScore(str(v, "version_number"))
                        > versionScore(best.filename())) {
                    best = file;
                }
            }
            if (anyType == null || versionScore(str(v, "version_number"))
                    > versionScore(anyType.filename())) {
                anyType = file;
            }
        }
        // 没有正式版时退回同加载器的测试版，而不是"任意最新版"
        if (best == null) {
            best = anyType;
        }
        // 同样不再回退：没有对应加载器的正式版就返回 null，让调用方提示"没有适配版本"
        return best;
    }

    /** 用文件名里的版本号打分，用于比较新旧（仅数字段，够用） */
    private static long versionScore(String name) {
        if (name == null) {
            return 0;
        }
        var m = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)+)").matcher(name);
        if (!m.find()) {
            return 0;
        }
        long score = 0;
        for (String part : m.group(1).split("\\.")) {
            score = score * 1000 + Integer.parseInt(part);
        }
        return score;
    }

    public static DownloadFile latestReleaseFile(String projectIdOrSlug) throws IOException {
        JsonArray arr = getJsonArray(String.format(versionsUrl("%s"), urlEncode(projectIdOrSlug)));
        if (arr == null || arr.isEmpty()) {
            return null;
        }
        JsonObject release = null;
        for (JsonElement e : arr) {
            JsonObject v = e.getAsJsonObject();
            if ("release".equals(str(v, "version_type"))) {
                release = v;
                break;
            }
        }
        JsonObject chosen = release != null ? release : arr.get(0).getAsJsonObject();
        JsonArray files = chosen.has("files") ? chosen.getAsJsonArray("files") : null;
        if (files == null || files.isEmpty()) {
            return null;
        }
        JsonObject f0 = files.get(0).getAsJsonObject();
        return new DownloadFile(str(f0, "url"), str(f0, "filename"),
                f0.has("size") && !f0.get("size").isJsonNull() ? f0.get("size").getAsLong() : 0L);
    }


    /** 取项目的全部版本（按发布时间倒序由调用方决定展示顺序） */
    public static List<ModVersion> versions(String projectIdOrSlug) throws IOException {
        List<ModVersion> cached = VERSIONS_CACHE.get(projectIdOrSlug);
        if (cached != null) {
            return cached;
        }
        JsonArray arr = getJsonArray(String.format(versionsUrl("%s"), urlEncode(projectIdOrSlug)));
        List<ModVersion> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (JsonElement e : arr) {
            JsonObject v = e.getAsJsonObject();
            List<String> gameVersions = new ArrayList<>();
            if (v.has("game_versions") && v.get("game_versions").isJsonArray()) {
                for (JsonElement g : v.getAsJsonArray("game_versions")) {
                    gameVersions.add(g.getAsString());
                }
            }
            List<String> loaders = new ArrayList<>();
            if (v.has("loaders") && v.get("loaders").isJsonArray()) {
                for (JsonElement g : v.getAsJsonArray("loaders")) {
                    loaders.add(g.getAsString());
                }
            }
            List<Dep> deps = new ArrayList<>();
            if (v.has("dependencies") && v.get("dependencies").isJsonArray()) {
                for (JsonElement d : v.getAsJsonArray("dependencies")) {
                    JsonObject o = d.getAsJsonObject();
                    deps.add(new Dep(str(o, "project_id"), str(o, "version_id"),
                            str(o, "dependency_type")));
                }
            }
            String fileName = null;
            String fileUrl = null;
            long size = 0;
            if (v.has("files") && v.get("files").isJsonArray() && !v.getAsJsonArray("files").isEmpty()) {
                JsonObject primary = null;
                for (JsonElement f : v.getAsJsonArray("files")) {
                    JsonObject fo = f.getAsJsonObject();
                    if (primary == null || (fo.has("primary") && fo.get("primary").getAsBoolean())) {
                        primary = fo;
                    }
                }
                fileName = str(primary, "filename");
                fileUrl = str(primary, "url");
                size = primary.has("size") && !primary.get("size").isJsonNull()
                        ? primary.get("size").getAsLong() : 0L;
            }
            out.add(new ModVersion(
                    str(v, "id"), str(v, "name"), str(v, "version_number"),
                    str(v, "version_type"), gameVersions, loaders, str(v, "date_published"),
                    fileName, fileUrl, size, deps,
                    v.has("downloads") && !v.get("downloads").isJsonNull()
                            ? v.get("downloads").getAsInt() : 0));
        }
        if (!out.isEmpty()) {
            VERSIONS_CACHE.put(projectIdOrSlug, out);
        }
        return out;
    }

    /** 取项目基础信息（标题、简介、图标） */
    /**
     * 批量按 id/slug 查项目（Modrinth 支持 ?ids=[...]），一次请求解析几十个图标。
     *
     * @return 小写 id/slug → 项目
     */
    public static java.util.Map<String, Project> projectsByIds(java.util.List<String> ids) {
        java.util.Map<String, Project> out = new java.util.HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return out;
        }
        // 先吃内存缓存，只对未缓存的 id 发请求（下载后刷新依赖几乎瞬时）
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String id : ids) {
            Project cached = PROJECT_CACHE.get(id);
            if (cached != null) {
                out.put(cached.id().toLowerCase(java.util.Locale.ROOT), cached);
                if (cached.slug() != null) {
                    out.put(cached.slug().toLowerCase(java.util.Locale.ROOT), cached);
                }
            } else {
                missing.add(id);
            }
        }
        if (missing.isEmpty()) {
            return out;
        }
        for (int from = 0; from < missing.size(); from += 50) {
            int to = Math.min(missing.size(), from + 50);
            java.util.List<String> chunk = missing.subList(from, to);
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) {
                    json.append(',');
                }
                json.append('"').append(chunk.get(i).replace("\"", "")).append('"');
            }
            json.append(']');
            try {
                JsonArray arr = getJsonArray(API_MIRROR + "/v2/projects?ids="
                        + urlEncode(json.toString()));
                if (arr == null) {
                    continue;
                }
                for (JsonElement e : arr) {
                    com.google.gson.JsonObject o = e.getAsJsonObject();
                    String pid = str(o, "id");
                    String pslug = str(o, "slug");
                    String picon = str(o, "icon_url");
                    if (pid == null || pid.isBlank()) {
                        continue;
                    }
                    Project pr = new Project(pid, pslug, str(o, "title"),
                            str(o, "description"), picon,
                            java.util.List.of(), java.util.List.of());
                    if (pr != null) {
                        PROJECT_CACHE.putIfAbsent(pr.id(), pr);
                        out.put(pr.id().toLowerCase(java.util.Locale.ROOT), pr);
                        if (pr.slug() != null) {
                            out.put(pr.slug().toLowerCase(java.util.Locale.ROOT), pr);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** 一次搜索直接拿首条结果的图标 URL（比先查项目再查图标少一次请求） */
    public static String searchIconUrl(String query, String mcVersion) {
        return searchIconUrl(query, mcVersion, "mod");
    }

    /** 按项目类型找图标：光影 shader / 资源包 resourcepack / 数据包 datapack / 整合包 modpack */
    public static String searchIconUrl(String query, String mcVersion, String projectType) {
        String direct = searchIconUrlOnce(query, mcVersion, projectType);
        if (direct != null) {
            return direct;
        }
        // 文件名里的版本号会让搜索直接 0 结果（BSL_v10.1.5 → 无命中），剥掉数字与版本前缀
        String cleaned = cleanQuery(query);
        if (!cleaned.isBlank() && !cleaned.equals(query)) {
            String found = searchIconUrlOnce(cleaned, mcVersion, projectType);
            if (found != null) {
                return found;
            }
            // 再退一步：只用第一个词（photon_v1.3b → photon）
            int space = cleaned.indexOf(' ');
            if (space > 0) {
                return searchIconUrlOnce(cleaned.substring(0, space), mcVersion, projectType);
            }
        }
        return null;
    }


    /** 去掉文件名里的数字与版本段，保留可搜索的英文名（BSL_v10.1.5 → BSL，XxxYyy → Xxx Yyy）。 */
    private static String cleanQuery(String query) {
        if (query == null) {
            return "";
        }
        StringBuilder letters = new StringBuilder();
        char prev = 0;
        for (char ch : query.toCharArray()) {
            if (Character.isLetter(ch)) {
                // 驼峰拆词：ComplementaryReimagined → Complementary Reimagined
                if (Character.isUpperCase(ch) && Character.isLowerCase(prev)) {
                    letters.append(' ');
                }
                letters.append(ch);
                prev = ch;
            } else {
                if (ch == '-' || ch == '_' || ch == ' ' || ch == '(' || ch == ')') {
                    letters.append(' ');
                }
                prev = 0;
            }
        }
        StringBuilder out = new StringBuilder();
        for (String token : letters.toString().trim().split(" +")) {
            if (token.isBlank() || token.length() == 1) {
                continue;
            }
            String lower = token.toLowerCase();
            if (lower.equals("beta") || lower.equals("alpha") || lower.equals("pre")
                    || lower.equals("preview") || lower.equals("release")) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(token);
        }
        return out.toString().trim();
    }

    private static String searchIconUrlOnce(String query, String mcVersion, String projectType) {
        if (query == null || query.isBlank()) {
            return null;
        }
        try {
            SearchResult sr = search(query,
                    projectType == null || projectType.isBlank() ? "mod" : projectType,
                    mcVersion, "relevance", 1, 1);
            for (Hit h : sr.hits()) {
                // 带 hash 的原始地址才可靠：/data/<id>/icon.png 在镜像上会 400
                if (h.rawIconUrl() != null && !h.rawIconUrl().isBlank()) {
                    return rewriteCdn(h.rawIconUrl());
                }
                if (h.iconUrl() != null && !h.iconUrl().isBlank()) {
                    return h.iconUrl();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * 按 modId 找项目图标（缺少前置列表用）：先当项目 id/slug 查，失败再搜索。
     *
     * @return 图标 URL，找不到返回 null
     */
    public static String resolveIconUrl(String modId, String mcVersion) {
        if (modId == null || modId.isBlank()) {
            return null;
        }
        try {
            Project p = project(modId);
            if (p != null && p.iconUrl() != null && !p.iconUrl().isBlank()) {
                return p.iconUrl();
            }
        } catch (Exception ignored) {
        }
        try {
            SearchResult sr = search(modId, "mod", mcVersion, "relevance", 1, 3);
            for (Hit h : sr.hits()) {
                Project p = project(h.projectId());
                if (p != null && p.iconUrl() != null && !p.iconUrl().isBlank()) {
                    return p.iconUrl();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static Project project(String projectIdOrSlug) throws IOException {
        Project cached = PROJECT_CACHE.get(projectIdOrSlug);
        if (cached != null) {
            return cached;
        }
        JsonObject o = getJson(ApiMirror.rewrite("https://api.modrinth.com/v2/project/"
                    + urlEncode(projectIdOrSlug)));
        String icon = str(o, "icon_url");
        List<String> categories = new ArrayList<>();
        if (o.has("categories") && o.get("categories").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("categories")) {
                categories.add(e.getAsString());
            }
        }
        List<String> loaders = new ArrayList<>();
        if (o.has("loaders") && o.get("loaders").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("loaders")) {
                loaders.add(e.getAsString());
            }
        }
        Project project = new Project(str(o, "id"), str(o, "slug"), str(o, "title"),
                str(o, "description"), icon, categories, loaders);
        PROJECT_CACHE.put(projectIdOrSlug, project);
        return project;
    }

    private static JsonObject getJson(String url) throws IOException {
        JsonElement el = get(url);
        return el != null && el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
    }

    private static JsonArray getJsonArray(String url) throws IOException {
        JsonElement el = get(url);
        return el != null && el.isJsonArray() ? el.getAsJsonArray() : null;
    }

    /** 镜像与官方各用一个线程赛跑，谁先返回用谁：镜像慢时不再干等 10~20 秒 */
    private static final java.util.concurrent.ExecutorService RACE_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "modrinth-race");
                t.setDaemon(true);
                return t;
            });

    private static JsonElement get(String urlStr) throws IOException {
        String official = urlStr.replace(API_MIRROR, API_OFFICIAL)
                .replace(CDN_MIRROR, CDN_OFFICIAL);
        boolean hasMirror = !official.equals(urlStr);

        if (!hasMirror) {
            return getOnce(urlStr);
        }
        java.util.concurrent.CompletableFuture<JsonElement> mirror =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return getOnce(urlStr);
                    } catch (Exception e) {
                        return null;
                    }
                }, RACE_POOL);
        java.util.concurrent.CompletableFuture<JsonElement> direct =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return getOnce(official);
                    } catch (Exception e) {
                        return null;
                    }
                }, RACE_POOL);
        try {
            // 先到先得：任一成功即返回，另一个结果丢弃
            java.util.concurrent.CompletableFuture<?> first =
                    java.util.concurrent.CompletableFuture.anyOf(mirror, direct);
            JsonElement result = (JsonElement) first.get(12, java.util.concurrent.TimeUnit.SECONDS);
            if (result != null) {
                return result;
            }
            // anyOf 先返回的是失败路径（null）：等另一个
            JsonElement other = mirror.isDone() ? direct.get() : mirror.get();
            if (other != null) {
                return other;
            }
        } catch (Exception e) {
            // 超时或中断：走串行兜底
        }
        return getOnce(urlStr);
    }

    private static void trace(String line) {
        try {
            java.nio.file.Files.writeString(
                    com.mclauncher.CachePaths.root().resolve("net.log"),
                    System.currentTimeMillis() + " MODRINTH " + line + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    private static JsonElement getOnce(String urlStr) throws IOException {
        HttpURLConnection conn = null;
        trace("GET " + urlStr);
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(4_000);
            conn.setReadTimeout(9_000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "application/json");
            // 版本列表 JSON 有 500KB+，不压缩会明显拖慢详情页；显式要 gzip 可降到 1/10
            conn.setRequestProperty("Accept-Encoding", "gzip");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            String encoding = conn.getContentEncoding();
            try (InputStream raw = conn.getInputStream();
                 InputStream in = encoding != null && encoding.toLowerCase().contains("gzip")
                         ? new java.util.zip.GZIPInputStream(raw) : raw) {
                return JsonParser.parseString(
                        new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** 把官方 CDN 地址改写成镜像地址（图标、下载链接都会用到） */
    public static String rewriteCdn(String url) {
        if (url == null || url.isBlank()) {
            return url;
        }
        if (url.startsWith(CDN_OFFICIAL)) {
            return CDN_MIRROR + url.substring(CDN_OFFICIAL.length());
        }
        if (url.startsWith(API_OFFICIAL)) {
            return API_MIRROR + url.substring(API_OFFICIAL.length());
        }
        return url;
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.has(key) ? o.get(key) : null;
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static String urlEncode(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
