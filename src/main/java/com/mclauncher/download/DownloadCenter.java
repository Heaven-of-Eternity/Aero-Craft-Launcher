package com.mclauncher.download;

import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 下载中心：全局多任务下载登记处。
 *
 * <p>任何下载（模组、资源包、光影、版本安装）都可以 {@link #start} 注册成一个任务，
 * 由界面上的右下角悬浮球统一展示进度。任务运行在独立的后台线程，取消通过
 * 每个任务自己的可见性标志位传递，互不影响。</p>
 */
public final class DownloadCenter {

    /** 任务状态 */
    public enum State { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

    /** 任务体：在后台线程执行，可用 {@link TaskItem} 上报进度与检查取消 */
    @FunctionalInterface
    public interface Work {
        void run(TaskItem task) throws Exception;
    }

    /** 单个下载任务（属性都是 JavaFX 可绑定类型，便于卡片直接绑定） */
    public static final class TaskItem {
        private final String id = UUID.randomUUID().toString();
        private final StringProperty title = new SimpleStringProperty("");
        private final StringProperty subtitle = new SimpleStringProperty("");
        /** 0~1；-1 表示未知总大小（界面显示不确定进度） */
        private final DoubleProperty progress = new SimpleDoubleProperty(-1);
        private final ObjectProperty<State> state = new SimpleObjectProperty<>(State.RUNNING);
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private volatile Runnable cancelHook;
        /** 失败后可重试的原始任务体 */
        private volatile Work retryWork;
        /** 失败详情（完整堆栈前若干行），供卡片"详情"查看 */
        private volatile String errorDetail = "";
        /** 任务图标（模组/整合包封面），没有则界面用状态图标 */
        private final StringProperty iconUrl = new SimpleStringProperty("");
        /** 自定义任务自己算的速度（如多线程下载），非空时优先于全局估算 */
        private final StringProperty speedText = new SimpleStringProperty("");

        /** 统一入口：非 FX 线程写入一律切回 FX 线程 */
        private static void onFx(Runnable action) {
            if (Platform.isFxApplicationThread()) {
                action.run();
            } else {
                Platform.runLater(action);
            }
        }

        public void setTitle(String text) {
            String v = text == null ? "" : text;
            onFx(() -> title.set(v));
        }

        public void setState(State newState) {
            onFx(() -> state.set(newState));
        }

        public String iconUrl() { return iconUrl.get(); }

        public StringProperty iconUrlProperty() { return iconUrl; }

        public void setIconUrl(String url) {
            String v = url == null ? "" : url;
            onFx(() -> iconUrl.set(v));
        }

        public String id() { return id; }
        public StringProperty titleProperty() { return title; }
        public StringProperty subtitleProperty() { return subtitle; }
        public DoubleProperty progressProperty() { return progress; }
        public ObjectProperty<State> stateProperty() { return state; }
        public double progress() { return progress.get(); }
        public State state() { return state.get(); }
        public boolean isCancelled() { return cancelled.get(); }

        public void setProgress(double value) {
            double v = Math.max(-1, Math.min(1, value));
            onFx(() -> progress.set(v));
        }

        public String speedText() {
            return speedText.get();
        }

        public void setSpeedText(String text) {
            String v = text == null ? "" : text;
            onFx(() -> speedText.set(v));
        }

        public String errorDetail() {
            return errorDetail;
        }

        public void errorDetail(String text) {
            this.errorDetail = text == null ? "" : text;
        }

        public void setSubtitle(String text) {
            String v = text == null ? "" : text;
            onFx(() -> subtitle.set(v));
        }

        /** 取消动作由下载实现自己注册（关闭流 / 断开连接） */
        public void onCancel(Runnable hook) { this.cancelHook = hook; }

        public void cancel() {
            if (!cancelled.compareAndSet(false, true)) {
                return;
            }
            Runnable hook = cancelHook;
            if (hook != null) {
                try { hook.run(); } catch (Exception ignored) { }
            }
            Platform.runLater(() -> {
                state.set(State.CANCELLED);
                scheduleCleanup();
            });
        }

        void done() {
            try {
                com.mclauncher.mod.InstalledMods.clearCache();
            } catch (Exception ignored) {
            }
            try {
                com.mclauncher.ui.Notifier.notify("下载完成", titleProperty().get());
            } catch (Exception ignored) {
            }
            for (var listener : FINISHED) {
                try {
                    listener.accept(this);
                } catch (Exception ignored) {
                }
            }
            Platform.runLater(() -> {
                progress.set(1);
                state.set(State.DONE);
                scheduleCleanup();
            });
        }

        void fail() {
            Platform.runLater(() -> {
                state.set(State.FAILED);
                scheduleCleanup();
            });
        }
    }

    private static final ObservableList<TaskItem> TASKS = FXCollections.observableArrayList();

    /** 同时进行的任务上限，超出的排队等待（其余照常展示卡片） */
    private static final int MAX_CONCURRENT = 4;
    private static final java.util.ArrayDeque<TaskItem> QUEUE = new java.util.ArrayDeque<>();
    private static final java.util.Map<String, Work> PENDING = new java.util.concurrent.ConcurrentHashMap<>();

    private DownloadCenter() {
    }

    public static ObservableList<TaskItem> tasks() {
        return TASKS;
    }

    public static boolean hasTasks() {
        return !TASKS.isEmpty();
    }

    public static long runningCount() {
        return new java.util.ArrayList<>(TASKS).stream()
                .filter(t -> t.state() == State.RUNNING).count();
    }

    /** 注册并启动一个任务；返回的任务对象可用于界面绑定 */
    /** 新任务开始时的回调（界面据此自动打开下载中心页） */
    private static volatile java.util.function.Consumer<TaskItem> onTaskStarted;

    public static void setOnTaskStarted(java.util.function.Consumer<TaskItem> listener) {
        onTaskStarted = listener;
    }

    public static TaskItem start(String title, String subtitle, Work work) {
        return start(title, subtitle, null, work);
    }

    public static TaskItem start(String title, String subtitle, String iconUrl, Work work) {
        TaskItem task = new TaskItem();
        task.setTitle(title);
        task.setSubtitle(subtitle);
        task.setIconUrl(iconUrl);
        task.retryWork = work;
        PENDING.put(task.id(), work);
        Platform.runLater(() -> TASKS.add(0, task));   // 新任务置顶
        java.util.function.Consumer<TaskItem> listener = onTaskStarted;
        if (listener != null) {
            Platform.runLater(() -> listener.accept(task));
        }
        if (runningCount() >= MAX_CONCURRENT) {
            task.setState(State.QUEUED);
            task.setSubtitle("排队中…");
            QUEUE.addLast(task);
        } else {
            launch(task);
        }
        return task;
    }

    /** 启动一个任务线程；结束后腾出并发名额，拉取队列里的下一个 */
    private static void launch(TaskItem task) {
        Work work = PENDING.remove(task.id());
        if (work == null) {
            return;
        }
        task.setState(State.RUNNING);
        Thread thread = new Thread(() -> {
            try {
                work.run(task);
                if (task.isCancelled()) {
                    task.setState(State.CANCELLED);
                } else {
                    task.done();
                }
            } catch (Throwable e) {
                if (task.isCancelled()) {
                    task.setState(State.CANCELLED);
                } else {
                    String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                    task.setSubtitle(msg);
                    java.io.StringWriter sw = new java.io.StringWriter();
                    e.printStackTrace(new java.io.PrintWriter(sw));
                    String trace = sw.toString();
                    task.errorDetail(trace.length() > 1800 ? trace.substring(0, 1800) : trace);
                    logFailure(task.titleProperty().get(), msg, e);
                    task.fail();
                }
            }
        }, "dl-" + task.id().substring(0, 8));
        thread.setDaemon(true);
        thread.start();
    }

    /** 从队列里取下一个可运行的任务（由 state 监听触发） */
    private static void pump() {
        if (runningCount() >= MAX_CONCURRENT) {
            return;
        }
        TaskItem next = QUEUE.pollFirst();
        if (next == null) {
            return;
        }
        launch(next);
    }

    /**
     * 全部任务结束后延迟清理：让右下角悬浮球在下载完成后自动消失，
     * 而不是一直挂着一堆已完成卡片。3 秒足够用户看清“完成”状态。
     */
    private static void scheduleCleanup() {
        Platform.runLater(DownloadCenter::pump);
        if (TASKS.stream().anyMatch(t -> t.state() == State.RUNNING
                || t.state() == State.QUEUED)) {
            return;
        }
        javafx.animation.PauseTransition wait =
                new javafx.animation.PauseTransition(javafx.util.Duration.seconds(3));
        wait.setOnFinished(e -> {
            if (TASKS.stream().noneMatch(t -> t.state() == State.RUNNING)) {
                TASKS.removeIf(t -> t.state() != State.RUNNING);
            }
        });
        wait.play();
    }

    /** 失败详情落盘，方便排查（%APPDATA%/ACL/download-errors.log） */
    private static void logFailure(String title, String msg, Throwable e) {
        try {
            java.nio.file.Path f = java.nio.file.Path.of(
                    System.getenv().getOrDefault("APPDATA", "."), "ACL", "download-errors.log");
            java.nio.file.Files.createDirectories(f.getParent());
            StringBuilder sb = new StringBuilder();
            sb.append("=== ").append(java.time.LocalDateTime.now()).append(" | ").append(title)
                    .append(" ===").append(System.lineSeparator())
                    .append(msg).append(System.lineSeparator());
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            sb.append(sw).append(System.lineSeparator());
            java.nio.file.Files.writeString(f, sb.toString(),
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    /** 从列表移除一个任务（已完成/失败后由用户点“移除”） */
    /** 失败任务重试：把原任务体放回待运行队列并重新启动 */
    public static void retry(TaskItem task) {
        if (task == null || task.retryWork == null || task.state() == State.RUNNING) {
            return;
        }
        task.setProgress(0);
        task.setSubtitle("重试中…");
        task.setState(State.RUNNING);
        PENDING.put(task.id(), task.retryWork);
        launch(task);
    }

    /** 任务完成监听（用于下载后刷新依赖/列表状态） */
    private static final java.util.List<java.util.function.Consumer<TaskItem>> FINISHED =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void onFinished(java.util.function.Consumer<TaskItem> listener) {
        if (listener != null) {
            FINISHED.add(listener);
        }
    }

    public static void dismiss(TaskItem task) {
        QUEUE.remove(task);
        PENDING.remove(task.id());
        Platform.runLater(() -> TASKS.remove(task));
    }

    /**
     * HTTP 下载到文件，带进度与取消；总大小未知时进度为 -1。
     * 供各下载实现复用，避免每处重复写流拷贝。
     */
    /** 下载文件：先试镜像地址，失败再回退官方 CDN（整合包/大文件常因镜像缺失而失败） */
    public static void downloadAuto(String mirrorUrl, String officialUrl, Path target,
                                    TaskItem task, String userAgent) throws IOException {
        // 走分段下载器：多线程 + 速度显示；先官方后镜像
        java.util.List<String> urls = new java.util.ArrayList<>();
        if (preferOfficial) {
            if (officialUrl != null && !officialUrl.isBlank()) {
                urls.add(officialUrl);
            }
            if (mirrorUrl != null && !mirrorUrl.isBlank() && !urls.contains(mirrorUrl)) {
                urls.add(mirrorUrl);
            }
        } else {
            if (mirrorUrl != null && !mirrorUrl.isBlank()) {
                urls.add(mirrorUrl);
            }
            if (officialUrl != null && !officialUrl.isBlank() && !urls.contains(officialUrl)) {
                urls.add(officialUrl);
            }
        }
        if (urls.isEmpty()) {
            throw new IOException("下载失败：没有可用地址");
        }
        IOException last = null;
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            HttpFileDownloader downloader = new HttpFileDownloader(url, target, downloadThreads, downloadLimitKbps, userAgent);
            task.onCancel(downloader::cancel);
            try {
                if (i > 0) {
                    task.setSubtitle("官方下载失败，改用镜像…");
                }
                downloader.run(new HttpFileDownloader.Listener() {
                    @Override
                    public void onProgress(long received, long total, double speed) {
                        // progress 属性必须在 FX 线程修改，否则进度条不刷新
                        javafx.application.Platform.runLater(() -> task.progressProperty()
                                .set(total > 0 ? (double) received / total : -1));
                        task.setSubtitle(formatSize(received)
                                + (total > 0 ? " / " + formatSize(total) : ""));
                        task.setSpeedText(speed > 0
                                ? String.format("%.1f MB/s", speed / 1048576.0) : "");
                    }

                    @Override
                    public void onMessage(String message) {
                        task.setSubtitle(message);
                    }
                });
                try {
                    DownloadHistory.add(task.titleProperty().get(), url, target,
                            java.nio.file.Files.size(target));
                } catch (Exception ignored) {
                }
                return;
            } catch (Exception e) {
                last = e instanceof IOException io ? io : new IOException(e);
                com.mclauncher.AuditLog.write("download",
                        "failed " + url + " : " + e.getMessage());
                if (task.isCancelled()) {
                    return;
                }
            }
        }
        String reason = last == null ? "未知错误" : String.valueOf(last.getMessage());
        throw new IOException("下载失败：" + reason);
    }

    /** 文件下载优先源：true=官方优先，false=镜像优先 */
    private static volatile boolean preferOfficial = true;
    /** 并发线程数（设置页可调） */
    private static volatile int downloadThreads = 32;

    public static void setDownloadThreads(int value) {
        downloadThreads = Math.max(1, Math.min(64, value));
    }

    public static void setPreferOfficial(boolean value) {
        preferOfficial = value;
    }

    /** 全局下载限速（KB/s，0 = 不限速），由设置页写入 */
    private static volatile int downloadLimitKbps = 0;

    public static void setDownloadLimitKbps(int limit) {
        downloadLimitKbps = Math.max(0, limit);
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / 1048576.0);
    }



    public static void download(String url, Path target, TaskItem task, String userAgent) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(20_000);
            conn.setInstanceFollowRedirects(true);
            if (userAgent != null) {
                conn.setRequestProperty("User-Agent", userAgent);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            long total = conn.getContentLengthLong();
            HttpURLConnection finalConn = conn;
            task.onCancel(() -> {
                try { finalConn.disconnect(); } catch (Exception ignored) { }
            });
            Files.createDirectories(target.getParent());
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[64 * 1024];
                long read = 0;
                int n;
                try (var out = Files.newOutputStream(target, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
                    while ((n = in.read(buf)) > 0) {
                        if (task.isCancelled()) {
                            throw new IOException("已取消");
                        }
                        out.write(buf, 0, n);
                        read += n;
                        com.mclauncher.download.SpeedMeter.addBytes(n);
                        task.setSubtitle(formatSize(read) + " / "
                                + (total > 0 ? formatSize(total) : "?"));
                        task.setSpeedText(com.mclauncher.download.SpeedMeter.format(
                                com.mclauncher.download.SpeedMeter.bytesPerSecond()));
                        task.setProgress(total > 0 ? (double) read / total : -1);
                    }
                }
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            if (task.isCancelled()) {
                Files.deleteIfExists(target);
            }
        }
    }
}
