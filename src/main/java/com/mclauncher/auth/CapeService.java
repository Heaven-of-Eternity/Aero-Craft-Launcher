package com.mclauncher.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 正版披风：读取 profile 里的 capes，并设置 / 取消当前披风。
 *
 * <p>接口与 PCL 一致：
 * GET  /minecraft/profile                    → capes[]（id / state / alias / url）
 * PUT  /minecraft/profile/capes/active       → {"capeId": "..."}
 * DELETE /minecraft/profile/capes/active     → 取消披风</p>
 */
public final class CapeService {

    public record Cape(String id, String alias, boolean active, String url) {
        /** 中文名：优先映射已知 alias，未知时回退官方 alias */
        public String displayName() {
            return switch (alias == null ? "" : alias.toLowerCase(java.util.Locale.ROOT)) {
                case "migrator" -> "迁移者披风";
                case "vanilla" -> "普通披风";
                case "cherry" -> "樱花披风";
                case "15th_anniversary", "15thanniversary" -> "15 周年披风";
                case "common" -> "普通披风";
                case "copper" -> "铜披风";
                case "home" -> "家园披风";
                case "pancake" -> "薄煎饼披风";
                case "builder" -> "建造者披风";
                case "invasion", "menace" -> "入侵披风";
                case "pan" -> "薄煎饼披风";
                case "aurora" -> "Aurora";
                default -> alias == null || alias.isBlank() ? id : alias;
            };
        }
    }

    private static final String PROFILE = "https://api.minecraftservices.com/minecraft/profile";
    private static final String ACTIVE_CAPE = PROFILE + "/capes/active";

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    private CapeService() {
    }

    /** 读取该账号拥有的披风（含 ACTIVE 状态） */
    public static List<Cape> list(String accessToken) throws IOException {
        JsonObject profile = getJson(accessToken, PROFILE, "GET", null);
        List<Cape> result = new ArrayList<>();
        if (profile.has("capes") && profile.get("capes").isJsonArray()) {
            JsonArray capes = profile.getAsJsonArray("capes");
            for (var el : capes) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject o = el.getAsJsonObject();
                String id = str(o, "id");
                String alias = str(o, "alias");
                String url = str(o, "url");
                boolean active = "ACTIVE".equalsIgnoreCase(str(o, "state"));
                if (id != null && !id.isBlank()) {
                    result.add(new Cape(id, alias, active, url));
                }
            }
        }
        return result;
    }

    /** 设置披风；capeId 为空表示取消披风 */
    public static void apply(String accessToken, String capeId) throws IOException {
        if (capeId == null || capeId.isBlank()) {
            getJson(accessToken, ACTIVE_CAPE, "DELETE", null);
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("capeId", capeId);
        getJson(accessToken, ACTIVE_CAPE, "PUT", body.toString());
    }

    private static JsonObject getJson(String token, String url, String method, String body)
            throws IOException {
        if (token == null || token.isBlank()) {
            throw new IOException("缺少正版访问令牌，请重新登录");
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json");
        if (body != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> resp;
        try {
            resp = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
        int code = resp.statusCode();
        if (code == 401) {
            throw new IOException("登录状态已过期（401），请重新登录正版账号");
        }
        if (code < 200 || code >= 300) {
            throw new IOException("接口返回 " + code + "：" + resp.body());
        }
        String text = resp.body();
        if (text == null || text.isBlank()) {
            return new JsonObject();
        }
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }
}
