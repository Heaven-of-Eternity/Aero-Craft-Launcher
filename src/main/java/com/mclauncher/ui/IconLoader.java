package com.mclauncher.ui;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.URL;
import java.nio.IntBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 图标加载：优先 ImageIO（可解码 PNG/JPEG/WebP，WebP 由 TwelveMonkeys 插件提供），
 * 失败再退回 JavaFX 自带解码。Modrinth 的 icon_url 是 WebP，JavaFX 读不了。
 *
 * <p>内存策略：按显示尺寸缩放后再缓存，避免把 512×512 原图整张留在堆里；
 * 缓存用 LRU + 字节预算，超出后淘汰最久未用的图。</p>
 */
public final class IconLoader {

    static {
        ImageIO.setUseCache(false);
        ImageIO.scanForPlugins();
    }

    private IconLoader() {
    }

    private static final java.nio.file.Path CACHE_DIR = com.mclauncher.CachePaths.sub("icons");

    /** 缓存预算：图标都是小图，48MB 足够覆盖常见页面 */
    private static final int MAX_CACHE_BYTES = 48 * 1024 * 1024;

    /** LRU：accessOrder=true，按 url@size 缓存 */
    private static final Map<String, Image> CACHE =
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
                    return false;   // 由 cachePut 按字节预算淘汰
                }
            };

    private static int cacheBytes;
    private static final Object CACHE_LOCK = new Object();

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

    /** 原尺寸加载（封面等需要大图的场景） */
    public static Image load(String url) {
        return load(url, 256);   // 默认上限 256px：图标/封面足够，避免原图常驻
    }

    /**
     * 按目标显示尺寸加载：图片解码后缩放到 maxSize（长边），显著减少常驻内存。
     *
     * @param size 长边像素上限；&lt;=0 表示保持原尺寸
     */
    public static Image load(String url, int size) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String key = url + "@" + size;
        Image cached = cacheGet(key);
        if (cached != null) {
            return cached;
        }
        java.nio.file.Path disk = cacheFile(url);
        if (disk != null && java.nio.file.Files.isRegularFile(disk)) {
            try {
                byte[] bytes = java.nio.file.Files.readAllBytes(disk);
                Image img = decode(bytes, size);
                if (img != null) {
                    cachePut(key, img);
                    return img;
                }
            } catch (Exception ignored) {
            }
        }
        byte[] raw = fetch(url);
        if (raw == null && url.startsWith("https://cdn.modrinth.com")) {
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
            Image img = decode(raw, size);
            if (img == null) {
                return null;
            }
            cachePut(key, img);
            return img;
        } catch (Exception e) {
            return null;
        }
    }

    private static Image decode(byte[] bytes, int size) {
        try {
            BufferedImage bf = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (bf == null) {
                return null;
            }
            if (size > 0 && (bf.getWidth() > size || bf.getHeight() > size)) {
                bf = scale(bf, size);
            }
            return toFxImage(bf);
        } catch (Exception e) {
            return null;
        }
    }

    /** 等比缩放到长边 = size，使用双线性插值保证小图标清晰 */
    private static BufferedImage scale(BufferedImage src, int size) {
        double ratio = (double) size / Math.max(src.getWidth(), src.getHeight());
        int w = Math.max(1, (int) Math.round(src.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(src.getHeight() * ratio));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,
                    java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /** 带 UA 与超时的抓取，避免图标请求永久卡住或 403 */
    private static byte[] fetch(String url) {
        try {
            java.net.HttpURLConnection conn =
                    (java.net.HttpURLConnection) new URL(url).openConnection();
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

    private static Image cacheGet(String key) {
        synchronized (CACHE_LOCK) {
            return CACHE.get(key);
        }
    }

    private static void cachePut(String key, Image image) {
        int bytes = (int) (image.getWidth() * image.getHeight() * 4);
        synchronized (CACHE_LOCK) {
            Image old = CACHE.put(key, image);
            if (old != null) {
                cacheBytes -= (int) (old.getWidth() * old.getHeight() * 4);
            }
            cacheBytes += bytes;
            java.util.Iterator<Map.Entry<String, Image>> it = CACHE.entrySet().iterator();
            while (cacheBytes > MAX_CACHE_BYTES && it.hasNext()) {
                Map.Entry<String, Image> eldest = it.next();
                cacheBytes -= (int) (eldest.getValue().getWidth()
                        * eldest.getValue().getHeight() * 4);
                it.remove();
            }
        }
    }

    /** 页面销毁时可主动释放缓存 */
    public static void clearCache() {
        synchronized (CACHE_LOCK) {
            CACHE.clear();
            cacheBytes = 0;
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
