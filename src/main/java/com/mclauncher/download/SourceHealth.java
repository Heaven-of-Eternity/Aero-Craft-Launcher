package com.mclauncher.download;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 下载源健康检查：对候选 URL 做短超时探测，按实测延迟排序。
 * 结果缓存 10 分钟，避免每次下载都探测。
 */
public final class SourceHealth {

    private record Probe(long latencyMs, long at) {
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(1500))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final Map<String, Probe> CACHE = new ConcurrentHashMap<>();
    private static final long TTL_MS = Duration.ofMinutes(10).toMillis();

    private SourceHealth() {
    }

    private static String hostKey(String url) {
        try {
            URI u = URI.create(url);
            return u.getScheme() + "://" + u.getAuthority();
        } catch (Exception e) {
            return url;
        }
    }

    /** 探测单个 URL 的响应耗时；失败返回 Long.MAX_VALUE（按 host 缓存） */
    public static long latency(String url) {
        String key = hostKey(url);
        Probe cached = CACHE.get(key);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.at() < TTL_MS) {
            return cached.latencyMs();
        }
        long start = System.nanoTime();
        long latency;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(1500))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .header("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION)
                    .build();
            HttpResponse<Void> resp = HTTP.send(req, HttpResponse.BodyHandlers.discarding());
            latency = resp.statusCode() / 100 == 2 || resp.statusCode() == 302
                    ? (System.nanoTime() - start) / 1_000_000 : Long.MAX_VALUE;
        } catch (Exception e) {
            latency = Long.MAX_VALUE;
        }
        CACHE.put(key, new Probe(latency, now));
        return latency;
    }

    /** 小文件下载：不做额外探测，仅复用已缓存的主机延迟，避免几百个资源各发一次 HEAD */
    public static List<String> orderForSmallFile(List<String> candidates) {
        if (candidates == null || candidates.size() < 2) {
            return candidates;
        }
        List<String> sorted = new ArrayList<>(candidates);
        sorted.sort(java.util.Comparator.comparingLong(url -> {
            Probe cached = CACHE.get(hostKey(url));
            return cached == null ? 0L : cached.latencyMs();
        }));
        return sorted;
    }

    /** 多源排序：延迟低的在前；全部失败时保持原顺序 */
    public static List<String> order(List<String> candidates) {
        if (candidates == null || candidates.size() < 2) {
            return candidates;
        }
        List<String> copy = new ArrayList<>(candidates);
        List<long[]> latencies = new ArrayList<>();
        boolean anyOk = false;
        for (String url : copy) {
            long l = latency(url);
            latencies.add(new long[]{l});
            anyOk |= l != Long.MAX_VALUE;
        }
        if (!anyOk) {
            return copy;
        }
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < copy.size(); i++) {
            idx.add(i);
        }
        idx.sort(Comparator.comparingLong(i -> latencies.get(i)[0]));
        List<String> sorted = new ArrayList<>();
        for (int i : idx) {
            sorted.add(copy.get(i));
        }
        return sorted;
    }
}
