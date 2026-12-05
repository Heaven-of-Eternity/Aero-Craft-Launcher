package com.mclauncher.auth;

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
import java.util.Map;
import java.util.function.Consumer;

/**
 * 微软登录实现（借鉴 PCL 5.2 Device Code OAuth 全流程）。
 * <p>
 * 流程：login.microsoftonline.com 设备码 → 轮询 token → XBL → XSTS →
 * login_with_xbox → entitlements/mcstore → profile（UUID/玩家名）。
 * refreshToken 持久化到账号模型，支持静默刷新。
 * <p>
 * client_id 来源：优先环境变量 PCL_MS_CLIENT_ID（与 PCL 开源版设计一致），
 * 缺省使用社区公开的正式版 Azure 应用客户端 ID（公开标识符，非用户凭据）。
 * 所有 token 日志输出均脱敏。
 */
public class MicrosoftAuthenticator {

    /** 社区公开的正式版 Minecraft 启动器 Azure 应用客户端 ID（公开标识符） */
    public static final String DEFAULT_CLIENT_ID = "00000000402B5328";

    /** 设备码走 Live 端点：内置 client_id（Live SDK 应用）只在这里被认可 */
    private static final String DEVICE_CODE_URL = "https://login.live.com/oauth20_connect.srf";
    /** token 交换（设备码 / refresh / 授权码）统一走 Live */
    private static final String LIVE_TOKEN_URL = "https://login.live.com/oauth20_token.srf";
    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final String XBL_AUTH = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_AUTH = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_STORE = "https://api.minecraftservices.com/entitlements/mcstore";
    private static final String MC_PROFILE = "https://api.minecraftservices.com/minecraft/profile";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** 设备码信息（用于 UI 展示 user_code 与验证地址） */
    public record DeviceCodeInfo(String userCode, String verificationUri,
                                 String deviceCode, long expiresIn, int interval) {
    }

    /** 设备码流程回调：onDeviceCode 展示验证码；onStatus 输出进度（含脱敏） */
    public interface DeviceCodeCallback {
        void onDeviceCode(DeviceCodeInfo info);

        void onStatus(String message);
    }

    /** 用户在设置里填写的 client_id（空 = 没填） */
    private static volatile String configuredClientId = "";

    public static void setConfiguredClientId(String clientId) {
        configuredClientId = clientId == null ? "" : clientId.trim();
    }

    public String clientId() {
        if (!configuredClientId.isBlank()) {
            return configuredClientId;
        }
        String env = System.getenv("PCL_MS_CLIENT_ID");
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String prop = System.getProperty("acl.microsoft.client_id");
        return prop == null || prop.isBlank() ? DEFAULT_CLIENT_ID : prop.trim();
    }

    /**
     * 是否可以走浏览器登录：内置的 Live SDK client_id 只注册了桌面回调，
     * 不允许 http://127.0.0.1:xxxxx，必须用户自备 Azure 公开客户端。
     */
    public boolean supportsBrowserLogin() {
        String id = clientId();
        return !id.equals(DEFAULT_CLIENT_ID);
    }

    /* ---------------- 系统浏览器 + 桌面回调（内置 client_id 可用） ---------------- */

    /** 内置 client_id 的授权地址：登录后浏览器会跳到 oauth20_desktop.srf?code=… */
    public String desktopAuthorizeUrl() {
        return "https://login.live.com/oauth20_authorize.srf"
                + "?client_id=" + enc(clientId())
                + "&response_type=code"
                + "&redirect_uri=" + enc(DESKTOP_REDIRECT)
                + "&scope=" + enc(SCOPE)
                + "&prompt=select_account";
    }

    private static final String DESKTOP_REDIRECT =
            "https://login.live.com/oauth20_desktop.srf";

    /** 从用户粘贴的整条回调链接里取出 code（也接受直接粘贴 code） */
    public static String extractCode(String pasted) {
        if (pasted == null) {
            return null;
        }
        String text = pasted.trim();
        int idx = text.indexOf("code=");
        if (idx < 0) {
            return text.isEmpty() ? null : text;
        }
        String rest = text.substring(idx + "code=".length());
        int end = rest.indexOf('&');
        if (end >= 0) {
            rest = rest.substring(0, end);
        }
        return java.net.URLDecoder.decode(rest, StandardCharsets.UTF_8);
    }

    /** 用授权码换取令牌并完成 XBL/XSTS/Minecraft 链路 */
    public AuthResult exchangeCode(String code, DeviceCodeCallback callback) throws IOException {
        JsonObject resp = postForm(LIVE_TOKEN_URL, form(Map.of(
                "client_id", clientId(),
                "grant_type", "authorization_code",
                "code", code,
                "redirect_uri", DESKTOP_REDIRECT,
                "scope", SCOPE)));
        requireOk(resp, "授权码换取 token 失败");
        String accessToken = resp.get("access_token").getAsString();
        String refreshToken = resp.has("refresh_token")
                ? resp.get("refresh_token").getAsString() : "";
        callback.onStatus("OAuth token 获取成功");
        return finishLogin(accessToken, refreshToken, callback);
    }

    /** 设备码登录地址带上 otc 参数，浏览器会直接预填代码 */
    public static String withUserCode(String uri, String code) {
        if (uri == null || uri.isBlank() || code == null || code.isBlank()) {
            return uri;
        }
        return uri + (uri.contains("?") ? "&" : "?") + "otc=" + code.trim();
    }

    /** 启动子进程并把 stdio 重定向到 NUL：javaw 没有控制台，继承句柄会让部分程序启动失败 */
    private static Process spawn(String... cmd) throws IOException {
        return new ProcessBuilder(cmd)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
    }

    /** 打开系统默认浏览器；全部方式失败时抛出异常，由调用方提示用户手动访问 */
    public static void openSystemBrowser(String url) throws IOException {
        // 与 HMCL 一致：放到后台线程里打开，避免在 JavaFX 线程上创建子进程
        Thread t = new Thread(() -> {
            try {
                openSystemBrowserBlocking(url);
            } catch (Exception e) {
                com.mclauncher.AuditLog.write("auth", "open browser failed: " + e);
            }
        }, "acl-open-browser");
        t.setDaemon(true);
        t.start();
    }

    private static void openSystemBrowserBlocking(String url) throws IOException {
        String os = System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT);
        Exception last = null;
        // Windows：完全按 HMCL 的顺序：rundll32 优先，失败再 explorer / cmd / Edge
        if (os.contains("win")) {
            // 先让 PowerShell 的 Start-Process 打开（它走 shell COM，兼容性最好）
            try {
                new ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden",
                        "-Command", "Start-Process '" + url.replace("'", "''") + "'")
                        .start();
                com.mclauncher.AuditLog.write("auth", "browser opened via powershell: " + url);
                return;
            } catch (Exception e) {
                last = e;
                com.mclauncher.AuditLog.write("auth", "powershell failed: " + e);
            }
            try {
                new ProcessBuilder("rundll32.exe", "url.dll,FileProtocolHandler", url)
                        .start();
                com.mclauncher.AuditLog.write("auth", "browser opened via rundll32: " + url);
                return;
            } catch (Exception e) {
                last = e;
                com.mclauncher.AuditLog.write("auth", "rundll32 failed: " + e);
            }
            try {
                new ProcessBuilder("explorer.exe", url).start();
                com.mclauncher.AuditLog.write("auth", "browser opened via explorer: " + url);
                return;
            } catch (Exception e) {
                last = e;
                com.mclauncher.AuditLog.write("auth", "explorer failed: " + e);
            }
            try {
                new ProcessBuilder("cmd", "/c", "start", "", url).start();
                com.mclauncher.AuditLog.write("auth", "browser opened via cmd start: " + url);
                return;
            } catch (Exception e) {
                last = e;
                com.mclauncher.AuditLog.write("auth", "cmd start failed: " + e);
            }
            String edge = findEdge();
            if (edge != null) {
                try {
                    new ProcessBuilder(edge, "--new-window", url).start();
                    com.mclauncher.AuditLog.write("auth", "browser opened via Edge: " + url);
                    return;
                } catch (Exception e) {
                    last = e;
                    com.mclauncher.AuditLog.write("auth", "Edge failed: " + e);
                }
            }
        } else {
            String[] cmd = os.contains("mac")
                    ? new String[]{"open", url} : new String[]{"xdg-open", url};
            try {
                new ProcessBuilder(cmd).start();
                com.mclauncher.AuditLog.write("auth", "browser opened via " + cmd[0] + ": " + url);
                return;
            } catch (Exception e) {
                last = e;
                com.mclauncher.AuditLog.write("auth", cmd[0] + " failed: " + e);
            }
        }
        try {
            javafx.application.HostServices hs = com.mclauncher.LauncherApplication.hostServices;
            if (hs != null) {
                if (javafx.application.Platform.isFxApplicationThread()) {
                    hs.showDocument(url);
                } else {
                    javafx.application.Platform.runLater(() -> hs.showDocument(url));
                }
                com.mclauncher.AuditLog.write("auth", "browser opened via HostServices: " + url);
                return;
            }
        } catch (Exception e) {
            last = e;
            com.mclauncher.AuditLog.write("auth", "HostServices failed: " + e);
        }
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(url));
                com.mclauncher.AuditLog.write("auth", "browser opened via Desktop: " + url);
                return;
            }
        } catch (Exception e) {
            last = e;
            com.mclauncher.AuditLog.write("auth", "Desktop browse failed: " + e);
        }
        throw new IOException("无法打开系统浏览器", last);
    }

    private static volatile Boolean elevatedCache;

    /** 当前进程是否以管理员（高完整性）运行；结果缓存 */
    private static boolean isElevated() {
        Boolean cached = elevatedCache;
        if (cached != null) {
            return cached;
        }
        boolean elevated = false;
        try {
            String whoami = System.getenv("SystemRoot");
            whoami = (whoami == null ? "C:\\Windows" : whoami)
                    + "\\System32\\whoami.exe";
            Process p = new ProcessBuilder(whoami, "/groups")
                    .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(),
                    java.nio.charset.Charset.defaultCharset());
            p.waitFor();
            elevated = out.contains("S-1-16-12288") || out.contains("S-1-16-16384");
        } catch (Exception ignored) {
        }
        elevatedCache = elevated;
        return elevated;
    }

    /** 找 Edge 可执行文件；找不到返回 null */
    private static String findEdge() {
        String[] bases = {System.getenv("ProgramFiles(x86)"),
                System.getenv("ProgramFiles"), System.getenv("LOCALAPPDATA")};
        for (String base : bases) {
            if (base == null || base.isBlank()) {
                continue;
            }
            java.nio.file.Path p = java.nio.file.Path.of(base,
                    "Microsoft", "Edge", "Application", "msedge.exe");
            if (java.nio.file.Files.isRegularFile(p)) {
                return p.toString();
            }
        }
        return null;
    }

    /** 尽力把已打开的浏览器窗口还原并带到前台（Windows） */
    public static void bringBrowserToFront() {
        String os = System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT);
        if (!os.contains("win")) {
            return;
        }
        String script = """
                Start-Sleep -Milliseconds 1200
                Add-Type @"
                using System;
                using System.Runtime.InteropServices;
                public class WinApi {
                  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
                  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
                }
                "@
                $procs = Get-Process msedge,chrome,firefox -ErrorAction SilentlyContinue |
                    Where-Object { $_.MainWindowHandle -ne 0 }
                foreach ($p in $procs) {
                    [WinApi]::ShowWindow($p.MainWindowHandle, 9) | Out-Null
                    [WinApi]::SetForegroundWindow($p.MainWindowHandle) | Out-Null
                    break
                }
                """;
        try {
            new ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden",
                    "-Command", script).start();
        } catch (Exception ignored) {
        }
    }

    /* ---------------- 浏览器登录（Authorization Code + PKCE） ---------------- */

    private static final String AUTHORIZE_URL = "https://login.live.com/oauth20_authorize.srf";
    private static final String TOKEN_URL = "https://login.live.com/oauth20_token.srf";
    private static final int[] REDIRECT_PORTS = {29111, 29112, 29113, 29114, 29115};

    /**
     * 浏览器登录：本地起 HTTP 回调服务器，打开系统浏览器完成登录。
     * 与 HMCL 的 Authorization Code + PKCE 流程一致。
     */
    public AuthResult loginWithBrowser(DeviceCodeCallback callback) throws IOException {
        if (!supportsBrowserLogin()) {
            throw new IOException("内置 client_id 未注册 localhost 回调，无法使用浏览器登录。"
                    + "请在「设置 → 账号」填写自己的 Azure client_id，或改用设备码登录。");
        }
        com.sun.net.httpserver.HttpServer server = null;
        int port = 0;
        for (int candidate : REDIRECT_PORTS) {
            try {
                server = com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", candidate), 0);
                server.start();
                port = candidate;
                break;
            } catch (IOException e) {
                server = null;
            }
        }
        if (server == null) {
            throw new IOException("无法启动本地回调端口（29111-29115 全被占用）");
        }

        String redirectUri = "http://127.0.0.1:" + port + "/auth-response";
        String state = randomToken(32);
        String verifier = randomToken(64);
        String challenge = base64Url(sha256(verifier));
        var future = new java.util.concurrent.CompletableFuture<String>();
        final com.sun.net.httpserver.HttpServer srv = server;

        srv.createContext("/auth-response", exchange -> {
            try {
                var params = parseQuery(exchange.getRequestURI().getRawQuery());
                String code = params.get("code");
                String returnedState = params.get("state");
                String error = params.get("error");
                String body;
                if (error != null) {
                    future.completeExceptionally(new IOException("授权被拒绝：" + error));
                    body = "<h3>授权被取消</h3><p>可以关闭此页面。</p>";
                } else if (code == null) {
                    future.completeExceptionally(new IOException("回调缺少 code"));
                    body = "<h3>登录失败</h3><p>缺少授权码。</p>";
                } else if (!state.equals(returnedState)) {
                    future.completeExceptionally(new IOException("state 校验失败"));
                    body = "<h3>登录失败</h3><p>state 不匹配。</p>";
                } else {
                    future.complete(code);
                    body = "<h3>登录成功</h3><p>可以关闭此页面，返回启动器。</p>";
                }
                byte[] bytes = ("<html><meta charset='utf-8'><body style='font-family:sans-serif;"
                        + "padding:40px'>" + body + "</body></html>").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } catch (Exception ex) {
                exchange.sendResponseHeaders(500, -1);
            } finally {
                srv.stop(0);
            }
        });

        String url = AUTHORIZE_URL + "?"
                + "client_id=" + enc(clientId())
                + "&response_type=code"
                + "&redirect_uri=" + enc(redirectUri)
                + "&scope=" + enc(SCOPE)
                + "&prompt=select_account"
                + "&code_challenge=" + enc(challenge)
                + "&code_challenge_method=S256"
                + "&state=" + enc(state);
        callback.onStatus("已打开浏览器，请在网页中完成微软账号登录…");
        openBrowser(url);

        String code;
        try {
            code = future.get(300, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            srv.stop(0);
            throw new IOException("登录超时（5 分钟）");
        } catch (Exception e) {
            srv.stop(0);
            throw new IOException("登录失败：" + e.getMessage(), e);
        }

        JsonObject resp = postForm(TOKEN_URL, form(Map.of(
                "client_id", clientId(),
                "grant_type", "authorization_code",
                "code", code,
                "redirect_uri", redirectUri,
                "code_verifier", verifier,
                "scope", SCOPE)));
        requireOk(resp, "授权码换取 token 失败");
        String accessToken = resp.get("access_token").getAsString();
        String refreshToken = resp.has("refresh_token")
                ? resp.get("refresh_token").getAsString() : "";
        callback.onStatus("OAuth token 获取成功");
        return finishLogin(accessToken, refreshToken, callback);
    }

    private static void openBrowser(String url) throws IOException {
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception ignored) {
        }
        // 退化：调用系统命令打开
        try {
            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) {
                spawn("rundll32", "url.dll,FileProtocolHandler", url);
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (IOException e) {
            throw new IOException("无法打开浏览器，请手动访问：" + url, e);
        }
    }

    private static String randomToken(int bytes) {
        byte[] buf = new byte[bytes];
        new java.security.SecureRandom().nextBytes(buf);
        return base64Url(buf);
    }

    private static byte[] sha256(String text) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String base64Url(byte[] bytes) {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new java.util.HashMap<>();
        if (raw == null || raw.isBlank()) {
            return map;
        }
        for (String pair : raw.split("&")) {
            int i = pair.indexOf('=');
            if (i > 0) {
                map.put(java.net.URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                        java.net.URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
            }
        }
        return map;
    }

    /* ---------------- 完整设备码登录 ---------------- */

    /** 设备码登录全流程（阻塞直到完成/失败；回调负责 UI 线程切换） */
    public AuthResult loginWithDeviceCode(DeviceCodeCallback callback) throws IOException {
        DeviceCodeInfo info = startDeviceCode();
        callback.onDeviceCode(info);
        JsonObject token = pollForToken(info, callback::onStatus);
        String accessToken = token.get("access_token").getAsString();
        String refreshToken = token.has("refresh_token")
                ? token.get("refresh_token").getAsString() : "";
        callback.onStatus("OAuth token 获取成功");
        return finishLogin(accessToken, refreshToken, callback);
    }

    /** 静默刷新：refreshToken → 新 accessToken（可能滚动刷新 token） */
    public AuthResult refresh(String refreshToken, DeviceCodeCallback callback) throws IOException {
        String body = form(Map.of(
                "client_id", clientId(),
                "grant_type", "refresh_token",
                "refresh_token", refreshToken,
                "scope", SCOPE));
        JsonObject resp = postForm(LIVE_TOKEN_URL, body);
        requireOk(resp, "refresh_token 无效或已过期");
        String accessToken = resp.get("access_token").getAsString();
        String newRefresh = resp.has("refresh_token")
                ? resp.get("refresh_token").getAsString() : refreshToken;
        return finishLogin(accessToken, newRefresh, callback);
    }

    /** 已有账号的登录：优先 refreshToken 静默刷新，否则直接用 accessToken */
    public AuthResult loginAccount(com.mclauncher.config.Account account,
                                   DeviceCodeCallback callback) throws IOException {
        String rt = account.getRefreshToken();
        if (rt != null && !rt.isBlank()) {
            callback.onStatus("尝试 refreshToken 静默刷新...");
            try {
                return refresh(rt, callback);
            } catch (IOException e) {
                callback.onStatus("静默刷新失败：" + e.getMessage() + "，回退已存 accessToken");
            }
        }
        return new AuthResult(account.getName(), account.getUuid(),
                account.getAccessToken(), "msa");
    }

    /* ---------------- 流程步骤 ---------------- */

    /** 步骤1：请求设备码 */
    public DeviceCodeInfo startDeviceCode() throws IOException {
        JsonObject resp = postForm(DEVICE_CODE_URL, form(Map.of(
                "client_id", clientId(),
                "scope", SCOPE,
                // Live 端点要求显式声明设备码流程
                "response_type", "device_code")));
        requireOk(resp, "设备码请求失败");
        return new DeviceCodeInfo(
                resp.get("user_code").getAsString(),
                resp.get("verification_uri").getAsString(),
                resp.get("device_code").getAsString(),
                resp.has("expires_in") ? resp.get("expires_in").getAsLong() : 0,
                resp.has("interval") ? resp.get("interval").getAsInt() : 5);
    }

    /** 步骤2：轮询 token（处理 authorization_pending / slow_down / expired_token） */
    public JsonObject pollForToken(DeviceCodeInfo info, Consumer<String> status) throws IOException {
        int interval = Math.max(2, info.interval());
        long deadline = System.currentTimeMillis() + info.expiresIn() * 1000L;
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(interval * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("设备码轮询被中断", e);
            }
            JsonObject resp = postForm(LIVE_TOKEN_URL, form(Map.of(
                    "grant_type", "urn:ietf:params:oauth:grant-type:device_code",
                    "client_id", clientId(),
                    "device_code", info.deviceCode())));
            if (resp.has("access_token")) {
                return resp;
            }
            String err = resp.has("error") ? resp.get("error").getAsString() : "";
            switch (err) {
                case "authorization_pending" -> status.accept("等待用户在浏览器完成授权...");
                case "slow_down" -> interval += 5;
                case "expired_token" -> throw new IOException("设备码已过期，请重试");
                case "authorization_declined" -> throw new IOException("用户拒绝了授权");
                default -> throw new IOException("token 轮询错误: " + err);
            }
        }
        throw new IOException("设备码轮询超时");
    }

    /** 步骤3-6：XBL → XSTS → login_with_xbox → 商店/档案 → AuthResult */
    private AuthResult finishLogin(String accessToken, String refreshToken,
                                   DeviceCodeCallback callback) throws IOException {
        String xbl = xblAuthenticate(accessToken);
        callback.onStatus("XBL 认证成功");
        String[] xsts = xstsAuthorize(xbl);
        callback.onStatus("XSTS 认证成功（xuid " + mask(xsts[1]) + "）");
        String mcToken = loginWithXbox(xsts[0], xsts[1]);
        callback.onStatus("Minecraft services 登录成功");

        // entitlements / mcstore：验证游戏所有权（失败仅告警不阻断）
        try {
            String store = getBearer(MC_STORE, mcToken);
            JsonObject storeObj = JsonParser.parseString(store).getAsJsonObject();
            boolean hasGame = storeObj.has("items") && storeObj.getAsJsonArray("items").size() > 0;
            callback.onStatus("游戏所有权检查：" + (hasGame ? "已拥有" : "未检出游戏条目"));
        } catch (IOException e) {
            callback.onStatus("mcstore 检查失败（不影响登录）：" + e.getMessage());
        }

        JsonObject profile = JsonParser.parseString(
                getBearer(MC_PROFILE, mcToken)).getAsJsonObject();
        if (!profile.has("id") || !profile.has("name")) {
            throw new IOException("未获取到 Minecraft 档案（请确认账号已购买 Minecraft）");
        }
        String uuid = profile.get("id").getAsString();
        String name = profile.get("name").getAsString();
        // 持久化 refreshToken：通过返回字段携带，由调用方写入账号模型
        AuthResult result = new AuthResult(name, uuid, mcToken, "msa");
        this.lastRefreshToken = refreshToken;
        return result;
    }

    private volatile String lastRefreshToken = "";

    /** 最近一次登录/刷新取得的 refreshToken（供 UI 持久化到账号） */
    public String lastRefreshToken() {
        return lastRefreshToken;
    }

    /* ---------------- 底层 API ---------------- */

    private String xblAuthenticate(String accessToken) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("RelyingParty", "http://auth.xboxlive.com");
        body.addProperty("TokenType", "JWT");
        JsonObject props = new JsonObject();
        props.addProperty("AuthMethod", "RPS");
        props.addProperty("SiteName", "user.auth.xboxlive.com");
        props.addProperty("RpsTicket", "d=" + accessToken);
        body.add("Properties", props);
        JsonObject resp = postJson(XBL_AUTH, body);
        requireOk(resp, "XBL 认证失败");
        return resp.get("Token").getAsString();
    }

    /** 返回 [XSTS token, uhs] */
    private String[] xstsAuthorize(String xblToken) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        body.addProperty("TokenType", "JWT");
        JsonObject props = new JsonObject();
        props.addProperty("SandboxId", "RETAIL");
        var tokens = new com.google.gson.JsonArray();
        tokens.add(xblToken);
        props.add("UserTokens", tokens);
        body.add("Properties", props);
        JsonObject resp = postJson(XSTS_AUTH, body);
        if (resp.has("XErr")) {
            long xerr = resp.get("XErr").getAsLong();
            String hint;
            if (xerr == 2148916233L) {
                hint = "该微软账号还没有 Xbox 档案，请先登录 xbox.com 创建";
            } else if (xerr == 2148916235L) {
                hint = "该地区不支持 Xbox Live";
            } else if (xerr == 2148916236L || xerr == 2148916237L) {
                hint = "需要完成成人验证（账号地区限制）";
            } else if (xerr == 2148916238L) {
                hint = "未成年账号需要家长加入家庭组";
            } else {
                hint = "XSTS 拒绝（XErr=" + xerr + "）";
            }
            throw new IOException(hint);
        }
        requireOk(resp, "XSTS 认证失败（可能未购买游戏或账号受限）");
        String token = resp.get("Token").getAsString();
        String uhs = resp.getAsJsonObject("DisplayClaims")
                .getAsJsonArray("xui").get(0).getAsJsonObject()
                .get("uhs").getAsString();
        return new String[]{token, uhs};
    }

    private String loginWithXbox(String xstsToken, String uhs) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("identityToken", "XBL3.0 x=" + uhs + ";" + xstsToken);
        JsonObject resp = postJson(MC_LOGIN, body);
        requireOk(resp, "login_with_xbox 失败");
        return resp.get("access_token").getAsString();
    }

    private String getBearer(String url, String token) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + token)
                .GET().build();
        HttpResponse<String> resp = send(req);
        if (resp.statusCode() / 100 != 2) {
            throw new IOException("HTTP " + resp.statusCode() + " (" + url + ")");
        }
        return resp.body();
    }

    private JsonObject postJson(String url, JsonObject json) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = send(req);
        String body = resp.body();
        JsonObject parsed = body.isBlank() ? new JsonObject()
                : JsonParser.parseString(body).getAsJsonObject();
        if (resp.statusCode() / 100 != 2 && !parsed.has("error")) {
            throw new IOException("HTTP " + resp.statusCode() + " (" + url + ")");
        }
        return parsed;
    }

    private JsonObject postForm(String url, String form) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = send(req);
        String body = resp.body();
        JsonObject parsed = body.isBlank() ? new JsonObject()
                : JsonParser.parseString(body).getAsJsonObject();
        if (resp.statusCode() / 100 != 2 && !parsed.has("error")) {
            throw new IOException("HTTP " + resp.statusCode() + " (" + url + ")");
        }
        return parsed;
    }

    private HttpResponse<String> send(HttpRequest req) throws IOException {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断", e);
        }
    }

    private static String form(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        params.forEach((k, v) -> {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(k, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(v, StandardCharsets.UTF_8));
        });
        return sb.toString();
    }

    private static void requireOk(JsonObject resp, String message) throws IOException {
        if (resp.has("error")) {
            String desc = resp.has("error_description")
                    ? resp.get("error_description").getAsString() : "";
            throw new IOException(message + "：" + resp.get("error").getAsString() + " " + desc);
        }
        if (resp.size() == 0) {
            throw new IOException(message);
        }
    }

    /** token 脱敏：仅显示首尾各 4 位 */
    static String mask(String token) {
        if (token == null || token.length() <= 8) {
            return "****";
        }
        return token.substring(0, 4) + "****" + token.substring(token.length() - 4);
    }
}
