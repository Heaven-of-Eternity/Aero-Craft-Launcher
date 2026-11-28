package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 右侧抽屉：显示某个实例已安装的模组。
 * 左边缘可拖动改变宽度——拉宽显示名称/版本，收窄只留图标。
 */
public class InstanceModDrawer extends HBox {

    private static final double COMPACT_WIDTH = 120;
    private static final double MIN_WIDTH = 72;
    private static final double MAX_WIDTH = 420;

    private final VBox list = new VBox(6);
    private final Label title = new Label("已安装模组");
    private final Label count = new Label();
    private final ScrollPane scroll;
    private final Region handle = new Region();
    private final javafx.scene.control.Button collapseBtn = new javafx.scene.control.Button("\u203a");
    private Runnable onCollapse;
    private String kind = "模组";

    public InstanceModDrawer() {
        getStyleClass().add("mod-drawer");
        setAlignment(Pos.TOP_LEFT);
        setMinWidth(0);
        setPrefWidth(280);
        setMaxWidth(MAX_WIDTH);

        // 左边缘：拖拽条 + 居中折叠按钮
        handle.getStyleClass().add("mod-drawer-handle");
        handle.setMinWidth(6);
        handle.setPrefWidth(6);
        handle.setMaxWidth(6);
        handle.setMaxHeight(Double.MAX_VALUE);
        handle.setCursor(javafx.scene.Cursor.H_RESIZE);
        installResize();

        collapseBtn.getStyleClass().add("mod-drawer-collapse");
        collapseBtn.setMinSize(26, 26);
        collapseBtn.setMaxSize(26, 26);
        collapseBtn.setOnAction(e -> {
            if (onCollapse != null) {
                onCollapse.run();
            }
        });
        StackPane collapseLayer = new StackPane(handle, collapseBtn);
        StackPane.setAlignment(handle, javafx.geometry.Pos.CENTER_LEFT);
        StackPane.setAlignment(collapseBtn, javafx.geometry.Pos.CENTER_LEFT);
        StackPane.setMargin(collapseBtn, new Insets(0, 0, 0, -10));
        collapseLayer.setMinWidth(14);
        collapseLayer.setPrefWidth(14);
        collapseLayer.setMaxWidth(14);

        title.getStyleClass().add("mod-drawer-title");
        count.getStyleClass().add("mod-drawer-count");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, title, spacer, count);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(14, 12, 10, 12));

        list.setPadding(new Insets(0, 10, 10, 10));
        scroll = new ScrollPane(list);
        SmoothScroll.install(scroll);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("mod-drawer-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        VBox body = new VBox(header, scroll);
        body.setMinWidth(0);
        scroll.setMinWidth(0);
        HBox.setHgrow(body, Priority.ALWAYS);
        getChildren().addAll(collapseLayer, body);

        // 收窄到阈值以下时只显示图标
        prefWidthProperty().addListener((o, ov, nv) -> updateCompact(nv.doubleValue()));
        updateCompact(getPrefWidth());
    }

    public void setOnCollapse(Runnable action) {
        this.onCollapse = action;
    }

    private void installResize() {
        final double[] start = new double[2];
        handle.setOnMousePressed(e -> {
            if (prefWidthProperty().isBound()) {
                prefWidthProperty().unbind();
                setPrefWidth(getWidth() > 0 ? getWidth() : getPrefWidth());
            }
            start[0] = e.getSceneX();
            start[1] = getPrefWidth();
        });
        handle.setOnMouseDragged(e -> {
            double width = start[1] - (e.getSceneX() - start[0]);
            setPrefWidth(Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, width)));
        });
    }

    /** 异步刷新：先显示“读取中”，避免读取大量 jar 阻塞 UI */
    public void setInstanceAsync(Path dir, String instanceId, String kindLabel) {
        this.kind = kindLabel == null || kindLabel.isBlank() ? "模组" : kindLabel;
        title.setText(instanceId == null || instanceId.isBlank()
                ? "已安装" + this.kind : instanceId);
        count.setText("");
        Label loading = new Label("读取中…");
        loading.getStyleClass().add("mod-drawer-empty");
        list.getChildren().setAll(loading);
        new Thread(() -> {
            List<ModEntry> mods = read(dir);
            javafx.application.Platform.runLater(() -> fill(mods, instanceId));
        }, "drawer-mods").start();
    }

    private void fill(List<ModEntry> mods, String instanceId) {
        list.getChildren().clear();
        count.setText(mods.isEmpty() ? "" : mods.size() + " 个");
        if (mods.isEmpty()) {
            javafx.scene.control.Label empty =
                    new javafx.scene.control.Label("这个实例还没有" + kind);
            empty.getStyleClass().add("mod-drawer-empty");
            list.getChildren().add(empty);
            return;
        }
        java.util.List<javafx.scene.Node> rows = new java.util.ArrayList<>();
        for (ModEntry m : mods) {
            javafx.scene.Node row = buildRow(m);
            list.getChildren().add(row);
            rows.add(row);
        }
        playRowsEntrance(rows);
        updateCompact(getPrefWidth());
        // 图标解析全放后台：批量查询 + 兜底搜索都不能占用 UI 线程
        int gen = ++generation;
        lastMods = mods;
        new Thread(() -> fetchRemoteIcons(mods, gen), "drawer-icon-bulk").start();
        startIconRetry(gen);
    }


    /** 没有本地封面的模组：按名称并发搜索图标（带名称→URL、URL→图片两级缓存） */
    private void fetchRemoteIcons(List<ModEntry> mods, int gen) {
        List<ModEntry> pending = new ArrayList<>();
        for (ModEntry m : mods) {
            if (m.image == null && !m.iconApplied) {
                pending.add(m);
            }
        }
        if (pending.isEmpty()) {
            return;
        }
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(12, r -> {
                    Thread t = new Thread(r, "drawer-icon");
                    t.setDaemon(true);
                    return t;
                });
        for (ModEntry m : pending) {
            pool.submit(() -> {
                try {
                    if (gen != generation) {
                        return;
                    }
                    String query = m.name == null ? ""
                            : m.name.replaceAll("(?i)\\.jar$", "").trim();
                    if (query.isEmpty()) {
                        return;
                    }
                    String found = ICON_URL_CACHE.get(query);
                    // 旧缓存里存过 /data/<id>/icon.png（镜像 400）：视为失效，重新搜索
                    if (found != null && found.matches(".*/data/[^/]+/icon[.]png$")) {
                        found = null;
                    }
                    if (found == null) {
                        found = com.mclauncher.download.ModrinthApi.searchIconUrl(
                                query, null, projectTypeForKind());
                        rememberUrl(query, found);
                    }
                    if (found != null && !found.isBlank()) {
                        applyIconIfCurrent(m, found, gen);
                    }
                } catch (Throwable ignored) {
                }
            });
        }
        pool.shutdown();
    }

    /** 缺图的条目每 4 秒重试一轮（最多 8 轮），抽屉不可见时自动停止 */
    private void startIconRetry(int gen) {
        stopIconRetry();
        retryRound = 0;
        iconRetry = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.seconds(4), e -> {
                    if (gen != generation || !isVisible() || getScene() == null) {
                        stopIconRetry();
                        return;
                    }
                    retryRound++;
                    java.util.List<ModEntry> missing = new ArrayList<>();
                    for (ModEntry m : lastMods) {
                        if (m != null && m.image == null && !m.iconApplied) {
                            missing.add(m);
                        }
                    }
                    if (missing.isEmpty() || retryRound > 8) {
                        stopIconRetry();
                        return;
                    }
                    new Thread(() -> fetchRemoteIcons(missing, gen), "drawer-icon-retry").start();
                }));
        iconRetry.setCycleCount(javafx.animation.Animation.INDEFINITE);
        iconRetry.play();
    }

    private void stopIconRetry() {
        if (iconRetry != null) {
            iconRetry.stop();
            iconRetry = null;
        }
    }

    /** 后台线程加载图片，回到 FX 线程替换图标 */
    private void applyIconIfCurrent(ModEntry m, String url, int gen) {
        Image img = IconLoader.load(com.mclauncher.download.ModrinthApi.rewriteCdn(url));
        if (img == null || img.isError()) {
            return;
        }
        javafx.application.Platform.runLater(() -> {
            if (gen != generation || m.chip == null) {
                return;
            }
            ImageView view = new ImageView(img);
            view.setFitWidth(32);
            view.setFitHeight(32);
            view.setPreserveRatio(true);
            Rectangle clip = new Rectangle(32, 32);
            clip.setArcWidth(16);
            clip.setArcHeight(16);
            view.setClip(clip);
            m.chip.getChildren().setAll(view);
            m.iconApplied = true;
        });
    }

    /** 把某行的图标换成远程图片（异步加载后回到 FX 线程） */
    private static void applyIcon(ModEntry m, String url) {
        Image img = IconLoader.load(com.mclauncher.download.ModrinthApi.rewriteCdn(url));
        if (img == null || img.isError()) {
            return;
        }
        javafx.application.Platform.runLater(() -> {
            if (m.chip == null) {
                return;
            }
            ImageView view = new ImageView(img);
            view.setFitWidth(32);
            view.setFitHeight(32);
            view.setPreserveRatio(true);
            Rectangle clip = new Rectangle(32, 32);
            clip.setArcWidth(16);
            clip.setArcHeight(16);
            view.setClip(clip);
            m.chip.getChildren().setAll(view);
        });
    }

    /** 名称 → 图标 URL（跨会话持久化） */
    private static final java.util.Map<String, String> ICON_URL_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.nio.file.Path URL_CACHE_FILE = com.mclauncher.CachePaths.root().resolve("icon-urls.tsv");
    private static final java.util.concurrent.atomic.AtomicInteger URL_SAVE_TICK =
            new java.util.concurrent.atomic.AtomicInteger();

    static {
        try {
            if (java.nio.file.Files.isRegularFile(URL_CACHE_FILE)) {
                for (String line : java.nio.file.Files.readAllLines(URL_CACHE_FILE)) {
                    int i = line.indexOf('\t');
                    if (i > 0) {
                        ICON_URL_CACHE.put(line.substring(0, i), line.substring(i + 1));
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static void rememberUrl(String name, String url) {
        if (name == null || url == null || url.isBlank()) {
            return;
        }
        ICON_URL_CACHE.put(name, url);
        if (URL_SAVE_TICK.incrementAndGet() % 10 == 0) {
            saveUrlCache();
        }
    }

    private static void saveUrlCache() {
        try {
            java.nio.file.Files.createDirectories(URL_CACHE_FILE.getParent());
            StringBuilder sb = new StringBuilder();
            ICON_URL_CACHE.forEach((k, v) -> sb.append(k).append('\t').append(v).append('\n'));
            java.nio.file.Files.writeString(URL_CACHE_FILE, sb.toString());
        } catch (Exception ignored) {
        }
    }

    /** 当前抽屉的加载代次，切实例后旧的异步结果直接丢弃 */
    private int generation = 0;
    /** 图标循环刷新：缺图的条目每隔几秒补一次，直到全部就绪或抽屉关闭 */
    private javafx.animation.Timeline iconRetry;
    private int retryRound;
    private java.util.List<ModEntry> lastMods = java.util.List.of();

    /**
     * 抽屉行入场：自右向左滑入 + 由小放大 + 高斯模糊消散（透明度渐变）。
     * 仅前 10 行加模糊，避免 80+ 行同时做高斯卷积导致掉帧。
     */
    private void playRowsEntrance(java.util.List<javafx.scene.Node> rows) {
        if (rows.isEmpty()) {
            return;
        }
        if (CardAnimator.isReducedMotion()) {
            for (javafx.scene.Node n : rows) {
                n.setOpacity(1);
                n.setTranslateX(0);
                n.setScaleX(1);
                n.setScaleY(1);
                n.setEffect(null);
            }
            return;
        }
        int index = 0;
        for (javafx.scene.Node row : rows) {
            int i = index++;
            if (i > 14) {
                row.setOpacity(1);
                continue;
            }
            row.setOpacity(0);
            row.setTranslateX(24);
            row.setScaleX(0.94);
            row.setScaleY(0.94);

            javafx.scene.effect.GaussianBlur blur = null;
            if (i < 10) {
                blur = new javafx.scene.effect.GaussianBlur(7);
                row.setEffect(blur);
            }

            javafx.animation.FadeTransition fade = new javafx.animation.FadeTransition(
                    javafx.util.Duration.millis(230), row);
            fade.setFromValue(0);
            fade.setToValue(1);
            fade.setInterpolator(javafx.animation.Interpolator.EASE_OUT);

            javafx.animation.TranslateTransition slide = new javafx.animation.TranslateTransition(
                    javafx.util.Duration.millis(260), row);
            slide.setFromX(24);
            slide.setToX(0);
            slide.setInterpolator(javafx.animation.Interpolator.SPLINE(0.16, 0.84, 0.28, 1));

            javafx.animation.ScaleTransition grow = new javafx.animation.ScaleTransition(
                    javafx.util.Duration.millis(260), row);
            grow.setFromX(0.94);
            grow.setToX(1);
            grow.setFromY(0.94);
            grow.setToY(1);
            grow.setInterpolator(javafx.animation.Interpolator.EASE_OUT);

            javafx.animation.ParallelTransition move = new javafx.animation.ParallelTransition(
                    fade, slide, grow);
            if (blur != null) {
                final javafx.scene.effect.GaussianBlur target = blur;
                javafx.animation.Timeline blurFade = new javafx.animation.Timeline(
                        new javafx.animation.KeyFrame(javafx.util.Duration.millis(240),
                                new javafx.animation.KeyValue(target.radiusProperty(), 0,
                                        javafx.animation.Interpolator.EASE_OUT)));
                blurFade.setOnFinished(e -> row.setEffect(null));
                move.getChildren().add(blurFade);
            }
            move.setDelay(javafx.util.Duration.millis(Math.min(i, 12) * 22));
            move.play();
        }
    }

    /** 当前抽屉对应的 Modrinth 项目类型（光影/资源包/数据包各自搜索） */
    private String projectTypeForKind() {
        String k = kind == null ? "" : kind;
        if (k.contains("光影")) {
            return "shader";
        }
        if (k.contains("资源包")) {
            return "resourcepack";
        }
        if (k.contains("数据包")) {
            return "datapack";
        }
        if (k.contains("整合包")) {
            return "modpack";
        }
        return "mod";
    }


    /**
     * 预取某个实例各类文件的图标：搜索 URL 并预下载到 IconLoader 磁盘缓存。
     * 后台执行，抽屉打开时直接命中缓存，不再等待网络。
     */
    public static void prefetchIcons(Path instanceDir) {
        record Target(String dir, String kind, String projectType) {
        }
        java.util.List<Target> targets = java.util.List.of(
                new Target("mods", "模组", "mod"),
                new Target("resourcepacks", "资源包", "resourcepack"),
                new Target("shaderpacks", "光影", "shader"),
                new Target("datapacks", "数据包", "datapack"));
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(8, r -> {
                    Thread t = new Thread(r, "icon-prefetch");
                    t.setDaemon(true);
                    return t;
                });
        for (Target target : targets) {
            Path dir = instanceDir.resolve(target.dir());
            if (!java.nio.file.Files.isDirectory(dir)) {
                continue;
            }
            java.util.List<Path> files;
            try (var stream = java.nio.file.Files.list(dir)) {
                files = stream.filter(java.nio.file.Files::isRegularFile).toList();
            } catch (Exception e) {
                continue;
            }
            for (Path file : files) {
                String query = file.getFileName().toString()
                        .replaceAll("(?i)\\.(jar|zip)(\\.disabled)?$", "").trim();
                if (query.isEmpty()) {
                    continue;
                }
                pool.submit(() -> {
                    try {
                        String url = ICON_URL_CACHE.get(query);
                        if (url == null || url.matches(".*/data/[^/]+/icon[.]png$")) {
                            url = com.mclauncher.download.ModrinthApi.searchIconUrl(
                                    query, null, target.projectType());
                            rememberUrl(query, url);
                        }
                        if (url != null && !url.isBlank()) {
                            IconLoader.load(com.mclauncher.download.ModrinthApi.rewriteCdn(url));
                        }
                    } catch (Throwable ignored) {
                    }
                });
            }
        }
        pool.shutdown();
    }

    /** 构建一行：图标（32）+ 名称/版本（12px 间距，垂直居中） */
    private HBox buildRow(ModEntry m) {
        StackPane icon = new StackPane();
        icon.getStyleClass().add("mod-drawer-icon");
        icon.setMinSize(32, 32);
        icon.setMaxSize(32, 32);
        m.chip = icon;
        if (m.image != null && !m.image.isError()) {
            ImageView view = new ImageView(m.image);
            view.setFitWidth(32);
            view.setFitHeight(32);
            view.setPreserveRatio(true);
            Rectangle clip = new Rectangle(32, 32);
            clip.setArcWidth(16);
            clip.setArcHeight(16);
            view.setClip(clip);
            icon.getChildren().add(view);
        } else {
            Label letter = new Label(m.name == null || m.name.isEmpty() ? "?"
                    : m.name.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
            letter.getStyleClass().add("mod-drawer-letter");
            icon.getChildren().add(letter);
        }

        Label name = new Label(m.name);
        name.getStyleClass().add("mod-drawer-name");
        name.setMaxWidth(Double.MAX_VALUE);
        name.setMinWidth(0);
        Label version = new Label(m.version == null || m.version.isBlank() ? "" : m.version);
        version.getStyleClass().add("mod-drawer-version");
        version.setMinWidth(0);

        VBox text = new VBox(1, name, version);
        text.setMinWidth(0);
        text.getStyleClass().add("mod-drawer-text");
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox row = new HBox(12, icon, text);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("mod-drawer-row");
        if (m.disabled) {
            row.getStyleClass().add("mod-drawer-row-disabled");
        }
        row.setUserData(text);
        return row;
    }

    /** 收窄到阈值以下时只显示图标 */
    private void updateCompact(double width) {
        boolean compact = width < COMPACT_WIDTH;
        for (javafx.scene.Node n : list.getChildren()) {
            if (n instanceof HBox row && row.getUserData() instanceof VBox text) {
                text.setVisible(!compact);
                text.setManaged(!compact);
            }
        }
        title.setVisible(!compact);
        title.setManaged(!compact);
        count.setVisible(!compact);
        count.setManaged(!compact);
    }

    /** 一行模组数据 */
    private static final class ModEntry {
        String modId;
        String name;
        String version;
        boolean disabled;
        Image image;
        javafx.scene.layout.StackPane chip;
        boolean iconApplied;
    }

    private static List<ModEntry> read(Path dir) {
        List<ModEntry> out = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) {
            return out;
        }
        try (var stream = Files.list(dir)) {
            for (Path jar : stream.filter(p -> Files.isDirectory(p)
                    || p.toString().toLowerCase().endsWith(".jar")
                    || p.toString().toLowerCase().endsWith(".jar.disabled")
                    || p.toString().toLowerCase().endsWith(".zip")
                    || p.toString().toLowerCase().endsWith(".zip.disabled")).toList()) {
                if (Files.isDirectory(jar)) {
                    ModEntry de = new ModEntry();
                    de.name = jar.getFileName().toString();
                    Path packPng = jar.resolve("pack.png");
                    Path iconPng = jar.resolve("icon.png");
                    Path use = Files.isRegularFile(packPng) ? packPng
                            : (Files.isRegularFile(iconPng) ? iconPng : null);
                    if (use != null) {
                        try {
                            Image img = new Image(use.toUri().toString(), 64, 64, true, true);
                            de.image = img.isError() ? null : img;
                        } catch (Exception ignored) {
                        }
                    }
                    out.add(de);
                    continue;
                }
                ModEntry e = new ModEntry();
                String fileName = jar.getFileName().toString();
                e.disabled = fileName.endsWith(".disabled");
                e.name = fileName.replaceAll("(?i)\\.jar(\\.disabled)?$", "");
                String manifestIcon = null;
                try (ZipFile zf = new ZipFile(jar.toFile())) {
                    ZipEntry fmj = zf.getEntry("fabric.mod.json");
                    if (fmj != null) {
                        String s = new String(zf.getInputStream(fmj).readAllBytes(),
                                StandardCharsets.UTF_8);
                        e.modId = firstMatch(s, "\"id\"\\s*:\\s*\"([^\"]*)\"", null);
                        e.name = firstMatch(s, "\"name\"\\s*:\\s*\"([^\"]*)\"", e.name);
                        e.version = firstMatch(s, "\"version\"\\s*:\\s*\"([^\"]*)\"", null);
                        manifestIcon = firstMatch(s, "\"icon\"\\s*:\\s*\"([^\"]*)\"", null);
                    } else {
                        ZipEntry toml = zf.getEntry("META-INF/mods.toml");
                        if (toml == null) {
                            toml = zf.getEntry("META-INF/neoforge.mods.toml");
                        }
                        if (toml != null) {
                            String s = new String(zf.getInputStream(toml).readAllBytes(),
                                    StandardCharsets.UTF_8);
                            e.modId = firstMatch(s, "(?m)^\\s*modId\\s*=\\s*\"([^\"]*)\"", null);
                            e.name = firstMatch(s, "(?m)^\\s*displayName\\s*=\\s*\"([^\"]*)\"", e.name);
                            e.version = firstMatch(s, "(?m)^\\s*version\\s*=\\s*\"([^\"]*)\"", null);
                            manifestIcon = firstMatch(s, "(?m)^\\s*logoFile\\s*=\\s*\"([^\"]*)\"", null);
                        }
                    }
                    java.util.List<String> candidates = new java.util.ArrayList<>();
                    if (manifestIcon != null && !manifestIcon.isBlank()) {
                        candidates.add(manifestIcon.replaceFirst("^/", ""));
                    }
                    candidates.addAll(java.util.List.of("icon.png", "logo.png",
                            "assets/icon.png", "pack.png"));
                    // 再扫一遍常见位置：assets/<id>/icon.png、根目录 <name>.png
                    var entries = zf.entries();
                    while (entries.hasMoreElements()) {
                        String name = entries.nextElement().getName();
                        if (name.matches("assets/[^/]+/(icon|logo)\\.png")) {
                            candidates.add(name);
                        } else if (name.matches("[^/]+\\.png")
                                && !name.equalsIgnoreCase("pack.png")) {
                            candidates.add(name);
                        }
                    }
                    for (String iconPath : candidates) {
                        ZipEntry icon = zf.getEntry(iconPath);
                        if (icon == null) {
                            continue;
                        }
                        try (InputStream in = zf.getInputStream(icon)) {
                            Image img = new Image(in, 64, 64, true, true);
                            if (!img.isError()) {
                                e.image = img;
                                break;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
                out.add(e);
            }
        } catch (Exception ignored) {
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    private static String firstMatch(String text, String regex, String fallback) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : fallback;
    }
}
