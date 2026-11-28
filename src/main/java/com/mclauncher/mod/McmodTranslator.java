package com.mclauncher.mod;

import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用 MC 百科（mcmod.cn）把英文模组简介补成中文。
 * <p>流程：搜索 → 取第一个模组页 → 抓正文简介文本；结果写磁盘缓存，避免重复请求。
 */
public final class McmodTranslator {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final java.util.regex.Pattern CLASS_LINK =
            java.util.regex.Pattern.compile("/class/([0-9]+)[.]html");
    private static final Map<String, String> MEM = new ConcurrentHashMap<>();
    private static final String UA = "Mozilla/5.0 (ACL launcher)";

    private McmodTranslator() {
    }

    /** @return 中文简介（已去掉 HTML 与多余空白）；查不到返回 empty */
    public static Optional<String> chineseIntro(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        String key = query.trim().toLowerCase();
        String cached = MEM.get(key);
        if (cached != null) {
            return cached.isBlank() ? Optional.empty() : Optional.of(cached);
        }
        String disk = readDisk(key);
        if (disk != null) {
            MEM.put(key, disk);
            return Optional.of(disk);
        }
        // API 与网页抓取并行，谁先成功用谁（原来串行等待，慢时 10 秒以上）
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "mcmod-fetch");
                    t.setDaemon(true);
                    return t;
                });
        try {
            var apiFuture = pool.submit(() -> fetchFromApi(query));
            var htmlFuture = pool.submit(() -> {
                String id = searchClassId(query);
                if (id == null) {
                    return null;
                }
                String html = get("https://www.mcmod.cn/class/" + id + ".html");
                String text = extractIntro(html);
                if (text == null || text.length() < 10) {
                    return null;
                }
                return text.length() > 400 ? text.substring(0, 400) + "…" : text;
            });
            long deadline = System.currentTimeMillis() + 6000;
            String api = null;
            String text = null;
            while (System.currentTimeMillis() < deadline) {
                if (api == null && apiFuture.isDone()) {
                    try {
                        api = apiFuture.get();
                    } catch (Exception ignored) {
                    }
                }
                if (text == null && htmlFuture.isDone()) {
                    try {
                        text = htmlFuture.get();
                    } catch (Exception ignored) {
                    }
                }
                if (api != null || text != null) {
                    break;
                }
                Thread.sleep(80);
            }
            apiFuture.cancel(true);
            htmlFuture.cancel(true);
            String result = api != null ? api : text;
            if (result == null || result.isBlank()) {
                MEM.put(key, "");   // 负缓存：同一会话不再反复等
                return Optional.empty();
            }
            MEM.put(key, result);
            writeDisk(key, result);
            return Optional.of(result);
        } catch (Exception e) {
            return Optional.empty();
        } finally {
            pool.shutdownNow();
        }
    }

    /** 调 mcmod-api：拿到中文名 + 简介；失败返回 null 交给网页抓取兜底 */
    private static String fetchFromApi(String query) {
        try {
            String url = "https://mcmod-api.zkitefly.eu.org/s/key="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8);
            String json = get(url);
            if (json == null || json.isBlank() || !json.trim().startsWith("[")) {
                return null;
            }
            var arr = com.google.gson.JsonParser.parseString(json).getAsJsonArray();
            if (arr.isEmpty()) {
                return null;
            }
            var first = arr.get(0).getAsJsonObject();
            String chineseName = "";
            if (first.has("data") && first.get("data").isJsonObject()) {
                var data = first.getAsJsonObject("data");
                if (data.has("chinese_name") && !data.get("chinese_name").isJsonNull()) {
                    chineseName = data.get("chinese_name").getAsString();
                }
            }
            String desc = first.has("description") && !first.get("description").isJsonNull()
                    ? first.get("description").getAsString() : "";
            // 去掉 [h1=…] / [h2=…] 这类站内标记
            desc = desc.replaceAll("\\[[^\\]]*\\]", " ").replaceAll("\\s+", " ").trim();
            if (desc.length() > 400) {
                desc = desc.substring(0, 400) + "…";
            }
            if (desc.isEmpty() && chineseName.isEmpty()) {
                return null;
            }
            return chineseName.isEmpty() ? desc : chineseName + "：" + desc;
        } catch (Exception e) {
            return null;
        }
    }

    private static String searchClassId(String query) throws Exception {
        String url = "https://search.mcmod.cn/s?key="
                + URLEncoder.encode(query, StandardCharsets.UTF_8);
        Matcher m = CLASS_LINK.matcher(get(url));
        return m.find() ? m.group(1) : null;
    }

    private static String extractIntro(String html) {
        int idx = html.indexOf("text-area common-text");
        if (idx < 0) {
            return null;
        }
        int startTag = html.lastIndexOf('>', idx);
        int end = html.indexOf("</div>", startTag);
        if (startTag < 0 || end < 0) {
            return null;
        }
        String raw = html.substring(startTag + 1, end);
        String text = raw.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replaceAll("[ \t\r\n]+", " ")
                .trim();
        return text.isEmpty() ? null : text;
    }

    private static String get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(java.net.URI.create(url))
                .timeout(Duration.ofSeconds(4))
                .header("User-Agent", UA)
                .GET().build();
        HttpResponse<String> resp = HTTP.send(req,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return resp.statusCode() / 100 == 2 ? resp.body() : "";
    }

    private static Path diskFile(String key) {
        try {
            String hash = Integer.toHexString(key.hashCode());
            return com.mclauncher.CachePaths.sub("mcmod").resolve(hash + ".txt");
        } catch (Exception e) {
            return null;
        }
    }

    private static String readDisk(String key) {
        try {
            Path path = diskFile(key);
            return path != null && Files.isRegularFile(path) ? Files.readString(path) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeDisk(String key, String text) {
        try {
            Path path = diskFile(key);
            if (path != null) {
                Files.writeString(path, text);
            }
        } catch (Exception ignored) {
        }
    }
}
