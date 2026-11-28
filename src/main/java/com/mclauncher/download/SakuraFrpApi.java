package com.mclauncher.download;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 樱花内网穿透（SakuraFrp）API v4 客户端。
 *
 * <p>文档：{@code https://api.natfrp.com/docs/}；认证使用访问密钥 Bearer Token。
 * 仅实现启动器需要的接口：隧道列表、隧道配置、客户端版本信息。
 */
public final class SakuraFrpApi {

    private static final String BASE = "https://api.natfrp.com/v4";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private SakuraFrpApi() {
    }

    /** 节点信息（flag & 4 表示当前允许创建隧道） */
    public record Node(int id, String name, int flag) {
        public boolean canCreate() {
            return (flag & (1 << 2)) != 0;
        }
    }

    /** 隧道信息 */
    public record Tunnel(int id, String name, String type, int node,
                         String localIp, int localPort, String remote, String status) {
        public String displayAddress() {
            if (remote == null || remote.isBlank()) {
                return "未分配";
            }
            return remote;
        }
    }

    public static List<Tunnel> listTunnels(String token) throws IOException {
        JsonArray array = JsonParser.parseString(get("/tunnels", token)).getAsJsonArray();
        List<Tunnel> out = new ArrayList<>();
        for (var el : array) {
            JsonObject o = el.getAsJsonObject();
            out.add(new Tunnel(
                    o.has("id") ? o.get("id").getAsInt() : 0,
                    o.has("name") ? o.get("name").getAsString() : "",
                    o.has("type") ? o.get("type").getAsString() : "",
                    o.has("node") ? o.get("node").getAsInt() : 0,
                    o.has("local_ip") ? o.get("local_ip").getAsString() : "",
                    o.has("local_port") ? o.get("local_port").getAsInt() : 0,
                    o.has("remote") ? o.get("remote").getAsString() : "",
                    o.has("status") ? o.get("status").getAsString() : ""));
        }
        return out;
    }

    /** 拉取 frpc 配置文本（ini/toml，由 frpc 版本决定） */
    public static String tunnelConfig(String token, int tunnelId, String frpcVersion) throws IOException {
        String body = "query=" + enc(String.valueOf(tunnelId))
                + "&frpc=" + enc(frpcVersion == null || frpcVersion.isBlank()
                        ? "0.51.0-sakura-15.1" : frpcVersion);
        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + "/tunnel/config"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response = HTTP.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException(describe(response.body(), response.statusCode()));
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }



    public static List<Node> listNodes(String token) throws IOException {
        JsonObject root = JsonParser.parseString(get("/nodes", token)).getAsJsonObject();
        List<Node> out = new ArrayList<>();
        for (var entry : root.entrySet()) {
            try {
                int id = Integer.parseInt(entry.getKey());
                JsonObject value = entry.getValue().getAsJsonObject();
                out.add(new Node(id,
                        value.has("name") ? value.get("name").getAsString() : String.valueOf(id),
                        value.has("flag") ? value.get("flag").getAsInt() : 0));
            } catch (Exception ignored) {
            }
        }
        out.sort((a, b) -> Integer.compare(a.id(), b.id()));
        return out;
    }

    /** 创建隧道 */
    public static void createTunnel(String token, String name, String type, int node,
                                    String localIp, int localPort, String remote) throws IOException {
        StringBuilder body = new StringBuilder();
        body.append("name=").append(enc(name))
                .append("&type=").append(enc(type))
                .append("&node=").append(node)
                .append("&local_ip=").append(enc(localIp))
                .append("&local_port=").append(localPort);
        if (remote != null && !remote.isBlank()) {
            body.append("&remote=").append(enc(remote));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + "/tunnels"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        try {
            HttpResponse<String> response = HTTP.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException(describe(response.body(), response.statusCode()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }

    /** 编辑隧道：本地 IP / 端口 / 备注（其余字段由控制台管理） */
    public static void editTunnel(String token, int tunnelId, String localIp, int localPort,
                                  String note) throws IOException {
        StringBuilder body = new StringBuilder("id=").append(tunnelId);
        if (localIp != null && !localIp.isBlank()) {
            body.append("&local_ip=").append(enc(localIp));
        }
        if (localPort > 0) {
            body.append("&local_port=").append(localPort);
        }
        if (note != null) {
            body.append("&note=").append(enc(note));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE + "/tunnel/edit"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        try {
            HttpResponse<String> response = HTTP.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException(describe(response.body(), response.statusCode()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }

    /** 当前 frpc 版本（用于下载对应二进制与生成配置） */
    public static String frpcVersion() {
        try {
            String json = get("/system/clients", null);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("frpc") && root.getAsJsonObject("frpc").has("ver")) {
                return root.getAsJsonObject("frpc").get("ver").getAsString();
            }
        } catch (Exception ignored) {
        }
        return "0.51.0-sakura-15.1";
    }

    /** 校验 token：能拉到隧道即视为有效 */
    public static void verify(String token) throws IOException {
        listTunnels(token);
    }

    private static String get(String path, String token) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(BASE + path))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "ACL/1.0");
        if (token != null && !token.isBlank()) {
            builder.header("Authorization", "Bearer " + token);
        }
        try {
            HttpResponse<String> response = HTTP.send(builder.GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException(describe(response.body(), response.statusCode()));
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }

    /** 把接口返回的 {"code":401,"msg":"访问密钥无效"} 变成可读错误 */
    private static String describe(String body, int status) {
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            if (o.has("msg")) {
                return o.get("msg").getAsString();
            }
        } catch (Exception ignored) {
        }
        return "HTTP " + status;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
