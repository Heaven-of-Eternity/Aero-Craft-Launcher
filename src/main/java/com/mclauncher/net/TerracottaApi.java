package com.mclauncher.net;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** 与本机 Terracotta 服务通信（原生界面用，不依赖网页）。 */
public final class TerracottaApi {

    private TerracottaApi() {
    }

    private static String base() {
        String url = TerracottaManager.panelUrl();
        if (url == null) {
            throw new IllegalStateException("联机服务尚未就绪");
        }
        return url;
    }

    private static String get(String path) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(base() + path).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(6000);
        conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
        int code = conn.getResponseCode();
        InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String body = stream == null ? "" : new String(stream.readAllBytes(),
                StandardCharsets.UTF_8);
        conn.disconnect();
        if (code >= 400) {
            throw new IllegalStateException("邀请码无效或被拒绝（HTTP " + code + "）"
                    + (body.isBlank() ? "" : "：" + body.strip()));
        }
        return body;
    }

    /** 版本与平台信息 */
    public static String meta() throws Exception {
        return get("/meta");
    }

    /** 当前状态：{"index":n,"state":"..."} */
    public static String state() throws Exception {
        return get("/state");
    }

    /** 回到主界面 */
    public static void reset() throws Exception {
        get("/state/ide");
    }

    private static String enc(String v) {
        return java.net.URLEncoder.encode(v == null ? "" : v,
                java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * 当房主：开始扫描本机局域网房间。
     *
     * @param player 房主显示名（会出现在成员列表里）
     * @param nodes  追加的公共节点（会与内置节点合并）
     */
    public static void startHostScanning(String player, java.util.List<String> nodes)
            throws Exception {
        get("/state/scanning?" + buildParams(player, nodes));
    }

    private static String buildParams(String player, java.util.List<String> nodes) {
        StringBuilder sb = new StringBuilder("player=").append(enc(player));
        if (nodes != null) {
            for (String node : nodes) {
                sb.append("&public_nodes=").append(enc(node));
            }
        }
        return sb.toString();
    }

    /** 从陶瓦官方节点列表服务拉取可用公共节点（失败返回空表，使用内置节点） */
    public static java.util.List<String> fetchPublicNodes() {
        java.util.List<String> nodes = new java.util.ArrayList<>();
        // 内置兜底节点：即使节点列表服务不可用也能连
        nodes.add("tcp://183.66.27.22:39409");              // etnode1（雨云重庆）
        nodes.add("wss://easytier-web-example.zkf.workers.dev"); // etnode2（Cloudflare 中继）
        long stamp = System.currentTimeMillis();
        for (String url : new String[]{
                "https://etnode.zkitefly.eu.org/node1?t=" + stamp,
                "https://etnode.zkitefly.eu.org/node2?t=" + stamp}) {
            try {
                HttpURLConnection conn = (HttpURLConnection)
                        new java.net.URL(url).openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
                int code = conn.getResponseCode();
                if (code == 200) {
                    try (InputStream in = conn.getInputStream()) {
                        String text = new String(in.readAllBytes(),
                                StandardCharsets.UTF_8).trim();
                        if (text.startsWith("tcp://") || text.startsWith("udp://")
                                || text.startsWith("ws://") || text.startsWith("wss://")
                                || text.startsWith("https://")) {
                            if (!nodes.contains(text)) {
                                nodes.add(text);
                            }
                        }
                    }
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
        return nodes;
    }

    /**
     * 当房客：用邀请码加入。
     * 注意不要 URL 编码：Terracotta 的网页端也是直接拼接原始邀请码，
     * 编码后的 "/" 会被它判为非法房间号（HTTP 400）。
     */
    public static void joinRoom(String code, String player, java.util.List<String> nodes)
            throws Exception {
        String room = code == null ? "" : code.trim().replace(" ", "");
        // 必须先回到主界面，否则服务仍处于房主模式，会以 400 拒绝加入
        reset();
        get("/state/guesting?room=" + room + "&" + buildParams(player, nodes));
    }

    /** 解析 /state 里的成员列表：[名称, 角色] */
    public static java.util.List<String[]> profiles(String json) {
        java.util.List<String[]> list = new java.util.ArrayList<>();
        int arr = json.indexOf("\"profiles\"");
        if (arr < 0) {
            return list;
        }
        int end = json.indexOf(']', arr);
        if (end < 0) {
            return list;
        }
        String body = json.substring(arr, end);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"name\"\s*:\s*\"([^\"]*)\"[^}]*?\"kind\"\s*:\s*\"([^\"]*)\"")
                .matcher(body);
        while (m.find()) {
            list.add(new String[]{m.group(1), m.group(2)});
        }
        return list;
    }

    /** 停止联机 */
    public static void panic() throws Exception {
        get("/panic");
    }

    /** 从 /state 的 JSON 里取状态名 */
    public static String stateName(String json) {
        int i = json.indexOf("\"state\"");
        if (i < 0) {
            return "";
        }
        int start = json.indexOf('"', json.indexOf(':', i) + 1);
        int end = json.indexOf('"', start + 1);
        return start > 0 && end > start ? json.substring(start + 1, end) : "";
    }
}
