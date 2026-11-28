package com.mclauncher.ui;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.URL;
import java.nio.IntBuffer;

/**
 * 图标加载：优先 ImageIO（可解码 PNG/JPEG/WebP，WebP 由 TwelveMonkeys 插件提供），
 * 失败再退回 JavaFX 自带解码。Modrinth 的 icon_url 是 WebP，JavaFX 读不了。
 */
public final class IconLoader {

    static {
        ImageIO.setUseCache(false);
        ImageIO.scanForPlugins();
    }

    private IconLoader() {
    }

    /**
     * 返回可用的 JavaFX 图片；地址为空或解码失败返回 null（调用方负责占位）。
     *
     * <p>只用 ImageIO，不用 {@code new Image(url, true)}：后者是异步加载，
     * HTTP 400 时也会立刻返回非 null 对象，会让调用方误以为成功、
     * 从而放弃后续的 webp 回退 —— 这正是资源包图标整片空白的根因。</p>
     */
    /** 图标磁盘缓存：跨会话复用，第二次打开抽屉基本秒出 */
    private static final java.nio.file.Path CACHE_DIR = com.mclauncher.CachePaths.sub("icons");

    private static java.nio.file.Path cacheFile(String url) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return CACHE_DIR.resolve(sb + ".img");
        } catch (Exception e) {
            return null;
        }
    }

    /** URL → 已解码图片，避免同一图标重复下载与解码 */
    private static final java.util.Map<String, Image> CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static Image load(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        // MCIM 镜像：图标同样从 mod.mcimirror.top 取
        Image cached = CACHE.get(url);
        if (cached != null) {
            return cached;
        }
        java.nio.file.Path disk = cacheFile(url);
        if (disk != null && java.nio.file.Files.isRegularFile(disk)) {
            try {
                byte[] bytes = java.nio.file.Files.readAllBytes(disk);
                BufferedImage bf = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
                if (bf != null) {
                    Image img = toFxImage(bf);
                    CACHE.put(url, img);
                    return img;
                }
            } catch (Exception ignored) {
            }
        }
        byte[] raw = fetch(url);
        if (raw == null && url.startsWith("https://cdn.modrinth.com")) {
            // 官方 CDN 失败时再试镜像
            raw = fetch(com.mclauncher.download.ModrinthApi.rewriteCdn(url));
        }
        if (raw == null) {
            return null;
        }
        try {
            if (disk != null) {
                try {
                    java.nio.file.Files.createDirectories(CACHE_DIR);
                    java.nio.file.Files.write(disk, raw);
                } catch (Exception ignored) {
                }
            }
            BufferedImage bf = ImageIO.read(new java.io.ByteArrayInputStream(raw));
            if (bf == null) {
                return null;
            }
            Image img = toFxImage(bf);
            CACHE.put(url, img);
            return img;
        } catch (Exception e) {
            return null;
        }
    }

    /** 带 UA 与超时的抓取，避免图标请求永久卡住或 403 */
    private static byte[] fetch(String url) {
        try {
            java.net.HttpURLConnection conn =
                    (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "ACL/1.0.0");
            try (InputStream in = conn.getInputStream()) {
                return in.readAllBytes();
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static Image toFxImage(BufferedImage bf) {
        int w = bf.getWidth();
        int h = bf.getHeight();
        WritableImage wi = new WritableImage(w, h);
        int[] argb = bf.getRGB(0, 0, w, h, null, 0, w);
        wi.getPixelWriter().setPixels(0, 0, w, h,
                PixelFormat.getIntArgbInstance(), IntBuffer.wrap(argb), w);
        return wi;
    }
}
