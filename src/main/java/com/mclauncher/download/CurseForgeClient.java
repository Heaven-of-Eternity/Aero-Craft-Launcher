package com.mclauncher.download;

import com.mclauncher.AppInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CurseForge 客户端：用户侧零配置访问（不填任何 API Key，切源即搜即得即下）。
 * <p>
 * 公共免 Key 镜像（同构官方 v1，返回 {@code {data:[...], pagination:{...}}}）：
 * <ul>
 *   <li>主镜像 {@code https://mod.mcimirror.top/curseforge/v1}（已实测 200）</li>
 *   <li>兜底镜像 {@code https://api.curse.tools/v1/cf}（可能被 Cloudflare 拦截 403，仅最后兜底）</li>
 *   <li>slug 专用兜底 {@code https://api.cfwidget.com}</li>
 * </ul>
 * API Key 仅为可选项（不提供任何 UI 输入），读取优先级（复刻 HMCL）：
 * <ol>
 *   <li>① JVM 系统属性 {@code -Dhmcl.curseforge.apikey=xxx}（可运行时覆盖）</li>
 *   <li>② jar 内 {@code META-INF/hmcl.curseforge.properties} 属性文件（构建期由
 *       环境变量 {@code CURSEFORGE_API_KEY} 注入，未设置时为空值）</li>
 *   <li>③ 用户旧配置中遗留的 Key（兼容旧字段，UI 已移除输入）</li>
 *   <li>④ 空字符串（无 Key，走镜像）</li>
 * </ol>
 * <p>
 * API 降级链（同一套接口自动降级，客户端无需任何配置）：
 * <ol>
 *   <li>自建代理（可选占位，部署 Cloudflare Worker 后替换地址）</li>
 *   <li>用户 Key 直连官方 {@code https://api.curseforge.com}（仅当存在 Key 时，自动加 X-API-KEY 头）</li>
 *   <li>主镜像 mod.mcimirror.top</li>
 *   <li>兜底镜像 api.curse.tools</li>
 * </ol>
 * 全部失败抛 {@link CurseForgeUnavailableException}；记录 {@link #lastUsedBase()} /
 * {@link #endpoint()} 供诊断，并在日志打印"本次实际走的通道"。
 * <p>
 * 文件下载永不走镜像/代理：优先 API 返回的 downloadUrl；否则按
 * {@code https://mediafilez.forgecdn.net/files/{fileId/1000}/{fileId%1000}/{fileName} }
 * 与 {@code https://edge.forgecdn.net} 同路径逐个尝试。
 * 429 / 5xx 三次指数退避；搜索 300ms 防抖 + 5 分钟内存缓存；
 * 全部网络调用为同步方法，调用方负责放入后台线程；进度经 {@link ProgressCallback} 回调
 * （UI 侧用 {@code Task.updateProgress} 转发）。
 */
public final class CurseForgeClient {

    /** ① 自建代理端点（可选占位）：部署 Cloudflare Worker 后替换为实际地址（如 https://your-name.workers.dev） */
    public static final String PROXY = "https://cf-proxy.your-name.workers.dev";
    /** ② 官方 API：仅当用户配置/系统属性中存在 Key 时直连（不提供 UI 输入） */
    private static String officialBase() {
        return ApiMirror.isEnabled()
                ? ApiMirror.CURSEFORGE_API : "https://api.curseforge.com";
    }
    /** ③ 主公共镜像（内置，无需 Key）：mod.mcimirror.top，接口与官方 v1 同构，已实测 200 */
    private static final String MIRROR = "https://mod.mcimirror.top/curseforge/v1";
    /** ④ 兜底公共镜像（内置，无需 Key）：api.curse.tools，可能被 Cloudflare 拦截 403，仅作最后兜底 */
    private static final String MIRROR2 = "https://api.curse.tools/v1/cf";
    /** ⑤ slug 专用兜底：cfwidget（内置，无需 Key） */
    private static final String WIDGET = "https://api.cfwidget.com";

    /** CurseForge 源暂不可用（降级链全部失败） */
    public static class CurseForgeUnavailableException extends IOException {
        public CurseForgeUnavailableException(String message) {
            super(message);
        }
        public CurseForgeUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final String GAME_MINECRAFT_ID = "432";
    /** 搜索防抖阈值 */
    private static final long SEARCH_DEBOUNCE_MS = 120;
    /** 镜像对 pageSize 很敏感（20→17s，12→4s 量级） */
    private static final int MIRROR_PAGE_SIZE = 12;
    /** 搜索结果内存缓存有效期 */
    private static final long CACHE_TTL_MS = 5 * 60_000L;
    /** 429/5xx 指数退避基数（1s / 2s / 4s） */
    private static final long[] BACKOFF_MS = {1000, 2000, 4000};

    /** jar 内属性文件路径（构建期由环境变量 CURSEFORGE_API_KEY 注入） */
    private static final String JAR_KEY_PROPERTIES = "/META-INF/hmcl.curseforge.properties";
    /** 属性文件中的 Key 键名（与 HMCL 一致） */
    private static final String KEY_PROPERTY_NAME = "hmcl.curseforge.apikey";

    /**
     * 运行时 API Key（复刻 HMCL：{@code System.getProperty("hmcl.curseforge.apikey",
     * JarUtils.getAttribute("hmcl.curseforge.apikey",""))}）。
     * 优先级：JVM 系统属性 → jar 内 META-INF 属性文件 → 空字符串。
     */
    private static final String API_KEY = resolveApiKey();

    /** 关键：支持一次配置多个 Key（逗号/分号分隔），运行时会挑最快的那个 */
    private static final java.util.List<String> API_KEYS = resolveApiKeys();

    /**
     * 解析运行时 API Key（复刻 HMCL 读取链）。
     * 优先级：① JVM 系统属性 {@code -Dhmcl.curseforge.apikey=...}
     * → ② jar 内 {@code META-INF/hmcl.curseforge.properties}（构建期注入）
     * → ③ 空字符串（零配置）。
     */
    private static java.util.List<String> resolveApiKeys() {
        java.util.List<String> keys = new java.util.ArrayList<>();
        String raw = System.getProperty("hmcl.curseforge.apikeys");
        if (raw == null || raw.isBlank()) {
            raw = System.getProperty(KEY_PROPERTY_NAME);
        }
        if (raw == null || raw.isBlank()) {
            try (InputStream in = CurseForgeClient.class.getResourceAsStream(JAR_KEY_PROPERTIES)) {
                if (in != null) {
                    java.util.Properties props = new java.util.Properties();
                    props.load(in);
                    raw = props.getProperty("hmcl.curseforge.apikeys");
                    if (raw == null || raw.isBlank()) {
                        raw = props.getProperty(KEY_PROPERTY_NAME);
                    }
                }
            } catch (IOException ignored) {
                // 无 Key 视为公共镜像模式
            }
        }
        if (raw != null) {
            for (String part : raw.split("[,;]")) {
                String k = part.trim();
                if (!k.isEmpty() && !keys.contains(k)) {
                    keys.add(k);
                }
            }
        }
        return keys;
    }

    private static String resolveApiKey() {
        // ① JVM 系统属性（运行时覆盖，最高优先级）
        String sys = System.getProperty(KEY_PROPERTY_NAME);
        if (sys != null && !sys.isBlank()) {
            return sys.trim();
        }
        // ② jar 内 META-INF 属性文件（构建期由 CURSEFORGE_API_KEY 注入）
        try (InputStream in = CurseForgeClient.class.getResourceAsStream(JAR_KEY_PROPERTIES)) {
            if (in != null) {
                java.util.Properties props = new java.util.Properties();
                props.load(in);
                String v = props.getProperty(KEY_PROPERTY_NAME);
                if (v != null && !v.isBlank()) {
                    return v.trim();
                }
            }
        } catch (IOException ignored) {
            // 属性文件缺失/不可读视为无 Key
        }
        return "";
    }

    /** 当前生效的 Key（注入 Key 为空时兼容旧配置遗留 Key） */
    private String effectiveKey() {
        if (!API_KEY.isEmpty()) {
            return API_KEY;
        }
        return userKey;
    }

    /** CurseForge modLoaderType 枚举值 */
    private static final int LOADER_NONE = 0;
    private static final int LOADER_FORGE = 1;
    private static final int LOADER_CAULDRON = 2;
    private static final int LOADER_LITELOADER = 3;
    private static final int LOADER_FABRIC = 4;
    private static final int LOADER_QUILT = 5;
    private static final int LOADER_NEOFORGE = 6;

    /** 解析 CurseForge 文件链接：https://www.curseforge.com/minecraft/mc-mods/{slug}/files/{fileId} */
    private static final Pattern CF_URL_PATTERN = Pattern.compile(
            "(?:https?://(?:www\\.)?curseforge\\.com/minecraft/[a-z-]+/)?([a-z0-9_-]+)(?:/files/(\\d+))?",
            Pattern.CASE_INSENSITIVE);

    /** 搜索结果命中 */
    public record Hit(String id, String slug, String title, String description,
                      String iconUrl, String author, long downloads,
                      String dateModified, List<String> categories) {
    }

    /** 搜索结果：命中列表 + 总数（分页用） */
    public record SearchResult(List<Hit> hits, long totalHits) {
    }

    /** 可下载文件元数据（id 用于 CDN 路径拼接，fileName 用于落盘文件名） */
    public record FileMeta(String id, String fileName, String downloadUrl, long size) {
    }

    /** 项目详情（详情页头部用） */
    public record Project(String id, String slug, String title, String summary,
                          String iconUrl, String websiteUrl, long downloads,
                          List<String> categories) {
    }

    /** 项目文件（版本列表用）；downloadUrl 为空表示作者禁止第三方分发 */
    public record FileEntry(String id, String fileName, String downloadUrl, long size,
                            String releaseType, String fileDate, List<String> gameVersions,
                            List<String> requiredDeps, List<String> optionalDeps) {
        public boolean distributable() {
            return downloadUrl != null && !downloadUrl.isBlank();
        }
    }

    /** 下载进度回调（fraction 0.0-1.0） */
    public interface ProgressCallback {
        void onProgress(String message, double fraction);
    }

    private record CacheEntry(long time, SearchResult value) {
    }

    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();
    /** 可选用户 Key：仅旧 launcher-config.json 遗留时存在，UI 已移除输入（零配置） */
    private final String userKey;
    /** 用户配置里可以写多个 Key（逗号分隔），官方通道会为每个 Key 建一条 */
    private final java.util.List<String> userKeys = new java.util.ArrayList<>();
    private final Map<String, CacheEntry> searchCache = new ConcurrentHashMap<>();
    private volatile long lastSearchAt = 0;
    /** 本次实际使用的端点 base（诊断用） */
    private volatile String lastUsedBase = "";
    /** 本次实际使用的端点标签（诊断用，见 {@link #endpoint()}） */
    private volatile String activeEndpoint = "";

    public CurseForgeClient(String optionalUserKey) {
        String fromConfig = optionalUserKey == null ? "" : optionalUserKey.trim();
        if (fromConfig.isEmpty()) {
            // 支持环境变量，方便不改配置文件也能用官方接口
            String env = System.getenv("CURSEFORGE_API_KEY");
            if (env != null && !env.isBlank()) {
                fromConfig = env.trim();
            }
        }
        this.userKey = fromConfig;
        for (String part : this.userKey.split("[,;]")) {
            String k = part.trim();
            if (!k.isEmpty() && !userKeys.contains(k)) {
                userKeys.add(k);
            }
        }
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        // 启动时后台探测一次「官方搜索接口是否可用」：
        // 不可用就立刻进入冷却，用户第一次切到 CurseForge 源时直接走镜像，不再白等 6 秒
        if (!userKeys.isEmpty() || !API_KEYS.isEmpty()) {
            Thread probe = new Thread(this::probeOfficialSearch);
            probe.setDaemon(true);
            probe.start();
        }
    }

    /** 探测官方搜索权限：200 视为可用，403 视为无权限并立即冷却 */
    private void probeOfficialSearch() {
        String key = !userKeys.isEmpty() ? userKeys.get(0)
                : (API_KEYS.isEmpty() ? null : API_KEYS.get(0));
        if (key == null) {
            return;
        }
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(
                            officialBase() + "/v1/mods/search?gameId=432&pageSize=1"))
                    .timeout(Duration.ofSeconds(6))
                    .header("X-API-KEY", key)
                    .header("Accept", "application/json")
                    .header("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION)
                    .GET().build();
            int code = http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (code / 100 != 2) {
                SEARCH_BLOCK_UNTIL = System.currentTimeMillis() + 10 * 60_000L;
                System.out.println("[CurseForgeClient] 官方搜索不可用(HTTP " + code
                        + ")，搜索直接走公共镜像");
            }
        } catch (Exception ignored) {
            // 探测失败当作不可用处理
            SEARCH_BLOCK_UNTIL = System.currentTimeMillis() + 10 * 60_000L;
        }
    }

    /**
     * 搜索 CurseForge 模组/资源包/光影/世界。
     *
     * @param query    关键词
     * @param classId  CurseForge 分类 ID（Mods=6 / Resource Packs=12 / Shader Packs=6552 / Worlds=17），可空
     * @param mcVersion Minecraft 版本（如 1.20.1），可空
     * @param loader   加载器（forge / fabric / neoforge / quilt / liteloader），可空
     * @param index    起始下标（0-based，分页用）
     * @param pageSize 每页条数
     */
    public SearchResult search(String query, String classId, String mcVersion,
                               String loader, int index, int pageSize) throws IOException {
        debounce();
        String key = cacheKey(query, classId, mcVersion, loader, index, pageSize);
        CacheEntry cached = searchCache.get(key);
        if (cached != null && System.currentTimeMillis() - cached.time() < CACHE_TTL_MS) {
            return cached.value();
        }
        // 磁盘缓存：镜像搜索要 8-10 秒，同一关键词下次打开应秒出
        SearchResult disk = readDiskCache(key);
        if (disk != null) {
            searchCache.put(key, new CacheEntry(System.currentTimeMillis(), disk));
            return disk;
        }
        // 镜像的 gameVersion 过滤很贵（实测 0.3s → 3~10s）：无 Key 时改为
        // 只按文本搜索，再在本地用 latestFilesIndexes 过滤版本/加载器。
        boolean mirrorMode = userKeys.isEmpty() && API_KEYS.isEmpty();
        boolean localFilter = mirrorMode && (mcVersion != null && !mcVersion.isBlank()
                || loader != null && !loader.isBlank());
        StringBuilder url = new StringBuilder("/mods/search")
                .append("?gameId=").append(GAME_MINECRAFT_ID)
                .append("&sortField=2&sortOrder=desc")
                .append("&index=").append(localFilter ? 0 : Math.max(0, index))
                .append("&pageSize=").append(localFilter ? 50
                        : Math.max(1, Math.min(50, pageSize)));
        if (query != null && !query.isBlank()) {
            url.append("&searchFilter=").append(urlEncode(query));
        }
        if (classId != null && !classId.isBlank()) {
            url.append("&classId=").append(urlEncode(classId));
        }
        int loaderType = loaderType(loader);
        if (!localFilter) {
            if (mcVersion != null && !mcVersion.isBlank()) {
                url.append("&gameVersion=").append(urlEncode(mcVersion));
            }
            if (loaderType != LOADER_NONE) {
                url.append("&modLoaderType=").append(loaderType);
            }
        }
        List<Hit> hits;
        long total;
        if (localFilter) {
            // 服务端过滤太慢，改为抓多页文本结果后本地过滤，翻页集合稳定
            List<Hit> merged = mergedLocalFiltered(query, classId, mcVersion, loaderType);
            int from = Math.min(Math.max(0, index), merged.size());
            int to = Math.min(merged.size(), from + Math.max(1, pageSize));
            hits = new ArrayList<>(merged.subList(from, to));
            total = merged.size();
        } else {
            JsonNode root = apiGet(url.toString());
            JsonNode data = root.path("data");
            hits = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode node : data) {
                    hits.add(parseHit(node));
                }
            }
            total = root.path("pagination").path("totalCount").asLong(0);
        }
        SearchResult result = new SearchResult(hits, total);
        searchCache.put(key, new CacheEntry(System.currentTimeMillis(), result));
        writeDiskCache(key, result);
        return result;
    }

    /**
     * 一步到位下载：解析 CurseForge 链接或 slug，取匹配版本的最新文件并下载到目标目录。
     * 支持形如 {@code https://www.curseforge.com/minecraft/mc-mods/xxx/files/123} 的链接。
     *
     * @param input     完整链接 / slug / modId
     * @param mcVersion Minecraft 版本过滤（可空）
     * @param loader    加载器过滤（可空）
     * @param targetDir 下载目录（自动创建）
     * @param progress  进度回调（UI 侧 Task.updateProgress 转发）
     * @return 已下载文件的完整路径
     */
    public Path downloadBySlugOrUrl(String input, String mcVersion, String loader,
                                    Path targetDir, ProgressCallback progress) throws IOException {
        String slug = parseSlug(input);
        if (slug == null || slug.isBlank()) {
            throw new IOException("无法识别的 CurseForge 链接或 slug：" + input);
        }
        progress.onProgress("正在获取 " + slug + " 的下载信息...", 0.05);
        FileMeta file = latestFileBySlug(slug, mcVersion, loader);
        if (file == null) {
            throw new IOException("CurseForge 上未找到 " + slug + " 的可用下载文件");
        }
        String fileName = sanitizeFileName(file.fileName());
        Files.createDirectories(targetDir);
        Path target = targetDir.resolve(fileName);

        // 文件下载永不走代理：优先 API downloadUrl，否则 forgecdn 双 CDN 同路径逐个尝试
        List<String> candidates = new ArrayList<>();
        if (file.downloadUrl() != null && !file.downloadUrl().isBlank()) {
            candidates.add(file.downloadUrl());
        }
        candidates.addAll(forgeCdnCandidates(file.id(), fileName));

        IOException last = null;
        for (String url : candidates) {
            try {
                downloadOnce(url, target, progress);
                return target;
            } catch (IOException e) {
                last = e;
                Files.deleteIfExists(target);
            }
        }
        throw last != null ? last : new IOException("CurseForge 文件下载失败（所有候选地址均不可用）");
    }

    /** 当前实际命中的端点标签（诊断用，如"主镜像 mod.mcimirror.top"） */
    public String endpoint() {
        return activeEndpoint;
    }

    /** 当前实际命中的端点 base URL（诊断用） */
    public String lastUsedBase() {
        return lastUsedBase;
    }

    /**
     * 查项目的 classId（决定整合包文件该放哪个目录）。
     * 6=Mods 12=Resource Packs 6552=Shader Packs 6945=Data Packs 17=Worlds
     */
    /** 项目详情 */
    private final Map<String, Project> projectCache = new ConcurrentHashMap<>();

    public Project project(String idOrSlug) throws IOException {
        Project cached = projectCache.get(idOrSlug);
        if (cached != null) {
            return cached;
        }
        Project disk = readProjectDisk(idOrSlug);
        if (disk != null) {
            projectCache.put(idOrSlug, disk);
            projectCache.putIfAbsent(disk.id(), disk);
            return disk;
        }
        JsonNode root = apiGet("/mods/" + urlEncode(idOrSlug));
        JsonNode d = root.path("data");
        if (d.isMissingNode() || d.isNull()) {
            throw new IOException("找不到该项目");
        }
        String slug = d.path("slug").asText("");
        List<String> categories = new ArrayList<>();
        for (JsonNode c : d.path("categories")) {
            categories.add(c.path("name").asText(""));
        }
        Project result = new Project(
                d.path("id").asText(""), slug,
                d.path("name").asText(idOrSlug),
                d.path("summary").asText(""),
                d.path("logo").path("thumbnailUrl").asText(""),
                d.path("links").path("websiteUrl").asText(
                        "https://www.curseforge.com/minecraft/mc-mods/" + slug),
                d.path("downloadCount").asLong(0),
                categories);
        projectCache.put(idOrSlug, result);
        projectCache.putIfAbsent(result.id(), result);
        if (result.slug() != null) {
            projectCache.putIfAbsent(result.slug(), result);
        }
        writeProjectDisk(result);
        return result;
    }

    private java.nio.file.Path projectDiskFile(String key) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return com.mclauncher.CachePaths.sub("curse-projects").resolve(sb + ".json");
        } catch (Exception e) {
            return null;
        }
    }

    private Project readProjectDisk(String key) {
        try {
            java.nio.file.Path f = projectDiskFile(key);
            if (f == null || !Files.isRegularFile(f)) {
                return null;
            }
            JsonNode n = mapper.readTree(Files.readString(f));
            List<String> cats = new ArrayList<>();
            for (JsonNode c : n.path("categories")) {
                cats.add(c.asText());
            }
            return new Project(n.path("id").asText(), n.path("slug").asText(),
                    n.path("title").asText(), n.path("summary").asText(),
                    n.path("icon").asText(), n.path("website").asText(),
                    n.path("downloads").asLong(0), cats);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeProjectDisk(Project p) {
        try {
            java.nio.file.Path f = projectDiskFile(p.id());
            if (f == null) {
                return;
            }
            Files.createDirectories(f.getParent());
            var n = mapper.createObjectNode();
            n.put("id", p.id());
            n.put("slug", p.slug());
            n.put("title", p.title());
            n.put("summary", p.summary());
            n.put("icon", p.iconUrl());
            n.put("website", p.websiteUrl());
            n.put("downloads", p.downloads());
            var arr = n.putArray("categories");
            for (String c : p.categories() == null ? List.<String>of() : p.categories()) {
                arr.add(c);
            }
            Files.writeString(f, n.toString());
        } catch (Exception ignored) {
        }
    }

    /** 批量取项目信息（POST /v1/mods），一次请求解析多个前置，比逐个 GET 快很多 */
    public java.util.List<Project> projects(java.util.List<String> ids) {
        java.util.List<Project> out = new ArrayList<>();
        java.util.List<String> missing = new ArrayList<>();
        for (String id : ids) {
            Project cached = projectCache.get(id);
            if (cached != null) {
                out.add(cached);
            } else {
                missing.add(id);
            }
        }
        if (missing.isEmpty()) {
            return out;
        }
        try {
            StringBuilder json = new StringBuilder("{\"modIds\":[");
            for (int i = 0; i < missing.size(); i++) {
                if (i > 0) {
                    json.append(',');
                }
                json.append(missing.get(i));
            }
            json.append("]}");
            HttpRequest req = HttpRequest.newBuilder(
                            java.net.URI.create(MIRROR + "/mods"))
                    .timeout(Duration.ofSeconds(12))
                    .header("User-Agent", "ACL/1.0.0")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                    .build();
            HttpResponse<String> resp = http.send(req,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 == 2) {
                JsonNode data = mapper.readTree(resp.body()).path("data");
                for (JsonNode d : data) {
                    String slug = d.path("slug").asText("");
                    List<String> cats = new ArrayList<>();
                    for (JsonNode c : d.path("categories")) {
                        cats.add(c.path("name").asText(""));
                    }
                    Project pr = new Project(d.path("id").asText(""), slug,
                            d.path("name").asText(""), d.path("summary").asText(""),
                            d.path("logo").path("thumbnailUrl").asText(""),
                            d.path("links").path("websiteUrl").asText(
                                    "https://www.curseforge.com/minecraft/mc-mods/" + slug),
                            d.path("downloadCount").asLong(0), cats);
                    projectCache.put(pr.id(), pr);
                    if (pr.slug() != null) {
                        projectCache.put(pr.slug(), pr);
                    }
                    out.add(pr);
                }
            }
        } catch (Exception e) {
            com.mclauncher.AuditLog.write("curse", "batch projects failed: " + e);
        }
        // 批量失败/漏掉的，再逐个补
        for (String id : missing) {
            if (out.stream().anyMatch(pr -> pr.id().equals(id) || id.equals(pr.slug()))) {
                continue;
            }
            try {
                out.add(project(id));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** 项目文件列表（按游戏版本/加载器过滤，新的在前） */
    private final Map<String, List<FileEntry>> filesCache = new ConcurrentHashMap<>();

    public List<FileEntry> files(String projectId, String mcVersion, String loader,
                                 int pageSize) throws IOException {
        String key = projectId + "|" + mcVersion + "|" + loader + "|" + pageSize;
        List<FileEntry> cachedFiles = filesCache.get(key);
        if (cachedFiles != null) {
            return cachedFiles;
        }
        List<FileEntry> fromDisk = readFilesDisk(key);
        if (fromDisk != null) {
            filesCache.put(key, fromDisk);
            return fromDisk;
        }
        StringBuilder url = new StringBuilder("/mods/").append(urlEncode(projectId))
                .append("/files?pageSize=").append(Math.max(1, Math.min(50, pageSize)));
        if (mcVersion != null && !mcVersion.isBlank()) {
            url.append("&gameVersion=").append(urlEncode(mcVersion));
        }
        int loaderType = loaderType(loader);
        if (loaderType != LOADER_NONE) {
            url.append("&modLoaderType=").append(loaderType);
        }
        JsonNode root = apiGet(url.toString());
        JsonNode data = root.path("data");
        List<FileEntry> files = new ArrayList<>();
        if (data.isArray()) {
            for (JsonNode f : data) {
                List<String> gvs = new ArrayList<>();
                for (JsonNode gv : f.path("gameVersions")) {
                    gvs.add(gv.asText());
                }
                List<String> required = new ArrayList<>();
                List<String> optional = new ArrayList<>();
                for (JsonNode dep : f.path("dependencies")) {
                    int rel = dep.path("relationType").asInt(0);
                    String modId = dep.path("modId").asText("");
                    if (rel == 3) {
                        required.add(modId);
                    } else if (rel == 2) {
                        optional.add(modId);
                    }
                }
                files.add(new FileEntry(
                        f.path("id").asText(""),
                        f.path("fileName").asText(""),
                        f.path("downloadUrl").isNull() ? null : f.path("downloadUrl").asText(null),
                        f.path("fileLength").asLong(0),
                        f.path("releaseType").asText("release"),
                        f.path("fileDate").asText(""),
                        gvs, required, optional));
            }
        }
        filesCache.put(key, files);
        writeFilesDisk(key, files);
        return files;
    }

    private java.nio.file.Path filesDiskFile(String key) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return com.mclauncher.CachePaths.sub("curse-files").resolve(sb + ".json");
        } catch (Exception e) {
            return null;
        }
    }

    private List<FileEntry> readFilesDisk(String key) {
        try {
            java.nio.file.Path f = filesDiskFile(key);
            if (f == null || !Files.isRegularFile(f)
                    || System.currentTimeMillis() - Files.getLastModifiedTime(f).toMillis()
                    > 30 * 60_000L) {
                return null;
            }
            JsonNode arr = mapper.readTree(Files.readString(f));
            List<FileEntry> out = new ArrayList<>();
            for (JsonNode n : arr) {
                List<String> gvs = new ArrayList<>();
                for (JsonNode gv : n.path("gvs")) {
                    gvs.add(gv.asText());
                }
                List<String> req = new ArrayList<>();
                for (JsonNode r : n.path("req")) {
                    req.add(r.asText());
                }
                List<String> opt = new ArrayList<>();
                for (JsonNode o : n.path("opt")) {
                    opt.add(o.asText());
                }
                out.add(new FileEntry(n.path("id").asText(), n.path("name").asText(),
                        n.path("url").isNull() ? null : n.path("url").asText(),
                        n.path("size").asLong(0), n.path("type").asText("1"),
                        n.path("date").asText(""), gvs, req, opt));
            }
            return out.isEmpty() ? null : out;
        } catch (Exception e) {
            return null;
        }
    }

    private void writeFilesDisk(String key, List<FileEntry> files) {
        try {
            java.nio.file.Path f = filesDiskFile(key);
            if (f == null) {
                return;
            }
            Files.createDirectories(f.getParent());
            var arr = mapper.createArrayNode();
            for (FileEntry file : files) {
                var n = arr.addObject();
                n.put("id", file.id());
                n.put("name", file.fileName());
                n.put("url", file.downloadUrl());
                n.put("size", file.size());
                n.put("type", file.releaseType());
                n.put("date", file.fileDate());
                var gvs = n.putArray("gvs");
                for (String g : file.gameVersions()) {
                    gvs.add(g);
                }
                var req = n.putArray("req");
                for (String r : file.requiredDeps()) {
                    req.add(r);
                }
                var opt = n.putArray("opt");
                for (String o : file.optionalDeps()) {
                    opt.add(o);
                }
            }
            Files.writeString(f, arr.toString());
        } catch (Exception ignored) {
        }
    }

    public int classIdOf(String modId) throws IOException {
        JsonNode root = apiGet("/mods/" + modId);
        JsonNode data = root.has("data") ? root.get("data") : null;
        if (data == null || !data.has("classId")) {
            return 6;
        }
        return data.get("classId").asInt(6);
    }

    /** 按 projectId + fileId 取单个文件元数据（整合包 manifest 只给这两个 id） */
    public FileMeta fileOf(String modId, String fileId) throws IOException {
        JsonNode root = apiGet("/mods/" + modId + "/files/" + fileId);
        JsonNode data = root.has("data") ? root.get("data") : null;
        if (data == null) {
            return null;
        }
        String name = data.has("fileName") ? data.get("fileName").asText() : "";
        String url = data.has("downloadUrl") && !data.get("downloadUrl").isNull()
                ? data.get("downloadUrl").asText() : "";
        long size = data.has("fileLength") ? data.get("fileLength").asLong() : 0;
        String id = data.has("id") ? data.get("id").asText() : fileId;
        return new FileMeta(id, name, url, size);
    }

    /* ---------------- API 降级链 ---------------- */

    /** 降级端点：base + 官方 v1 版本前缀（MIRROR/MIRROR2 已内置 /v1 段，前缀为空） */
    private record Endpoint(String base, String v1Prefix, String key) {
        boolean withKey() {
            return key != null && !key.isBlank();
        }

        String id() {
            return withKey() ? base + "#" + Integer.toHexString(key.hashCode()) : base;
        }
    }

    /** 端点健康度：最近一次耗时 + 冷却截止时间（慢/失败的先靠边站） */
    private static final class Health {
        volatile long latencyMs = Long.MAX_VALUE;
        volatile long cooldownUntil;

        boolean cooled() {
            return System.currentTimeMillis() < cooldownUntil;
        }
    }

    private static final java.util.Map<String, Health> HEALTH = new java.util.concurrent.ConcurrentHashMap<>();
    /** 超过这个耗时就判定为“慢”，下次优先换通道 */
    private static final long SLOW_MS = 1800;
    /** 失败后的冷却时间 */
    private static final long COOLDOWN_MS = 5 * 60_000L;

    private static Health health(String id) {
        return HEALTH.computeIfAbsent(id, k -> new Health());
    }

    /**
     * 依次尝试降级链：自建代理(可选占位) → 用户Key直连官方(可选) → MIRROR → MIRROR2。
     * 每级内部 429/5xx 三次指数退避；全部失败抛 {@link CurseForgeUnavailableException}。
     * {@code path} 不含 /v1 版本前缀，如 {@code /mods/search?...}。
     * cfwidget 为 slug 专用兜底，在 {@link #latestFileBySlug} 中单独处理。
     */
    private static final java.util.concurrent.atomic.AtomicBoolean WARMED =
            new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * 首次调用时后台探活：给各公共镜像各发一个极小的搜索请求并计时，
     * 这样用户的第一次真实搜索就能直接命中较快的通道，而不是先撞慢的再重试。
     */
    private void warmUpAsync() {
        if (!WARMED.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            java.util.List<String[]> probes = new java.util.ArrayList<>();
            probes.add(new String[]{MIRROR, MIRROR + "/mods/search?gameId=432&pageSize=1", ""});
            probes.add(new String[]{MIRROR2, MIRROR2 + "/mods/search?gameId=432&pageSize=1", ""});
            // 有 Key 时把「官方直连」也一起计时，否则它初次排序会排在镜像后面（延迟未知按最大值算）
            for (String key : API_KEYS) {
                probes.add(new String[]{officialBase() + "#" + Integer.toHexString(key.hashCode()),
                        officialBase() + "/v1/games/432", key});
            }
            for (String[] probe : probes) {
                try {
                    long start = System.nanoTime();
                    HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(probe[1]))
                            .timeout(Duration.ofSeconds(4))
                            .header("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
                    if (!probe[2].isBlank()) {
                        builder.header("X-API-KEY", probe[2]);
                    }
                    HttpRequest req = builder.GET().build();
                    int code = http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
                    long cost = (System.nanoTime() - start) / 1_000_000L;
                    if (code / 100 == 2) {
                        health(probe[0]).latencyMs = cost;
                    } else {
                        health(probe[0]).cooldownUntil = System.currentTimeMillis() + COOLDOWN_MS;
                    }
                } catch (Exception e) {
                    health(probe[0]).cooldownUntil = System.currentTimeMillis() + COOLDOWN_MS;
                }
            }
        }, "cf-endpoint-probe");
        t.setDaemon(true);
        t.start();
    }

    /** 官方 /mods/search 被 403 拒绝后的静默期（期间搜索直接走镜像，不再白等一次） */
    private static volatile long SEARCH_BLOCK_UNTIL;

    private JsonNode apiGet(String path) throws IOException {
        warmUpAsync();
        boolean isSearch = path.startsWith("/mods/search");
        List<Endpoint> chain = new ArrayList<>();
        if (!PROXY.contains("your-name")) {
            chain.add(new Endpoint(PROXY, "/v1", null));
        }
        for (String key : API_KEYS) {
            chain.add(new Endpoint(officialBase(), "/v1", key));  // 每个 Key 一条官方通道
        }
        for (String key : userKeys) {
            chain.add(new Endpoint(officialBase(), "/v1", key));
        }
        chain.add(new Endpoint(MIRROR, "", null));         // 公共镜像：无需 Key
        chain.add(new Endpoint(MIRROR2, "", null));        // 兜底公共镜像
        // 有 Key 时官方通道永远优先（合规且通常最快）；镜像只在官方不可用时兜底。
        // 同类通道内部再按实测延迟排序：冷却中的排后面，但不剔除。
        List<Endpoint> official = new ArrayList<>();
        List<Endpoint> mirrors = new ArrayList<>();
        for (Endpoint ep : chain) {
            (ep.withKey() ? official : mirrors).add(ep);
        }
        java.util.Comparator<Endpoint> byHealth = java.util.Comparator
                .comparing((Endpoint e) -> health(e.id()).cooled())
                .thenComparingLong(e -> health(e.id()).latencyMs);
        official.sort(byHealth);
        mirrors.sort(byHealth);
        chain = new ArrayList<>(official);
        chain.addAll(mirrors);

        IOException last = null;
        for (Endpoint ep : chain) {
            if (isSearch && ep.withKey() && System.currentTimeMillis() < SEARCH_BLOCK_UNTIL) {
                continue;   // 官方搜索接口当前被拒，别浪费一次往返
            }
            try {
                long start = System.nanoTime();
                JsonNode node = requestWithBackoff(ep.base() + ep.v1Prefix() + path, ep.key());
                long costMs = (System.nanoTime() - start) / 1_000_000L;
                Health h = health(ep.id());
                h.latencyMs = costMs;
                if (costMs > SLOW_MS) {
                    h.cooldownUntil = System.currentTimeMillis() + COOLDOWN_MS;
                    System.out.println("[CurseForgeClient] " + ep.base() + " 响应 " + costMs
                            + "ms 偏慢，接下来 5 分钟优先走其它通道");
                }
                lastUsedBase = ep.base();
                activeEndpoint = endpointLabel(ep.base());
                return node;
            } catch (IOException e) {
                Health h = health(ep.id());
                h.cooldownUntil = System.currentTimeMillis() + COOLDOWN_MS;
                String msg = e.getMessage() == null ? "" : e.getMessage();
                if (isSearch && ep.withKey() && msg.contains("403")) {
                    SEARCH_BLOCK_UNTIL = System.currentTimeMillis() + 10 * 60_000L;
                    System.out.println("[CurseForgeClient] 官方搜索接口返回 403，10 分钟内搜索走镜像");
                } else {
                    System.out.println("[CurseForgeClient] 通道失败 " + ep.base() + " -> " + msg);
                }
                last = e;
            }
        }
        lastUsedBase = "";
        activeEndpoint = "";
        throw new CurseForgeUnavailableException("CurseForge 源暂时不可用", last);
    }

    /** 诊断端点标签：直连官方（带 key）/ 代理 / 主镜像 / 兜底镜像 */
    private String endpointLabel(String base) {
        if (base.startsWith(officialBase()) || base.startsWith("https://api.curseforge.com")) {
            return "直连官方（已注入 Key）";
        }
        if (base.startsWith(PROXY)) {
            return "自建代理";
        }
        if (base.startsWith(MIRROR)) {
            return "主镜像 mod.mcimirror.top";
        }
        if (base.startsWith(MIRROR2)) {
            return "兜底镜像 api.curse.tools";
        }
        if (base.startsWith(WIDGET)) {
            return "cfwidget 兜底";
        }
        return base;
    }

    /** 带指数退避的 GET（429 / 5xx 重试三次：1s/2s/4s），仅 2xx 返回 JSON */
    /** 磁盘缓存目录：镜像热门排序一次要 10 秒以上，缓存后切源/翻回是瞬时的 */
    private static final Path CACHE_DIR = Path.of(System.getenv().getOrDefault("APPDATA",
            System.getProperty("user.home")), "ACL", "cache", "cf");
    private static final long DISK_TTL_MS = 6 * 3600_000L;

    private Path cachePath(String url) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return CACHE_DIR.resolve(sb + ".json");
        } catch (Exception e) {
            return null;
        }
    }

    private JsonNode requestWithBackoff(String url, String key) throws IOException {
        Path cache = cachePath(url);
        if (cache != null && Files.isRegularFile(cache)) {
            try {
                if (System.currentTimeMillis() - Files.getLastModifiedTime(cache).toMillis()
                        < DISK_TTL_MS) {
                    return mapper.readTree(Files.readString(cache, StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
                // 缓存坏了就当没有
            }
        }
        boolean withKey = key != null && !key.isBlank();
        IOException last = null;
        for (long backoff : BACKOFF_MS) {
            try {
                HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(25))
                        .header("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION)
                        .header("Accept", "application/json")
                        .GET();
                if (withKey && key != null && !key.isBlank()) {
                    b.header("X-API-KEY", key);
                }
                HttpResponse<String> resp = http.send(b.build(),
                        HttpResponse.BodyHandlers.ofString());
                int code = resp.statusCode();
                if (code == 429 || code >= 500) {
                    last = new IOException("HTTP " + code + " (" + url + ")");
                    sleep(backoff);
                    continue;
                }
                if (code / 100 != 2) {
                    throw new IOException("HTTP " + code + " (" + url + ")");
                }
                if (cache != null) {
                    try {
                        Files.createDirectories(CACHE_DIR);
                        Files.writeString(cache, resp.body(), StandardCharsets.UTF_8);
                    } catch (Exception ignored) {
                        // 写缓存失败不影响返回
                    }
                }
                return mapper.readTree(resp.body());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("CurseForge 请求被中断", e);
            }
        }
        throw last != null ? last : new IOException("CurseForge 请求失败（多次重试）");
    }

    /* ---------------- 文件元数据：slug 兜底链（含 cfwidget） ---------------- */

    /**
     * 按 slug 取匹配版本/加载器的最新文件：
     * 先走 API 降级链（search 定位 modId → files 列表），全部失败再走 cfwidget。
     */
    private FileMeta latestFileBySlug(String slug, String mcVersion, String loader) throws IOException {
        FileMeta viaApi = latestFileViaApi(slug, mcVersion, loader);
        if (viaApi != null) {
            return viaApi;
        }
        return latestFileViaCfwidget(slug, mcVersion);
    }

    private FileMeta latestFileViaApi(String slug, String mcVersion, String loader) throws IOException {
        try {
            // 1) 用 searchFilter 精确定位 slug 对应 mod
            StringBuilder url = new StringBuilder("/mods/search")
                    .append("?gameId=").append(GAME_MINECRAFT_ID)
                    .append("&searchFilter=").append(urlEncode(slug))
                    .append("&pageSize=5&sortField=2&sortOrder=desc");
            JsonNode root = apiGet(url.toString());
            JsonNode data = root.path("data");
            String modId = null;
            if (data.isArray()) {
                for (JsonNode node : data) {
                    if (slug.equalsIgnoreCase(node.path("slug").asText(""))) {
                        modId = node.path("id").asText();
                        break;
                    }
                }
            }
            if (modId == null || modId.isBlank()) {
                return null;
            }
            // 2) 取该 mod 文件列表（按最近更新倒序；pageSize=500 尽量覆盖老版本，
            //    镜像不支持 gameVersion/modLoaderType 过滤参数，需在内存里按版本/加载器挑选）
            JsonNode files = apiGet("/mods/" + urlEncode(modId)
                    + "/files?pageSize=500&sortField=6&sortOrder=desc");
            JsonNode arr = files.path("data");
            if (!arr.isArray()) {
                return null;
            }
            return pickFile(arr, mcVersion, loader);
        } catch (IOException e) {
            return null; // 降级链失败，交给 cfwidget
        }
    }

    /** 从文件列表挑选匹配版本/加载器的最新 Release 文件（无匹配版本时退回第一个） */
    private FileMeta pickFile(JsonNode arr, String mcVersion, String loader) {
        FileMeta fallback = null;
        for (JsonNode node : arr) {
            if (!isRelease(node)) {
                continue;
            }
            boolean versionOk = mcVersion == null || mcVersion.isBlank()
                    || containsIgnoreCase(node.path("gameVersions"), mcVersion);
            int wantLoader = loaderType(loader);
            boolean loaderOk = wantLoader == LOADER_NONE
                    || loaderInFile(node, wantLoader);
            if (versionOk && loaderOk) {
                return toFileMeta(node);
            }
            if (fallback == null) {
                fallback = toFileMeta(node);
            }
        }
        return fallback;
    }

    /**
     * Release 类型判定：兼容官方 API 字符串（"Release"）与公共镜像的数字枚举
     * （1=Release / 2=Beta / 3=Alpha）。
     */
    private boolean isRelease(JsonNode node) {
        String rt = node.path("releaseType").asText("");
        if ("Release".equalsIgnoreCase(rt)) {
            return true;
        }
        try {
            return Integer.parseInt(rt.trim()) == 1;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private boolean containsIgnoreCase(JsonNode arr, String value) {
        if (!arr.isArray()) {
            return false;
        }
        for (JsonNode n : arr) {
            if (value.equalsIgnoreCase(n.asText(""))) {
                return true;
            }
        }
        return false;
    }

    /** 文件条目里是否包含目标加载器标记（如 "Forge"、"Fabric" 出现在 gameVersions 或依赖名中） */
    private boolean loaderInFile(JsonNode node, int wantLoader) {
        JsonNode gameVersions = node.path("gameVersions");
        if (gameVersions.isArray()) {
            for (JsonNode n : gameVersions) {
                String v = n.asText("");
                if (v.toLowerCase(Locale.ROOT).contains(loaderName(wantLoader))) {
                    return true;
                }
            }
        }
        JsonNode deps = node.path("dependencies");
        if (deps.isArray()) {
            for (JsonNode d : deps) {
                if (d.path("relationType").asText("").contains("Required")
                        && d.path("modId").asInt(-1) == wantLoader) {
                    return true;
                }
            }
        }
        return false;
    }

    private FileMeta toFileMeta(JsonNode node) {
        return new FileMeta(node.path("id").asText(""),
                node.path("fileName").asText(""),
                node.path("downloadUrl").asText(""),
                node.path("fileLength").asLong(0));
    }

    /** cfwidget 兜底：按 slug 拿文件（含 downloadUrl 与 CDN 可拼路径） */
    private FileMeta latestFileViaCfwidget(String slug, String mcVersion) throws IOException {
        try {
            String url = WIDGET + "/minecraft/mc-mods/" + urlEncode(slug);
            HttpResponse<String> resp = http.send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(25))
                            .header("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION)
                            .header("Accept", "application/json")
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                throw new IOException("cfwidget HTTP " + resp.statusCode());
            }
            JsonNode root = mapper.readTree(resp.body());
            JsonNode downloads = root.path("downloads");
            if (!downloads.isArray() || downloads.isEmpty()) {
                return null;
            }
            activeEndpoint = endpointLabel(WIDGET);
            // 优先匹配版本；否则取第一个
            JsonNode chosen = null;
            for (JsonNode node : downloads) {
                String type = node.path("type").asText("");
                if (!"Release".equalsIgnoreCase(type)) {
                    continue;
                }
                if (mcVersion == null || mcVersion.isBlank()
                        || containsIgnoreCase(node.path("versions"), mcVersion)) {
                    chosen = node;
                    break;
                }
                if (chosen == null) {
                    chosen = node;
                }
            }
            if (chosen == null) {
                chosen = downloads.get(0);
            }
            String fileName = chosen.path("filename").asText("");
            if (fileName.isBlank()) {
                fileName = chosen.path("name").asText("");
            }
            return new FileMeta(chosen.path("id").asText(""),
                    fileName,
                    chosen.path("url").asText(""),
                    chosen.path("filesize").asLong(0));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("cfwidget 请求被中断", e);
        }
    }

    /* ---------------- 文件下载（永不走代理） ---------------- */

    /** 单文件直链下载（读取流边下边回传进度） */
    private void downloadOnce(String url, Path target, ProgressCallback progress) throws IOException {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMinutes(10))
                    .header("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION)
                    .GET().build();
            HttpResponse<InputStream> resp = http.send(req,
                    HttpResponse.BodyHandlers.ofInputStream());
            int code = resp.statusCode();
            if (code / 100 != 2) {
                resp.body().close();
                throw new IOException("HTTP " + code + " (" + url + ")");
            }
            long total = resp.headers().firstValueAsLong("Content-Length").orElse(0L);
            long done = 0;
            Files.createDirectories(target.getParent());
            byte[] buf = new byte[8192];
            try (InputStream in = resp.body();
                 var out = Files.newOutputStream(target,
                         StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        double frac = Math.min(1.0, (double) done / total);
                        progress.onProgress("下载中 " + (int) (frac * 100) + "%", frac);
                    }
                }
            }
            progress.onProgress("下载完成：" + target.getFileName(), 1.0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("下载被中断", e);
        }
    }

    /** forgecdn 双 CDN 同路径候选：files/{fileId/1000}/{fileId%1000}/{fileName} */
    private List<String> forgeCdnCandidates(String fileId, String fileName) {
        List<String> out = new ArrayList<>();
        if (fileId == null || fileId.isBlank() || fileName == null || fileName.isBlank()) {
            return out;
        }
        try {
            long id = Long.parseLong(fileId);
            String path = "files/" + (id / 1000) + "/" + (id % 1000) + "/"
                    + urlEncode(fileName);
            // 优先 MCIM 文件镜像（edge.forgecdn.net → mod.mcimirror.top），再退回官方 CDN
            out.add("https://mod.mcimirror.top/" + path);
            out.add("https://mediafilez.forgecdn.net/" + path);
            out.add("https://edge.forgecdn.net/" + path);
        } catch (NumberFormatException e) {
            // fileId 非数字时无法拼接 CDN 路径
        }
        return out;
    }

    /* ---------------- 工具方法 ---------------- */

    /** 解析输入为 slug：完整链接（files/123 部分忽略）→ slug；纯数字视为 modId 原样返回 */
    private String parseSlug(String input) {
        if (input == null) {
            return null;
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.matches("\\d+")) {
            return trimmed;
        }
        Matcher m = CF_URL_PATTERN.matcher(trimmed);
        return m.find() ? m.group(1) : null;
    }

    /** 搜索防抖：距上次搜索不足 300ms 则补齐等待 */
    private void debounce() {
        long now = System.currentTimeMillis();
        long wait = SEARCH_DEBOUNCE_MS - (now - lastSearchAt);
        if (wait > 0) {
            sleep(wait);
        }
        lastSearchAt = System.currentTimeMillis();
    }


    /** 磁盘缓存 30 分钟有效，避免反复等镜像 8-10 秒 */

    private java.nio.file.Path diskFile(String key) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return com.mclauncher.CachePaths.sub("curse").resolve(sb + ".json");
        } catch (Exception e) {
            return null;
        }
    }

    private SearchResult readDiskCache(String key) {
        try {
            java.nio.file.Path f = diskFile(key);
            if (f == null || !Files.isRegularFile(f)) {
                return null;
            }
            if (System.currentTimeMillis() - Files.getLastModifiedTime(f).toMillis()
                    > DISK_TTL_MS) {
                return null;
            }
            JsonNode root = mapper.readTree(Files.readString(f));
            List<Hit> hits = new ArrayList<>();
            for (JsonNode h : root.path("hits")) {
                List<String> cats = new ArrayList<>();
                for (JsonNode c : h.path("categories")) {
                    cats.add(c.asText());
                }
                hits.add(new Hit(h.path("id").asText(), h.path("slug").asText(),
                        h.path("title").asText(), h.path("description").asText(),
                        h.path("iconUrl").asText(null), h.path("author").asText(""),
                        h.path("downloads").asLong(0), h.path("dateModified").asText(""),
                        cats));
            }
            return new SearchResult(hits, root.path("total").asLong(0));
        } catch (Exception e) {
            return null;
        }
    }

    private void writeDiskCache(String key, SearchResult result) {
        try {
            java.nio.file.Path f = diskFile(key);
            if (f == null) {
                return;
            }
            Files.createDirectories(f.getParent());
            var root = mapper.createObjectNode();
            root.put("total", result.totalHits());
            var arr = root.putArray("hits");
            for (Hit h : result.hits()) {
                var o = arr.addObject();
                o.put("id", h.id());
                o.put("slug", h.slug());
                o.put("title", h.title());
                o.put("description", h.description());
                o.put("iconUrl", h.iconUrl());
                o.put("author", h.author());
                o.put("downloads", h.downloads());
                o.put("dateModified", h.dateModified());
                var cats = o.putArray("categories");
                for (String c : h.categories()) {
                    cats.add(c);
                }
            }
            Files.writeString(f, root.toString());
        } catch (Exception ignored) {
        }
    }

    private String cacheKey(String query, String classId, String mcVersion,
                            String loader, int index, int pageSize) {
        return (query == null ? "" : query) + "|" + (classId == null ? "" : classId)
                + "|" + (mcVersion == null ? "" : mcVersion)
                + "|" + (loader == null ? "" : loader) + "|" + index + "|" + pageSize;
    }


    /** 本地过滤模式：合并 3 页文本搜索（150 条）后按版本/加载器过滤 */
    private final Map<String, List<Hit>> mergedCache = new ConcurrentHashMap<>();

    private List<Hit> mergedLocalFiltered(String query, String classId, String mcVersion,
                                          int loaderType) throws IOException {
        String key = "local|" + query + "|" + classId + "|" + mcVersion + "|" + loaderType;
        List<Hit> cached = mergedCache.get(key);
        if (cached != null) {
            return cached;
        }
        List<Hit> merged = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            StringBuilder url = new StringBuilder("/mods/search")
                    .append("?gameId=").append(GAME_MINECRAFT_ID)
                    .append("&sortField=2&sortOrder=desc")
                    .append("&index=").append(page * 50)
                    .append("&pageSize=50");
            if (query != null && !query.isBlank()) {
                url.append("&searchFilter=").append(urlEncode(query));
            }
            if (classId != null && !classId.isBlank()) {
                url.append("&classId=").append(urlEncode(classId));
            }
            try {
                JsonNode root = apiGet(url.toString());
                JsonNode data = root.path("data");
                if (!data.isArray() || data.isEmpty()) {
                    break;
                }
                for (JsonNode node : data) {
                    if (matchesInstance(node, mcVersion, loaderType)) {
                        merged.add(parseHit(node));
                    }
                }
            } catch (IOException e) {
                if (page == 0) {
                    throw e;
                }
                break;
            }
        }
        mergedCache.put(key, merged);
        return merged;
    }

    /** latestFilesIndexes 里是否有匹配当前 MC 版本 + 加载器的文件 */
    private boolean matchesInstance(JsonNode node, String mcVersion, int loaderType) {
        JsonNode idx = node.path("latestFilesIndexes");
        if (!idx.isArray() || idx.isEmpty()) {
            return true;   // 没有索引信息时不过滤，避免全部被隐藏
        }
        for (JsonNode e : idx) {
            boolean versionOk = mcVersion == null || mcVersion.isBlank()
                    || mcVersion.equals(e.path("gameVersion").asText());
            boolean loaderOk = loaderType == LOADER_NONE
                    || e.path("modLoader").asInt(-1) == loaderType;
            if (versionOk && loaderOk) {
                return true;
            }
        }
        return false;
    }

    private Hit parseHit(JsonNode node) {
        List<String> cats = new ArrayList<>();
        JsonNode categories = node.path("categories");
        if (categories.isArray()) {
            for (JsonNode c : categories) {
                String name = c.path("name").asText("");
                if (!name.isBlank()) {
                    cats.add(name);
                }
            }
        }
        String logo = node.path("logo").path("thumbnailUrl").asText("");
        if (logo.isBlank()) {
            logo = node.path("logo").path("url").asText("");
        }
        return new Hit(node.path("id").asText(""),
                node.path("slug").asText(""),
                node.path("name").asText(""),
                node.path("summary").asText(""),
                logo,
                node.path("authors").path(0).path("name").asText(""),
                node.path("downloadCount").asLong(0),
                node.path("dateModified").asText(""),
                cats);
    }

    private static int loaderType(String loader) {
        if (loader == null) {
            return LOADER_NONE;
        }
        switch (loader.trim().toLowerCase(Locale.ROOT)) {
            case "forge":
                return LOADER_FORGE;
            case "cauldron":
                return LOADER_CAULDRON;
            case "liteloader":
            case "litemod":
                return LOADER_LITELOADER;
            case "fabric":
                return LOADER_FABRIC;
            case "quilt":
                return LOADER_QUILT;
            case "neoforge":
                return LOADER_NEOFORGE;
            default:
                return LOADER_NONE;
        }
    }

    private static String loaderName(int loaderType) {
        switch (loaderType) {
            case LOADER_FORGE:
                return "forge";
            case LOADER_CAULDRON:
                return "cauldron";
            case LOADER_LITELOADER:
                return "liteloader";
            case LOADER_FABRIC:
                return "fabric";
            case LOADER_QUILT:
                return "quilt";
            case LOADER_NEOFORGE:
                return "neoforge";
            default:
                return "";
        }
    }

    private static String sanitizeFileName(String name) {
        if (name == null || name.isBlank()) {
            return "download.bin";
        }
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static String urlEncode(String s) {
        try {
            return java.net.URLEncoder.encode(s == null ? "" : s, java.nio.charset.StandardCharsets.UTF_8)
                    .replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
