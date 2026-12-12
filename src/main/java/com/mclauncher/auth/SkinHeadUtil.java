package com.mclauncher.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mclauncher.AppInfo;
import com.mclauncher.config.Account;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.Consumer;

/**
 * 皮肤头部 / 本地头像异步加载工具。
 * 正版（microsoft）账号：请求 Mojang sessionserver 解析皮肤 URL，下载 64x64 皮肤，
 * 用 viewport 截取 8x8 头部区域并缩放到 48x48；离线账号：加载 avatarPath 本地图片并缩放到 48x48。
 * 任何失败 / 超时（3s）均回退为 null，由 UI 展示默认占位头像；全程异常捕获，不阻塞 UI 线程。
 */
public final class SkinHeadUtil {

    private static final int HEAD_SIZE = 40;
    /** 头像响应上限：防止第三方头像源返回超大文件拖垮内存 */
    private static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;
    /** 头像 API 基址（启动时由配置注入；空 = 不启用） */
    private static volatile String avatarApiBase = "";
    /** 头像 API 最近一次失败时间：5 分钟内不再重试，避免每次刷新都等超时 */
    private static volatile long avatarApiFailedAt;

    /** uuid → {skinUrl, capeUrl, fetchedAt}，5 分钟内复用，避免并发请求被限流 */
    private static final java.util.Map<String, Object[]> textureCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 自定义皮肤变更后清掉缓存，下一次强制重新读取 */
    public static void invalidateSkin(String accountId) {
        skinCache.keySet().removeIf(k -> k.startsWith(accountId + "|"));
    }

    /** 彻底清掉某账号的头部缓存（内存 + 磁盘），换皮肤后用于让侧栏/列表立即刷新 */
    public static void clearHeads(String accountId) {
        headCache.keySet().removeIf(k -> k.startsWith(accountId + "|"));
        try (var stream = java.nio.file.Files.list(com.mclauncher.CachePaths.sub("heads"))) {
            for (java.nio.file.Path p : stream.toList()) {
                // 头部缓存文件名是 skinKey 的哈希，无法按 id 反查：直接全部清理（体积很小）
                java.nio.file.Files.deleteIfExists(p);
            }
        } catch (Exception ignored) {
        }
    }

    public static void setAvatarApiBase(String base) {
        avatarApiBase = base == null ? "" : base.trim();
    }
    private static final int TIMEOUT_MS = 3000;

    private SkinHeadUtil() {
    }

    /**
     * 异步加载头像（后台线程执行）。
     * 成功回调 48x48 头像图；失败 / 超时 / 无可用头像源时回调 null，UI 自行展示占位头像。
     */
    /** 皮肤磁盘缓存：跨启动复用，避免每次打开账号页都联网 */
    private static final java.util.Map<String, Image> SKIN_DISK_MEM =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Path skinDiskFile(String key) {
        try {
            Path dir = com.mclauncher.CachePaths.sub("skins");
            String hash = Integer.toHexString(key.hashCode());
            return dir.resolve(hash + ".png");
        } catch (Exception e) {
            return null;
        }
    }

    private static Image loadSkinFromDisk(String key) {
        Image cached = SKIN_DISK_MEM.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            Path file = skinDiskFile(key);
            if (file != null && Files.isRegularFile(file)) {
                Image img = new Image(file.toUri().toString(), 0, 0, true, true);
                if (!img.isError()) {
                    SKIN_DISK_MEM.put(key, img);
                    return img;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void saveSkinToDisk(String key, Image image) {
        try {
            Path file = skinDiskFile(key);
            if (file == null || image == null) {
                return;
            }
            int w = (int) image.getWidth();
            int h = (int) image.getHeight();
            java.awt.image.BufferedImage buffered =
                    new java.awt.image.BufferedImage(w, h,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var reader = image.getPixelReader();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    buffered.setRGB(x, y, reader.getArgb(x, y));
                }
            }
            javax.imageio.ImageIO.write(buffered, "png", file.toFile());
            SKIN_DISK_MEM.put(key, image);
        } catch (Exception ignored) {
        }
    }

    /** 原始皮肤缓存（accountId → 64×64），切换账号时直接命中，避免重复请求 */
    private static final java.util.Map<String, Image> skinCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static String skinKey(Account account) {
        return account == null ? "" : account.getId() + "|" + account.getType()
                + "|" + account.getAvatarPath();
    }

    /** 头像磁盘缓存目录（按账号 + 尺寸） */
    private static Path headDiskFile(Account account, int size) {
        try {
            Path dir = com.mclauncher.CachePaths.sub("heads");
            String key = skinKey(account) + "|" + size;
            return dir.resolve(Integer.toHexString(key.hashCode()) + ".png");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 头像快速通道：内存 → 磁盘头像缓存 → 皮肤（内存/磁盘/网络）→ 渲染并落盘。
     * 命中磁盘时同步回调，账号列表刷新可做到零等待。
     */
    public static void loadHeadCached(Account account, int size, Consumer<Image> onReady) {
        if (account == null) {
            return;
        }
        String key = skinKey(account) + "|" + size;
        Image mem = headCache.get(key);
        if (mem != null) {
            onReady.accept(mem);
            return;
        }
        Path disk = headDiskFile(account, size);
        if (disk != null && Files.isRegularFile(disk)) {
            try {
                Image img = new Image(disk.toUri().toString(), size, size, true, true);
                if (!img.isError()) {
                    headCache.put(key, img);
                    onReady.accept(img);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        loadSkin(account, skin -> {
            Image head = headFromSkin(skin, size);
            if (head == null) {
                return;
            }
            headCache.put(key, head);
            if (disk != null) {
                try {
                    java.awt.image.BufferedImage buffered =
                            new java.awt.image.BufferedImage(size, size,
                                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    var reader = head.getPixelReader();
                    for (int y = 0; y < size; y++) {
                        for (int x = 0; x < size; x++) {
                            buffered.setRGB(x, y, reader.getArgb(x, y));
                        }
                    }
                    javax.imageio.ImageIO.write(buffered, "png", disk.toFile());
                } catch (Exception ignored) {
                }
            }
            onReady.accept(head);
        });
    }

    /** 头像内存缓存：避免侧栏刷新时重复下载/渲染 */
    private static final java.util.Map<String, Image> headCache = new java.util.concurrent.ConcurrentHashMap<>();

    public static void fetchHeadImage(Account account, Consumer<Image> onSuccess) {
        fetchHeadImage(account, HEAD_SIZE, onSuccess);
    }

    /** 指定渲染尺寸（必须是 8 的整数倍，才能保证像素对齐不模糊） */
    public static void fetchHeadImage(Account account, int size, Consumer<Image> onSuccess) {
        String cacheKey = account == null ? "" : account.getId() + "|" + account.getType()
                + "|" + account.getAvatarPath();
        Image cached = headCache.get(cacheKey);
        if (cached != null) {
            onSuccess.accept(cached);
            return;
        }
        Thread worker = new Thread(() -> {
            Image source = null;
            boolean fromApi = false;
            try {
                if (account != null && "microsoft".equals(account.getType())) {
                    // 优先用 headshot API（按玩家名返回渲染好的头像），失败再走 Mojang 皮肤
                    source = loadHeadFromApi(account.getName());
                    if (source != null) {
                        fromApi = true;
                    } else {
                        source = loadMicrosoftHead(account.getUuid());
                    }
                    // 不在这里回退默认皮肤：留给调用方判断，避免把占位图写进缓存
                } else if (account != null) {
                    // 离线账号：uapis 按玩家名查皮肤 → 本地自定义头像 → 内置默认皮肤
                    if (account.getAvatarPath() != null
                            && !account.getAvatarPath().isBlank()) {
                        source = loadLocalImage(account.getAvatarPath());
                    }
                    if (source == null) {
                        source = loadSkinFromMojangName(account.getName());
                    }
                    if (source == null) {
                        source = loadSkinFromUapis(account.getName());
                    }
                }
            } catch (Exception ignored) {
                source = null;
            }
            final Image src = source;
            final boolean apiImage = fromApi;
            Platform.runLater(() -> {
                Image result = null;
                if (src != null && !src.isError()) {
                    try {
                        if (apiImage) {
                            // headshot API 的成品图：直接缩放，不做皮肤采样
                            ImageView view = new ImageView(src);
                            view.setFitWidth(size);
                            view.setFitHeight(size);
                            view.setSmooth(true);
                            WritableImage snap = view.snapshot(null, null);
                            if (!snap.isError()) {
                                result = snap;
                            }
                        } else if (src.getWidth() == 64 && src.getHeight() == 64) {
                            // 正版皮肤头位于 64x64 皮肤的 (8,8) 8x8 区域：
                            // 直接按像素块放大，避免任何插值导致的模糊
                            result = renderHead(src, size);
                        } else {
                            ImageView view = new ImageView(src);
                            view.setFitWidth(size);
                            view.setFitHeight(size);
                            WritableImage snap = view.snapshot(null, null);
                            if (!snap.isError()) {
                                result = snap;
                            }
                        }
                    } catch (Exception ignored) {
                        result = null;
                    }
                }
                if (result != null) {
                    headCache.put(cacheKey, result);
                }
                onSuccess.accept(result);
            });
        }, "skin-head-loader");
        worker.setDaemon(true);
        worker.start();
    }


    /**
     * 平面头像：正面 (8,8) 8x8 + 帽子层 (40,8) 按 alpha 合成，再按整数像素块放大。
     * 与 HMCL / PCL 的账号头像一致——完整头像、无立体投影、边缘锐利。
     */
    private static WritableImage renderHead(Image skin, int size) {
        WritableImage out = new WritableImage(size, size);
        var reader = skin.getPixelReader();
        var writer = out.getPixelWriter();
        for (int y = 0; y < size; y++) {
            int py = y * 8 / size;
            for (int x = 0; x < size; x++) {
                int px = x * 8 / size;
                int base = reader.getArgb(8 + px, 8 + py);
                int hat = reader.getArgb(40 + px, 8 + py);
                writer.setArgb(x, y, blend(hat, base));
            }
        }
        return out;
    }

    /** 把 over 叠在 under 上（非预乘 ARGB） */
    private static int blend(int over, int under) {
        int a = (over >>> 24) & 0xFF;
        if (a == 0) {
            return under;
        }
        if (a == 255) {
            return over;
        }
        double alpha = a / 255.0;
        int r = (int) Math.round(((over >> 16) & 0xFF) * alpha + ((under >> 16) & 0xFF) * (1 - alpha));
        int g = (int) Math.round(((over >> 8) & 0xFF) * alpha + ((under >> 8) & 0xFF) * (1 - alpha));
        int b = (int) Math.round((over & 0xFF) * alpha + (under & 0xFF) * (1 - alpha));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** 由 64×64 皮肤直接渲染头像（复用统一皮肤缓存，保证侧栏与账号页一致） */
    public static Image headFromSkin(Image skin, int size) {
        if (skin == null || skin.isError() || skin.getWidth() < 64
                || skin.getHeight() < 64) {
            return null;
        }
        try {
            return renderHead(skin, size);
        } catch (Exception e) {
            return null;
        }
    }

    /** 通过 minecraft-headshot-api 获取头像（/head/{username}），失败返回 null */
    private static Image loadHeadFromApi(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        try {
            String base = avatarApiBase;
            if (base == null || base.isBlank()) {
                return null;
            }
            if (System.currentTimeMillis() - avatarApiFailedAt < 5 * 60_000L) {
                return null;
            }
            String url = base.replaceAll("/+$", "") + "/head/"
                    + java.net.URLEncoder.encode(username, StandardCharsets.UTF_8);
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(600);
            conn.setReadTimeout(600);
            conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
            if (conn.getResponseCode() != 200) {
                avatarApiFailedAt = System.currentTimeMillis();
                return null;
            }
            byte[] bytes;
            try (InputStream in = conn.getInputStream()) {
                bytes = readLimited(in, MAX_AVATAR_BYTES);
            } finally {
                conn.disconnect();
            }
            if (bytes == null) {
                return null;
            }
            if (bytes.length == 0) {
                return null;
            }
            javax.imageio.ImageIO.setUseCache(false);
            var buffered = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (buffered == null) {
                return null;
            }
            int w = buffered.getWidth();
            int h = buffered.getHeight();
            WritableImage out = new WritableImage(w, h);
            var writer = out.getPixelWriter();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    writer.setArgb(x, y, buffered.getRGB(x, y));
                }
            }
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 超限返回 null，调用方按"没有头像"处理 */
    private static byte[] readLimited(InputStream in, int max) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(8192);
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) {
                return null;
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** 正版：sessionserver 解析皮肤 URL → 下载 64x64 皮肤图 */

    /** 拉取账号的皮肤/披风地址（一次请求，带 5 分钟缓存） */
    private static String[] fetchTextures(String uuid) {
        if (uuid == null || uuid.isBlank()) {
            return new String[]{null, null};
        }
        String key = uuid.replace("-", "").toLowerCase(java.util.Locale.ROOT);
        Object[] cached = textureCache.get(key);
        if (cached != null && System.currentTimeMillis() - (long) cached[2] < 5 * 60_000L) {
            return new String[]{(String) cached[0], (String) cached[1]};
        }
        String skin = null;
        String cape = null;
        try {
            URL url = new URL("https://sessionserver.mojang.com/session/minecraft/profile/" + key);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
            if (conn.getResponseCode() == 200) {
                String json;
                try (InputStream in = conn.getInputStream()) {
                    json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                skin = parseTextureUrl(json, "SKIN");
                cape = parseTextureUrl(json, "CAPE");
            }
            conn.disconnect();
        } catch (Exception ignored) {
        }
        if (skin != null) {
            textureCache.put(key, new Object[]{skin, cape, System.currentTimeMillis()});
        }
        return new String[]{skin, cape};
    }

    private static Image loadMicrosoftHead(String uuid) throws Exception {
        String skinUrl = fetchTextures(uuid)[0];
        return skinUrl == null ? null : loadImageFromUrl(skinUrl);
    }

    /** 解析 sessionserver 响应，取 textures.{type}.url（SKIN / CAPE） */
    private static String parseTextureUrl(String json, String type) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonArray properties = root.has("properties")
                ? root.getAsJsonArray("properties") : null;
        if (properties == null) {
            return null;
        }
        for (JsonElement element : properties) {
            JsonObject prop = element.getAsJsonObject();
            if (!"textures".equals(prop.get("name").getAsString())) {
                continue;
            }
            String base64 = prop.get("value").getAsString();
            String inner = new String(Base64.getDecoder().decode(base64),
                    StandardCharsets.UTF_8);
            JsonObject textures = JsonParser.parseString(inner).getAsJsonObject()
                    .getAsJsonObject("textures");
            if (textures != null && textures.has(type)) {
                JsonObject skin = textures.getAsJsonObject(type);
                if (skin != null && skin.has("url")) {
                    return skin.get("url").getAsString();
                }
            }
        }
        return null;
    }

    /** 下载远程图片（同步阻塞加载，带 3s 超时） */
    private static Image loadImageFromUrl(String imageUrl) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(imageUrl).openConnection();
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
        try (InputStream in = conn.getInputStream()) {
            return new Image(new ByteArrayInputStream(in.readAllBytes()));
        } finally {
            conn.disconnect();
        }
    }

    /** 加载本地头像图片（同步加载，保证返回时状态可用） */


    /** 按玩家名生成不同色调的皮肤，避免所有离线号都是同一张 Steve */
    private static final java.util.Map<String, Image> GENERATED =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Image generatedSkin(String name) {
        String key = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        Image cached = GENERATED.get(key);
        if (cached != null) {
            return cached;
        }
        Image base = defaultSkin();
        try {
            double hue = Math.abs(key.hashCode()) % 360;
            var reader = base.getPixelReader();
            WritableImage out = new WritableImage(64, 64);
            var writer = out.getPixelWriter();
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    int argb = reader.getArgb(x, y);
                    if (((argb >>> 24) & 0xFF) == 0) {
                        continue;
                    }
                    javafx.scene.paint.Color c = javafx.scene.paint.Color.rgb(
                            (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
                    javafx.scene.paint.Color tinted = javafx.scene.paint.Color.hsb(
                            hue, c.getSaturation() * 0.35, c.getBrightness());
                    writer.setArgb(x, y, (0xFF << 24)
                            | ((int) (tinted.getRed() * 255) << 16)
                            | ((int) (tinted.getGreen() * 255) << 8)
                            | (int) (tinted.getBlue() * 255));
                }
            }
            GENERATED.put(key, out);
            return out;
        } catch (Exception e) {
            return base;
        }
    }

    /** 内置默认皮肤（Steve 风格），保证离线账号也有头像可显示 */
    /** 当前展示的是不是内置占位皮肤（网络/查询失败时的兜底） */
    public static boolean isDefaultSkin(Image image) {
        return image != null && image == DEFAULT_SKIN;
    }

    private static volatile Image DEFAULT_SKIN;

    private static Image defaultSkin() {
        if (DEFAULT_SKIN != null) {
            return DEFAULT_SKIN;
        }
        WritableImage skin = new WritableImage(64, 64);
        var writer = skin.getPixelWriter();
        int hair = 0xFF3B2A1A;
        int skinTone = 0xFFC69C6D;
        int eyeWhite = 0xFFF2F2F2;
        int eyeBlue = 0xFF4A6FA5;
        int mouth = 0xFF6B4A2F;
        // 整张脸先铺肤色
        for (int y = 8; y < 16; y++) {
            for (int x = 8; x < 16; x++) {
                writer.setArgb(x, y, skinTone);
            }
        }
        // 头发：顶部两行 + 左右两列
        for (int x = 8; x < 16; x++) {
            writer.setArgb(x, 8, hair);
            writer.setArgb(x, 9, hair);
        }
        for (int y = 8; y < 12; y++) {
            writer.setArgb(8, y, hair);
            writer.setArgb(15, y, hair);
        }
        // 眼睛
        writer.setArgb(9, 12, eyeWhite);
        writer.setArgb(10, 12, eyeBlue);
        writer.setArgb(13, 12, eyeWhite);
        writer.setArgb(14, 12, eyeBlue);
        // 嘴
        for (int x = 10; x < 14; x++) {
            writer.setArgb(x, 14, mouth);
        }
        // 顶面/侧面也给个接近的底色，避免 3D 视角出现透明洞
        for (int y = 0; y < 8; y++) {
            for (int x = 8; x < 24; x++) {
                writer.setArgb(x, y, hair);
            }
        }
        DEFAULT_SKIN = skin;
        return skin;
    }


    /** 读取原始 64×64 皮肤（正版走 sessionserver，离线走 uapis/本地/默认），供 3D 预览使用 */
    public static void loadSkin(Account account, Consumer<Image> onSuccess) {
        if (account == null) {
            onSuccess.accept(defaultSkin());
            return;
        }
        String key = skinKey(account);
        Image cached = skinCache.get(key);
        if (cached == null) {
            cached = loadSkinFromDisk(key);
            if (cached != null) {
                skinCache.put(key, cached);
            }
        }
        if (cached != null) {
            onSuccess.accept(cached);
            return;
        }
        Thread worker = new Thread(() -> {
            Image source = null;
            try {
                if ("authlib".equals(account.getType())) {
                    String skinUrl = LittleSkinService.fetchSkinUrl(
                            account.getAuthServer(), account.getUuid());
                    if (skinUrl != null) {
                        source = loadImageFromUrl(skinUrl);
                    }
                    if (source == null && account.getAvatarPath() != null
                            && !account.getAvatarPath().isBlank()) {
                        source = loadLocalImage(account.getAvatarPath());
                    }
                } else if ("microsoft".equals(account.getType())) {
                    source = loadMicrosoftHead(account.getUuid());
                } else {
                    if (account.getAvatarPath() != null
                            && !account.getAvatarPath().isBlank()) {
                        source = loadLocalImage(account.getAvatarPath());
                    }
                    if (source == null) {
                        source = loadSkinFromMojangName(account.getName());
                    }
                    if (source == null) {
                        source = loadSkinFromUapis(account.getName());
                    }
                }
            } catch (Exception ignored) {
                source = null;
            }
            // 只有拿到真实皮肤才写缓存：默认皮肤只是临时占位，
            // 一旦缓存住就再也不会重试，表现为"离线号头像一直不对"
            boolean isDefault = source == null || source.isError();
            try {
                java.nio.file.Files.writeString(
                        java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "acl-skin.log"),
                        account.getName() + " type=" + account.getType()
                                + " avatar=" + account.getAvatarPath()
                                + " isDefault=" + isDefault
                                + " size=" + (source == null ? "null" : source.getWidth() + "x" + source.getHeight())
                                + System.lineSeparator(),
                        java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (Exception ignored) {
            }
            final Image result = isDefault ? generatedSkin(account.getName()) : source;
            if (!isDefault) {
                skinCache.put(key, result);
                saveSkinToDisk(key, result);
            }
            Platform.runLater(() -> onSuccess.accept(result));
        }, "skin-preview");
        worker.setDaemon(true);
        worker.start();
    }


    /** 加载披风贴图（64×32）；无披风/离线账号回调 null */
    public static void loadCape(Account account, Consumer<Image> onSuccess) {
        if (account == null || !"microsoft".equals(account.getType())) {
            onSuccess.accept(null);
            return;
        }
        Thread worker = new Thread(() -> {
            Image image = null;
            try {
                String capeUrl = fetchTextures(account.getUuid())[1];
                if (capeUrl != null && !capeUrl.isBlank()) {
                    image = loadImageFromUrl(capeUrl);
                }
            } catch (Exception ignored) {
                image = null;
            }
            final Image result = image;
            Platform.runLater(() -> onSuccess.accept(result));
        }, "cape-loader");
        worker.setDaemon(true);
        worker.start();
    }

    /** 通过 uapis 按玩家名查询皮肤（离线账号也能显示真实皮肤） */
    /** 按玩家名走 Mojang 官方 API 查皮肤（离线号若名字真实存在也能拿到原版皮肤） */
    private static Image loadSkinFromMojangName(String username) {
        try {
            String url = "https://api.mojang.com/users/profiles/minecraft/"
                    + java.net.URLEncoder.encode(username, StandardCharsets.UTF_8);
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
            if (conn.getResponseCode() != 200) {
                conn.disconnect();
                return null;
            }
            String json;
            try (InputStream in = conn.getInputStream()) {
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } finally {
                conn.disconnect();
            }
            var root = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("id")) {
                return null;
            }
            String uuid = root.get("id").getAsString();
            String skinUrl = fetchTextures(uuid)[0];
            return skinUrl == null ? null : loadImageFromUrl(skinUrl);
        } catch (Exception e) {
            return null;
        }
    }

    /** uapis 限流退避：命中「请求过于频繁」后 2 分钟内不再请求 */
    private static volatile long uapisBlockedUntil;
    private static final java.util.concurrent.atomic.AtomicLong UAPIS_LAST_CALL =
            new java.util.concurrent.atomic.AtomicLong(0);
    /** 串行化 + 最小间隔 1.1s，避免并发把自己打成 429 */
    private static final java.util.concurrent.ExecutorService UAPIS_POOL =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "uapis-lookup");
                t.setDaemon(true);
                return t;
            });

    private static Image loadSkinFromUapis(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        if (System.currentTimeMillis() < uapisBlockedUntil) {
            return null;   // 正在退避期，直接放弃，调用方退回本地/生成皮肤
        }
        try {
            // 串行节流：提交到单线程池，保证同一时刻只有一个请求且间隔 ≥1.1s
            var future = UAPIS_POOL.submit(() -> {
                long wait = UAPIS_LAST_CALL.get() + 1100 - System.currentTimeMillis();
                if (wait > 0) {
                    try {
                        Thread.sleep(wait);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
                UAPIS_LAST_CALL.set(System.currentTimeMillis());
                return lookupUapis(username);
            });
            return future.get(12, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            return null;
        }
    }

    private static Image lookupUapis(String username) {
        try {
            String url = "https://uapis.cn/api/v1/game/minecraft/userinfo?username="
                    + java.net.URLEncoder.encode(username, StandardCharsets.UTF_8);
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
            if (conn.getResponseCode() != 200) {
                return null;
            }
            String json;
            try (InputStream in = conn.getInputStream()) {
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } finally {
                conn.disconnect();
            }
            var root = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (root.has("error")) {
                String err = root.get("error").getAsString();
                if (err.contains("频繁") || err.contains("rate")) {
                    uapisBlockedUntil = System.currentTimeMillis() + 45_000L;
                }
                return null;
            }
            if (!root.has("skin_url")) {
                return null;
            }
            String skinUrl = root.get("skin_url").getAsString();
            if (skinUrl == null || skinUrl.isBlank()) {
                return null;
            }
            skinUrl = skinUrl.replaceFirst("^http://", "https://");
            return loadImageFromUrl(skinUrl);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Image loadLocalImage(String path) {
        File file = new File(path);
        if (!file.isFile()) {
            return null;
        }
        try (InputStream in = new FileInputStream(file)) {
            return new Image(in);
        } catch (Exception e) {
            return null;
        }
    }
}
