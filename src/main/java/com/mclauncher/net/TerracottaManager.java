package com.mclauncher.net;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 陶瓦联机（Terracotta）客户端管理：按平台下载官方 Release、解压、启动。
 * 与 HMCL 使用同一个开源方案，面板默认 http://127.0.0.1:1024 。
 */
public final class TerracottaManager {

    public static final String PANEL_URL = "http://127.0.0.1:1024";
    private static final String API =
            "https://api.github.com/repos/burningtnt/Terracotta/releases/latest";

    private static Process process;
    /** Terracotta 实际监听的面板地址（端口由它自己选择，需要从输出里解析） */
    private static volatile String panelUrl;

    private TerracottaManager() {
    }

    public static Path workDir() {
        return com.mclauncher.CachePaths.root().resolve("terracotta");
    }

    /** 已解压时返回可执行文件，否则 null */
    public static Path executable() {
        Path dir = workDir();
        if (!Files.isDirectory(dir)) {
            return null;
        }
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        try (var stream = Files.walk(dir, 4)) {
            // 官方包里的文件名带版本号（terracotta-0.4.2-windows-x86_64.exe），按前缀匹配
            return stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase();
                        if (!n.startsWith("terracotta")) {
                            return false;
                        }
                        return windows ? n.endsWith(".exe") : !n.contains(".");
                    })
                    .max(java.util.Comparator.comparingLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (Exception e) {
                            return 0L;
                        }
                    }))
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    /** 联机面板端口是否已就绪（并非所有版本都会开 HTTP 端口） */
    /** 兜底设置面板地址（例如从旧实例日志里找回） */
    public static void setPanelUrl(String url) {
        panelUrl = url;
    }

    /** 已解析到的面板地址；启动完成前为 null */
    public static String panelUrl() {
        return panelUrl;
    }

    public static boolean isPanelUp() {
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress("127.0.0.1", 1024), 800);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isRunning() {
        return process != null && process.isAlive();
    }

    static String assetNameFor(String releaseTag) {
        String os = System.getProperty("os.name").toLowerCase();
        String arch = System.getProperty("os.arch").toLowerCase();
        String platform = os.contains("win") ? "windows"
                : os.contains("mac") ? "macos" : "linux";
        String cpu = (arch.contains("aarch64") || arch.contains("arm64")) ? "arm64" : "x86_64";
        return "terracotta-" + releaseTag.substring(1) + "-" + platform + "-" + cpu + "-pkg.tar.gz";
    }

    public static Path ensureInstalled(Consumer<String> log) throws Exception {
        Path exe = executable();
        if (exe != null) {
            return exe;
        }
        Path dir = workDir();
        Files.createDirectories(dir);
        if (log != null) {
            log.accept("正在获取 Terracotta 最新版本…");
        }
        String tag = fetchLatestTag();
        String asset = assetNameFor(tag);
        String url = "https://github.com/burningtnt/Terracotta/releases/download/"
                + tag + "/" + asset;
        Path archive = dir.resolve(asset);
        if (log != null) {
            log.accept("正在下载 " + asset + "（约 8 MB）…");
        }
        download(url, archive);
        if (log != null) {
            log.accept("正在解压…");
        }
        extract(archive, dir);
        Files.deleteIfExists(archive);
        for (int i = 0; i < 20; i++) {
            exe = executable();
            if (exe != null) {
                return exe;
            }
            Thread.sleep(150);
        }
        throw new IllegalStateException("解压后未找到 Terracotta 可执行文件");
    }

    private static String fetchLatestTag() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(API).openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(15_000);
        conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
        try (InputStream in = conn.getInputStream()) {
            String json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            int i = json.indexOf("\"tag_name\"");
            int start = json.indexOf('"', json.indexOf(':', i) + 1);
            int end = json.indexOf('"', start + 1);
            return json.substring(start + 1, end);
        } finally {
            conn.disconnect();
        }
    }

    private static void download(String url, Path target) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("User-Agent", "ACL/" + com.mclauncher.AppInfo.VERSION);
        try (InputStream in = conn.getInputStream()) {
            Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            conn.disconnect();
        }
    }

    private static void extract(Path archive, Path dir) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add("tar");
        cmd.add("-xzf");
        cmd.add(archive.toAbsolutePath().toString());
        cmd.add("-C");
        cmd.add(dir.toAbsolutePath().toString());
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
        int code = p.waitFor();
        if (code != 0) {
            throw new IllegalStateException("解压失败（tar 退出码 " + code + "）");
        }
    }

    private static void trace(String msg) {
        try {
            java.nio.file.Files.writeString(com.mclauncher.CachePaths.root()
                            .resolve("terracotta.log"),
                    System.currentTimeMillis() + " " + msg + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    public static boolean start(Consumer<String> log) throws Exception {
        trace("start() enter");
        if (isRunning()) {
            // 重复点击时不要清空已解析到的地址，否则界面会误判为启动失败
            if (panelUrl == null) {
                panelUrl = portFromExistingLogs();
            }
            trace("already running, panel=" + panelUrl);
            return true;
        }
        panelUrl = null;
        Path exe = ensureInstalled(log);
        trace("exe=" + exe);
        ProcessBuilder pb = new ProcessBuilder(exe.toAbsolutePath().toString());
        pb.directory(exe.getParent().toFile());
        pb.redirectErrorStream(true);
        trace("launching " + exe.getFileName());
        process = pb.start();
        trace("process started pid=" + process.pid());
        // 必须持续读取子进程输出：管道缓冲区写满后进程会被阻塞（表现为"启动了但没界面/没端口"）
        Thread drain = new Thread(() -> {
            try (var in = process.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    String text = new String(buf, 0, n,
                            java.nio.charset.StandardCharsets.UTF_8);
                    trace("out: " + text.stripTrailing());
                    var m = java.util.regex.Pattern
                            .compile("http://127\\.0\\.0\\.1:\\d+").matcher(text);
                    if (m.find()) {
                        panelUrl = m.group();
                        trace("panel=" + panelUrl);
                    }
                    if (panelUrl == null) {
                        var pm = java.util.regex.Pattern
                                .compile("port\\s*=\\s*(\\d{2,5})").matcher(text);
                        if (pm.find()) {
                            panelUrl = "http://127.0.0.1:" + pm.group(1);
                            trace("panel=" + panelUrl);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }, "terracotta-output");
        drain.setDaemon(true);
        drain.start();

        // 若已有别的 Terracotta 实例占着全局互斥锁，我们启动的进程会立刻退出，
        // 此时从它的日志里把真实端口找回来，避免界面一直停在"正在启动"。
        for (int i = 0; i < 10 && panelUrl == null; i++) {
            Thread.sleep(300);
            if (process.isAlive()) {
                break;
            }
        }
        if (!process.isAlive() && panelUrl == null) {
            String fromLog = portFromExistingLogs();
            if (fromLog != null) {
                panelUrl = fromLog;
                trace("reuse existing instance " + panelUrl);
            }
        }
        if (log != null) {
            log.accept("Terracotta 已启动，正在打开联机面板…");
        }
        return true;
    }

    /** 从 %TEMP%	erracotta\*pplication.log 里找出正在运行实例的端口 */
    public static String portFromExistingLogs() {
        try {
            java.nio.file.Path base = java.nio.file.Path.of(
                    System.getProperty("java.io.tmpdir"), "terracotta");
            if (!java.nio.file.Files.isDirectory(base)) {
                return null;
            }
            var files = java.nio.file.Files.walk(base, 3)
                    .filter(java.nio.file.Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().equals("application.log"))
                    .sorted(java.util.Comparator.comparingLong(p -> {
                        try {
                            return java.nio.file.Files.getLastModifiedTime(p).toMillis();
                        } catch (Exception e) {
                            return 0L;
                        }
                    }))
                    .toList();
            for (int i = files.size() - 1; i >= 0; i--) {
                String text = java.nio.file.Files.readString(files.get(i));
                var m = java.util.regex.Pattern.compile("http://127\\.0\\.0\\.1:\\d+")
                        .matcher(text);
                String found = null;
                while (m.find()) {
                    found = m.group();
                }
                if (found != null) {
                    return found;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static void stop() {
        if (process != null && process.isAlive()) {
            process.destroy();
        }
        process = null;
    }
}
