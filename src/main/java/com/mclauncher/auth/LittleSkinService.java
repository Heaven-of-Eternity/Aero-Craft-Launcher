package com.mclauncher.auth;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mclauncher.AppInfo;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 皮肤站（Yggdrasil / authlib-injector 协议）登录。
 *
 * <p>默认站点 LittleSkin：{@code https://littleskin.cn/api/yggdrasil}。
 * 只依赖标准 {@code /authserver/authenticate} 与 {@code /authserver/refresh}，
 * 其它兼容 authlib-injector 的皮肤站填各自的 API 根地址即可。
 */
public final class LittleSkinService {

    public static final String DEFAULT_SERVER = "https://littleskin.cn/api/yggdrasil";
    private static final int TIMEOUT_MS = 15000;

    private LittleSkinService() {
    }

    /** 登录结果 */
    public record Session(String name, String uuid, String accessToken, String server) {
    }

    /** 账号密码登录 */
    public static Session login(String server, String email, String password) throws Exception {
        String base = normalize(server);
        JsonObject body = new JsonObject();
        body.addProperty("username", email);
        body.addProperty("password", password);
        body.addProperty("clientToken", UUID.randomUUID().toString());
        JsonObject agent = new JsonObject();
        agent.addProperty("name", "Minecraft");
        agent.addProperty("version", 1);
        body.add("agent", agent);
        body.addProperty("requestUser", false);

        JsonObject resp = post(base + "/authserver/authenticate", body);
        String token = resp.get("accessToken").getAsString();
        JsonObject profile = resp.has("selectedProfile") && !resp.get("selectedProfile").isJsonNull()
                ? resp.getAsJsonObject("selectedProfile")
                : resp.getAsJsonArray("availableProfiles").get(0).getAsJsonObject();
        String id = profile.get("id").getAsString();
        String name = profile.get("name").getAsString();
        return new Session(name, id, token, base);
    }

    /** 用已有 accessToken 续期；失败抛异常，由调用方提示重新登录 */
    public static Session refresh(String server, String accessToken) throws Exception {
        String base = normalize(server);
        JsonObject body = new JsonObject();
        body.addProperty("accessToken", accessToken);
        body.addProperty("clientToken", UUID.randomUUID().toString());
        JsonObject resp = post(base + "/authserver/refresh", body);
        String token = resp.get("accessToken").getAsString();
        JsonObject profile = resp.getAsJsonObject("selectedProfile");
        return new Session(profile.get("name").getAsString(),
                profile.get("id").getAsString(), token, base);
    }

    /** 皮肤纹理地址（可能为空：该玩家没上传皮肤） */
    public static String fetchSkinUrl(String server, String uuid) {
        try {
            String base = normalize(server);
            URL url = new URL(base + "/sessionserver/session/minecraft/profile/"
                    + uuid.replace("-", ""));
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
            if (conn.getResponseCode() != 200) {
                return null;
            }
            String json;
            try (InputStream in = conn.getInputStream()) {
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            conn.disconnect();
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("properties")) {
                return null;
            }
            for (var element : root.getAsJsonArray("properties")) {
                JsonObject property = element.getAsJsonObject();
                if (!"textures".equals(property.get("name").getAsString())) {
                    continue;
                }
                String decoded = new String(java.util.Base64.getDecoder()
                        .decode(property.get("value").getAsString()), StandardCharsets.UTF_8);
                JsonObject textures = JsonParser.parseString(decoded).getAsJsonObject()
                        .getAsJsonObject("textures");
                if (textures == null || !textures.has("SKIN")) {
                    return null;
                }
                String skin = textures.getAsJsonObject("SKIN").get("url").getAsString();
                if (skin.startsWith("http")) {
                    return skin.replace("http://", "https://");
                }
                return base + "/" + skin;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static JsonObject post(String url, JsonObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("User-Agent", AppInfo.ID + "/" + AppInfo.VERSION);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
        String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        conn.disconnect();
        if (code != 200) {
            String message = text;
            try {
                JsonObject error = JsonParser.parseString(text).getAsJsonObject();
                if (error.has("errorMessage")) {
                    message = error.get("errorMessage").getAsString();
                }
            } catch (Exception ignored) {
            }
            throw new IllegalStateException(message.isBlank() ? ("HTTP " + code) : message);
        }
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static String normalize(String server) {
        String base = server == null || server.isBlank() ? DEFAULT_SERVER : server.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }
}
