package com.mclauncher.auth;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * 正版账号上传皮肤：POST https://api.minecraftservices.com/minecraft/profile/skins
 * multipart/form-data，字段 variant（classic/slim）与 file（PNG 原始字节）。
 */
public final class SkinUploader {

    /** 官方皮肤接口；可用 -Dacl.skin.api 覆盖（仅用于本地联调/测试） */
    private static String url() {
        return System.getProperty("acl.skin.api",
                "https://api.minecraftservices.com/minecraft/profile/skins");
    }

    private SkinUploader() {
    }

    /** 读取 PNG 尺寸，用于校验与判断 slim（经典 64×64 / 1.8 版 64×32） */
    public record PngSize(int width, int height) {
    }

    public static PngSize readSize(Path png) throws IOException {
        byte[] data = Files.readAllBytes(png);
        if (data.length < 24 || (data[0] & 0xFF) != 0x89 || data[1] != 'P' || data[2] != 'N'
                || data[3] != 'G') {
            throw new IOException("不是有效的 PNG 文件");
        }
        int w = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16)
                | ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
        int h = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16)
                | ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
        return new PngSize(w, h);
    }

    /** 上传皮肤；variant 只接受 classic / slim */
    public static void upload(String accessToken, Path png, String variant) throws IOException {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IOException("当前账号没有可用的访问令牌，请重新登录正版账号");
        }
        PngSize size = readSize(png);
        if (!(size.width() == 64 && (size.height() == 64 || size.height() == 32))) {
            throw new IOException("皮肤必须是 64×64 或 64×32 的 PNG，当前是 "
                    + size.width() + "×" + size.height());
        }
        String boundary = "----ACL" + System.nanoTime();
        byte[] fileBytes = Files.readAllBytes(png);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String head = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"variant\"\r\n\r\n"
                + ("slim".equals(variant) ? "slim" : "classic") + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n";
        body.write(head.getBytes(StandardCharsets.UTF_8));
        body.write(fileBytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url()))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        try {
            HttpResponse<String> resp = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                throw new IOException("上传失败（HTTP " + resp.statusCode() + "）："
                        + shortBody(resp.body()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("上传被中断", e);
        }
    }

    private static String shortBody(String body) {
        if (body == null) {
            return "";
        }
        String s = body.replaceAll("\s+", " ").trim();
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }
}
