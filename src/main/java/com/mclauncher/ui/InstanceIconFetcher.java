package com.mclauncher.ui;

import com.mclauncher.download.ModrinthApi;
import javafx.application.Platform;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 实例图标补全：实例目录缺少 icon.png 时，按实例名去 Modrinth 搜索整合包并下载封面。
 *
 * <p>只在标题能对上（归一化后互相包含）时才落盘，避免给"26.3"这类纯版本号实例
 * 配上错误图标。全部处理完后回调一次，供界面刷新。
 */
public final class InstanceIconFetcher {

    private InstanceIconFetcher() {
    }

    /** 异步补全所有缺图标的实例；onDone 在 FX 线程回调（参数为补全数量） */
    public static void fetchMissing(Path gameDir, List<String> instanceIds,
                                    Consumer<Integer> onDone) {
        Thread worker = new Thread(() -> {
            int fixed = 0;
            for (String id : instanceIds) {
                Path dir = gameDir.resolve("versions").resolve(id);
                if (Files.isRegularFile(dir.resolve("icon.png"))) {
                    continue;
                }
                // 同一名字可能有多个项目；逐个试，直到有一张能下载成功
                boolean ok = false;
                for (String url : findIconCandidates(id)) {
                    if (download(url, dir.resolve("icon.png"))) {
                        ok = true;
                        break;
                    }
                }
                if (ok) {
                    fixed++;
                }
            }
            int result = fixed;
            Platform.runLater(() -> {
                if (onDone != null) {
                    onDone.accept(result);
                }
            });
        }, "instance-icon-fetcher");
        worker.setDaemon(true);
        worker.start();
    }

    private static List<String> findIconCandidates(String instanceId) {
        List<String> urls = new ArrayList<>();
        try {
            String query = cleanName(instanceId);
            if (query.isBlank()) {
                return urls;
            }
            ModrinthApi.SearchResult sr = ModrinthApi.search(
                    query, "modpack", null, "relevance", 1, 8);
            String target = normalize(instanceId);
            for (ModrinthApi.Hit hit : sr.hits()) {
                String title = normalize(hit.title());
                if (title.isEmpty()) {
                    continue;
                }
                if (!title.contains(target) && !target.contains(title)) {
                    continue;
                }
                // 优先带 hash 的原始地址：/data/<id>/icon.png 这条路在镜像上会 400
                String raw = hit.rawIconUrl();
                String simple = hit.iconUrl();
                if (raw != null && !raw.isBlank()) {
                    urls.add(com.mclauncher.download.ModrinthApi.rewriteCdn(raw));
                }
                if (simple != null && !simple.isBlank()) {
                    urls.add(simple);
                }
            }
        } catch (Exception ignored) {
        }
        return urls;
    }

    /** 去掉版本号尾巴、括号注释，取可搜索的主名 */
    private static String cleanName(String id) {
        return id.replaceAll("\\[.*?]", "")
                .replaceAll("\\(.*?\\)", "")
                .replaceAll("(?i)\\b\\d+(\\.\\d+)*\\b", "")
                .replaceAll("[-_]?v?\\d[\\d.]*$", "")
                .trim();
    }

    private static String normalize(String value) {
        return value.toLowerCase()
                // 去掉中英文括号内容（版本号、平台标注等）
                .replaceAll("\\[.*?]", "")
                .replaceAll("\\(.*?\\)", "")
                .replaceAll("（.*?）", "")
                .replaceAll("【.*?】", "")
                // 去掉版本号与其余符号，只留字母与汉字
                .replaceAll("[0-9]+(\\.[0-9]+)*", "")
                .replaceAll("[^a-z\\u4e00-\\u9fa5]", "");
    }

    private static boolean download(String url, Path target) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(20_000);
            conn.setRequestProperty("User-Agent", "ACL/1.0");
            if (conn.getResponseCode() != 200) {
                conn.disconnect();
                return false;
            }
            byte[] bytes;
            try (var in = conn.getInputStream()) {
                bytes = in.readAllBytes();
            } finally {
                conn.disconnect();
            }
            if (bytes.length == 0) {
                return false;
            }
            // 用 ImageIO 解码（TwelveMonkeys 支持 WebP），统一写 PNG 给 JavaFX 用
            javax.imageio.ImageIO.setUseCache(false);
            var buffered = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (buffered == null) {
                return false;
            }
            javax.imageio.ImageIO.write(buffered, "png", target.toFile());
            return Files.size(target) > 0;
        } catch (Exception e) {
            try {
                Files.deleteIfExists(target);
            } catch (Exception ignored) {
            }
            return false;
        }
    }

    /** 供导入流程使用：直接按封面地址写入实例图标 */
    public static void applyIconUrl(String iconUrl, Path versionDir) {
        if (iconUrl == null || iconUrl.isBlank()) {
            return;
        }
        try {
            Files.createDirectories(versionDir);
        } catch (Exception ignored) {
        }
        download(iconUrl, versionDir.resolve("icon.png"));
    }

    /** 列出所有需要补图标的实例 id（跳过加载器补丁目录） */
    public static List<String> missingIconInstances(Path gameDir) {
        List<String> out = new ArrayList<>();
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return out;
        }
        try (var stream = Files.list(versions)) {
            stream.filter(Files::isDirectory).forEach(dir -> {
                String id = dir.getFileName().toString();
                String lower = id.toLowerCase();
                if (lower.startsWith("fabric-loader-") || lower.startsWith("quilt-loader-")) {
                    return;
                }
                if (!Files.isRegularFile(dir.resolve("icon.png"))) {
                    out.add(id);
                }
            });
        } catch (Exception ignored) {
        }
        return out;
    }
}
