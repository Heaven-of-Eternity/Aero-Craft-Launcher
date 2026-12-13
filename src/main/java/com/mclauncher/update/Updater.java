package com.mclauncher.update;

import com.mclauncher.AppInfo;
import com.mclauncher.AuditLog;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 更新检查与应用（GitHub Pages + Releases 方案）。
 *
 * <p>update.json 格式（放在 GitHub Pages 或任意静态托管）：
 * <pre>
 * {
 *   "version": "1.0.1",
 *   "jar": "https://github.com/you/ACL/releases/download/v1.0.1/ACL-1.0.1.jar",
 *   "jarsha1": "……",
 *   "jarsha256": "……（优先使用）",
 *   "force": false,
 *   "notes": "修复若干问题"
 * }
 * </pre>
 */
public final class Updater {

    /** 更新清单签名公钥（Ed25519 / X.509 Base64）；私钥不在仓库内 */
    private static final String UPDATE_PUBLIC_KEY =
            "MCowBQYDK2VwAyEA1gZcf+lKgcrmDEvxzRjtiKEZZwWSEhUf1VXWsQQB8Yg=";

    /** 更新镜像前缀（设置里可配），下载失败时追加为回退地址 */
    private static volatile String mirrorBase = "";

    public static void setMirrorBase(String base) {
        mirrorBase = base == null ? "" : base.trim();
    }

    /** 最近一次 applyPending 写入的 jar（供重启时显式指定） */
    private static volatile Path lastApplied;

    public static Path getLastApplied() {
        return lastApplied;
    }

    /** 远端版本信息 */
    public record UpdateInfo(String version, String jarUrl, String sha1, String sha256,
                             boolean force, String notes,
                             java.util.List<String> mirrors) {
    }

    private Updater() {
    }

    /** 拉取并解析 update.json；没有更新返回 null */
    public static UpdateInfo check(String updateUrl) throws Exception {
        return check(updateUrl, "stable");
    }

    public static UpdateInfo check(String updateUrl, String channel) throws Exception {
        if (updateUrl == null || updateUrl.isBlank()) {
            return null;
        }
        if ("preview".equalsIgnoreCase(channel)) {
            updateUrl = updateUrl.replace("update.json", "update-beta.json");
        }
        String url = updateUrl + (updateUrl.contains("?") ? "&" : "?")
                + "version=" + URLEncoder.encode(AppInfo.VERSION, StandardCharsets.UTF_8);
        // raw.githubusercontent.com 在部分网络下连不上：配置镜像 → 直连 → ghproxy 代理
        java.util.List<String> candidates = candidates(url,
                mirrorBase == null ? "" : mirrorBase.trim());
        Exception last = null;
        for (String candidate : candidates) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(candidate).openConnection();
                conn.setConnectTimeout(8_000);
                conn.setReadTimeout(15_000);
                conn.setRequestProperty("User-Agent", AppInfo.SHORT + "/" + AppInfo.VERSION);
                if (conn.getResponseCode() != 200) {
                    throw new IllegalStateException("HTTP " + conn.getResponseCode());
                }
                try (InputStream in = conn.getInputStream()) {
                    JsonObject json = JsonParser.parseString(
                            new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                    return parse(json);
                }
            } catch (Exception e) {
                // 签名错误是终态：换镜像重试没有意义，必须立即失败
                if (e instanceof IllegalStateException && e.getMessage() != null
                        && e.getMessage().contains("签名")) {
                    throw e;
                }
                last = e;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        throw last != null ? last : new IllegalStateException("更新检查失败");
    }

    private static UpdateInfo parse(JsonObject json) {
        String version = json.has("version") ? json.get("version").getAsString() : null;
        String jar = json.has("jar") ? json.get("jar").getAsString() : null;
        String sha1 = json.has("jarsha1") ? json.get("jarsha1").getAsString() : "";
        String sha256 = json.has("jarsha256") ? json.get("jarsha256").getAsString() : "";
        boolean force = json.has("force") && json.get("force").getAsBoolean();
        String notes = json.has("notes") ? json.get("notes").getAsString() : "";
        if (version == null || jar == null) {
            return null;
        }
        String sig = json.has("sig") ? json.get("sig").getAsString() : "";
        String digest = !sha256.isBlank() ? sha256 : sha1;
        String canonical = canonicalPayload(version, jar, digest, force, notes, mirrorsFor(json));
        if (sig.isBlank()) {
            // 逃生阀：旧清单（低于首个强制签名版本）允许无签名，避免漏签时全员断更
            if (compare(version, MIN_SIGNED_VERSION) >= 0) {
                throw new IllegalStateException("更新清单缺少签名，已拒绝更新");
            }
        } else if (!verifyManifest(canonical, sig, publicKey())) {
            throw new IllegalStateException("更新清单签名无效，已拒绝更新");
        }
        com.mclauncher.AuditLog.write("update", "manifest verified version=" + version
                + " digest=" + digest.substring(0, Math.min(12, digest.length())));
        if (!isNewer(version)) {
            return null;
        }
        java.util.List<String> mirrors = new java.util.ArrayList<>();
        if (json.has("mirrors") && json.get("mirrors").isJsonArray()) {
            for (var el : json.getAsJsonArray("mirrors")) {
                if (el.isJsonPrimitive() && !el.getAsString().isBlank()) {
                    mirrors.add(el.getAsString());
                }
            }
        }
        return new UpdateInfo(version, jar, sha1, sha256, force, notes, mirrors);
    }

    /** 清单地址候选：配置镜像优先，其次直连，最后 ghproxy（签名校验不变） */
    static java.util.List<String> candidates(String url, String mirror) {
        java.util.List<String> list = new java.util.ArrayList<>();
        if (mirror != null && !mirror.isBlank()) {
            list.add(mirror.contains("{url}") ? mirror.replace("{url}", url) : mirror + url);
        }
        list.add(url);
        if (url.startsWith("http") && !url.contains("ghproxy.net")) {
            list.add("https://ghproxy.net/" + url);
        }
        return list;
    }

    private static java.util.List<String> mirrorsFor(JsonObject json) {
        java.util.List<String> mirrors = new java.util.ArrayList<>();
        if (json.has("mirrors") && json.get("mirrors").isJsonArray()) {
            for (var el : json.getAsJsonArray("mirrors")) {
                if (el.isJsonPrimitive() && !el.getAsString().isBlank()) {
                    mirrors.add(el.getAsString());
                }
            }
        }
        return mirrors;
    }

    /** 从这个版本起，清单必须带有效签名 */
    static final String MIN_SIGNED_VERSION = "1.04.6";

    /** 生产内置公钥（测试用于校验仓库里的 update.json 签名） */
    static String pinnedPublicKey() {
        return UPDATE_PUBLIC_KEY;
    }

    /** 测试可覆盖公钥；生产使用内置常量 */
    private static String publicKey() {
        String override = System.getProperty("acl.update.pubkey");
        // 覆盖只允许在自检模式使用，防止改快捷方式就能替换信任根
        if (!Boolean.getBoolean("acl.selftest")) {
            return UPDATE_PUBLIC_KEY;
        }
        return override == null || override.isBlank() ? UPDATE_PUBLIC_KEY : override.trim();
    }

    /** 签名载荷：清单里所有影响更新行为的字段，按固定顺序拼成文本 */
    static String canonicalPayload(String version, String jar, String digest,
                                   boolean force, String notes,
                                   java.util.List<String> mirrors) {
        return ManifestPayload.canonical(version, jar, digest, force, notes, mirrors);
    }

    /** 供测试注入公钥；signature 为 Base64 */
    static boolean verifyManifest(String canonical, String sigBase64, String publicKeyBase64) {
        if (sigBase64 == null || sigBase64.isBlank() || publicKeyBase64 == null) {
            return false;
        }
        try {
            byte[] keyBytes = java.util.Base64.getDecoder().decode(publicKeyBase64);
            java.security.PublicKey key = java.security.KeyFactory.getInstance("Ed25519")
                    .generatePublic(new java.security.spec.X509EncodedKeySpec(keyBytes));
            java.security.Signature verifier = java.security.Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return verifier.verify(java.util.Base64.getDecoder().decode(sigBase64));
        } catch (Exception e) {
            return false;
        }
    }

    /** 语义化比较：远端 > 本地 才算有更新 */
    static boolean isNewer(String remote) {
        return compare(remote, AppInfo.VERSION) > 0;
    }

    static int compare(String a, String b) {
        String[] pa = a.split("[.\\-+]");
        String[] pb = b.split("[.\\-+]");
        int n = Math.max(pa.length, pb.length);
        // 先比较数字主体（1.03 / 1.02）
        int ai = 0;
        int bi = 0;
            while (ai < pa.length && pa[ai].matches("\\d+")) {
            ai++;
        }
            while (bi < pb.length && pb[bi].matches("\\d+")) {
            bi++;
        }
        int numeric = Math.max(ai, bi);
        for (int i = 0; i < numeric; i++) {
            int x = i < ai ? parseInt(pa[i]) : 0;
            int y = i < bi ? parseInt(pb[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        String sa = String.join(".", java.util.Arrays.copyOfRange(pa, ai, pa.length));
        String sb = String.join(".", java.util.Arrays.copyOfRange(pb, bi, pb.length));
        if (sa.isEmpty() && sb.isEmpty()) {
            return 0;
        }
        if (sa.isEmpty()) {
            return 1;   // 稳定版 > 同号预览版
        }
        if (sb.isEmpty()) {
            return -1;
        }
        int x = suffixNumber(sa);
        int y = suffixNumber(sb);
        if (x != y) {
            return Integer.compare(x, y);
        }
        return sa.compareTo(sb);
    }

    private static int suffixNumber(String s) {
        var m = java.util.regex.Pattern.compile("(\\d+)").matcher(s);
        int last = 0;
        while (m.find()) {
            try {
                last = Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return last;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 下载新 jar 到 %APPDATA%/ACL/update，校验 SHA-1；失败自动换镜像重试 */
    public static Path download(UpdateInfo info, java.util.function.Consumer<Double> progress)
            throws Exception {
        java.util.List<String> urls = new java.util.ArrayList<>();
        urls.add(info.jarUrl());
        if (info.mirrors() != null) {
            urls.addAll(info.mirrors());
        }
        if (mirrorBase != null && !mirrorBase.isBlank()) {
            String m = mirrorBase.trim();
            String full;
            if (m.contains("{url}")) {
                full = m.replace("{url}", info.jarUrl());
            } else if (m.endsWith("/")) {
                full = m + info.jarUrl().substring(info.jarUrl().lastIndexOf('/') + 1);
            } else {
                full = m + info.jarUrl();
            }
            urls.add(full);
        }
        Path dir = com.mclauncher.AppHome.home().resolve("update");
        Files.createDirectories(dir);
        Path target = dir.resolve("ACL-" + info.version() + ".jar");
        Exception last = null;
        for (String url : urls) {
            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    downloadOnce(url, target, progress);
                    if (info.sha256() != null && !info.sha256().isBlank()) {
                        String actual = sha256(target);
                        if (!actual.equalsIgnoreCase(info.sha256())) {
                            Files.deleteIfExists(target);
                            throw new IllegalStateException("SHA-256 校验失败："
                                    + url + "（可能被截断）");
                        }
                    } else if (!info.sha1().isBlank()) {
                        String actual = sha1(target);
                        if (!actual.equalsIgnoreCase(info.sha1())) {
                            Files.deleteIfExists(target);
                            throw new IllegalStateException("SHA-1 校验失败："
                                    + url + "（清单未提供 SHA-256，建议补充）");
                        }
                    }
                    return target;
                } catch (Exception ex) {
                    last = ex;
                    AuditLog.write("update", "download failed (" + attempt + "/2) "
                            + url + ": " + ex.getMessage());
                    Files.deleteIfExists(target);
                    try {
                        Thread.sleep(800L * attempt);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }
        throw new IllegalStateException("下载失败（已重试主地址与镜像）："
                + (last == null ? "未知错误" : last.getMessage()), last);
    }

    private static void downloadOnce(String url, Path target,
                                     java.util.function.Consumer<Double> progress)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(30_000);
        conn.setRequestProperty("User-Agent", AppInfo.SHORT + "/" + AppInfo.VERSION);
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        if (code / 100 != 2) {
            throw new IllegalStateException("HTTP " + code);
        }
        long total = conn.getContentLengthLong();
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        try (InputStream in = conn.getInputStream();
             var out = Files.newOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            long read = 0;
            long lastReport = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                read += n;
                long now = System.currentTimeMillis();
                if (progress != null && total > 0 && now - lastReport > 80) {
                    lastReport = now;
                    progress.accept(Math.min(1.0, read / (double) total));
                }
            }
        } finally {
            conn.disconnect();
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        if (progress != null) {
            progress.accept(1.0);
        }
    }

    /** 标记待应用更新（下次启动时替换 jar） */
    public static void markPending(Path downloaded, UpdateInfo info) throws Exception {
        Path dir = com.mclauncher.AppHome.home().resolve("update");
        Files.createDirectories(dir);
        String json = "{\"version\":\"" + info.version() + "\",\"file\":\""
                + downloaded.getFileName() + "\"}";
        Files.writeString(dir.resolve("pending.json"), json);
    }

    /**
     * 启动时应用待更新：把下载好的 jar 覆盖到当前运行目录的 lib 下。
     * 只在 JVM 启动早期调用（此时旧 jar 尚未被锁定）。
     *
     * @return 是否发生了替换
     */
    public static boolean applyPending() {
        try {
            Path dir = com.mclauncher.AppHome.home().resolve("update");
            Path pending = dir.resolve("pending.json");
            if (Files.isRegularFile(pending)) {
                var json = JsonParser.parseString(Files.readString(pending)).getAsJsonObject();
                Path jar = dir.resolve(json.get("file").getAsString());
                if (!Files.isRegularFile(jar)) {
                    Files.deleteIfExists(pending);
                } else {
                    Path libDir = currentLibDir();
                    if (libDir != null) {
                        Path target = libDir.resolve(jar.getFileName());
                        Path running = runningJar();
                        if (running != null && running.getFileName().equals(target.getFileName())) {
                            // 已经在运行这个版本：只需清掉待更新标记
                            Files.deleteIfExists(pending);
                            Files.deleteIfExists(jar);
                            return true;
                        }
                        Files.copy(jar, target, StandardCopyOption.REPLACE_EXISTING);
                        // 运行中的旧 jar 在 Windows 上删不掉：交给退出后的后台命令清理
                        scheduleDeleteStaleJars(libDir, target);
                        Files.deleteIfExists(pending);
                        lastApplied = target;
                        Files.writeString(dir.resolve("next.txt"),
                                target.getFileName().toString());
                        AuditLog.write("update", "pending applied -> " + target.getFileName());
                        return true;
                    }
                }
            }
            // 每次启动顺手清理残留的旧版本 jar（更新后第一次启动时旧 jar 仍被占用，
            // 等后台命令退出后再删，这里只兜底）
            Path libDir = currentLibDir();
            if (libDir != null) {
                Path current = runningJar();
                try (var stream = Files.list(libDir)) {
                    for (Path p : stream.toList()) {
                        String n = p.getFileName().toString();
                        if (n.startsWith("ACL-") && n.endsWith(".jar")
                                && (current == null || !n.equals(current.getFileName().toString()))) {
                            try {
                                Files.deleteIfExists(p);
                            } catch (Exception locked) {
                                scheduleDeleteStaleJars(libDir, current);
                                break;
                            }
                        }
                    }
                }
            }
            return false;
        } catch (Exception e) {
            AuditLog.write("update", "applyPending failed: " + e);
            return false;
        }
    }

    /** 正在运行的 jar（拿不到返回 null） */
    private static Path runningJar() {
        try {
            var src = Updater.class.getProtectionDomain().getCodeSource();
            if (src == null || src.getLocation() == null) {
                return null;
            }
            Path p = Path.of(src.getLocation().toURI()).toAbsolutePath();
            return Files.isRegularFile(p) ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 延迟删除 lib 下除 keep 之外的旧 ACL-*.jar：用 VBS 静默执行，不弹控制台 */
    private static void scheduleDeleteStaleJars(Path libDir, Path keep) {
        try {
            java.util.List<String> victims = new java.util.ArrayList<>();
            try (var stream = Files.list(libDir)) {
                for (Path p : stream.toList()) {
                    String n = p.getFileName().toString();
                    if (!n.startsWith("ACL-") || !n.endsWith(".jar")) {
                        continue;
                    }
                    if (keep != null && n.equals(keep.getFileName().toString())) {
                        continue;
                    }
                    victims.add(p.toAbsolutePath().toString());
                }
            }
            if (victims.isEmpty()) {
                return;
            }
            StringBuilder vbs = new StringBuilder();
            vbs.append("WScript.Sleep 5000\r\n");
            vbs.append("On Error Resume Next\r\n");
            vbs.append("Set fso = CreateObject(\"Scripting.FileSystemObject\")\r\n");
            for (String v : victims) {
                vbs.append("fso.DeleteFile \"").append(v.replace("\"", "\"\"")).append("\", True\r\n");
            }
            Path updateDir = com.mclauncher.AppHome.home().resolve("update");
            Files.createDirectories(updateDir);
            Path script = updateDir.resolve("cleanup-"
                    + System.currentTimeMillis() + ".vbs");
            Files.writeString(script, vbs.toString());
            new ProcessBuilder("wscript.exe", "//B", script.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            AuditLog.write("update", "scheduled silent cleanup: " + victims);
        } catch (Exception e) {
            AuditLog.write("update", "schedule cleanup failed: " + e);
        }
    }

    /** 当前运行的 lib 目录（拿不到返回 null） */
    private static Path currentLibDir() {
        try {
            var src = Updater.class.getProtectionDomain().getCodeSource();
            if (src == null || src.getLocation() == null) {
                return null;
            }
            Path p = Path.of(src.getLocation().toURI()).toAbsolutePath();
            return Files.isDirectory(p) ? p : p.getParent();
        } catch (Exception e) {
            return null;
        }
    }

    public static String sha256(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (var in = java.nio.file.Files.newInputStream(file)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public static String sha1(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

}
