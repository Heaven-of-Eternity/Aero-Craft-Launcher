package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.controller.LoaderSelectionController;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.DownloadManager;
import com.mclauncher.version.VersionInfo;
import com.mclauncher.version.VersionManager;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 加载器选择页（参考 HMCL）：以卡片网格展示常见加载器
 * （Forge/Fabric/NeoForge/Quilt/LiteLoader/Fabric API），顶部显示当前 Minecraft 版本号。
 * 点击卡片 push 进入 LoaderVersionPage 加载器版本列表。
 */
public class LoaderSelectPage extends VBox {

    private final LauncherConfig config;
    private final DownloadManager downloadManager;
    private final VersionManager versionManager;
    private final LogConsole log;
    private final VersionInfo mcVersion;
    private final Runnable onBack;
    private final PageStack pageStack;
    private final Runnable onInstalled;
    /** 加载器购物车控制器：跨页面持久化已选加载器及版本 */
    private final LoaderSelectionController selectionController;

    /** 卡片 id -> 状态 Label（"不安装" / "已选: 版本号"），用于购物车变化时刷新 */
    private final Map<String, Label> tipLabels = new HashMap<>();
    /** 可选：安装到自定义实例名（留空则用加载器版本号作为实例名） */
    private final javafx.scene.control.TextField instanceNameField =
            new javafx.scene.control.TextField();
    /** 右下角"开始下载"大按钮：购物车非空时显示 */
    private Button startDownloadBtn;

    /** 加载器静态信息（图标为本地图片资源，位于 /images/loader/ 目录） */
    public record LoaderOption(String id, String displayName, String image, String tip) {
    }

    private static final List<LoaderOption> LOADERS = List.of(
            new LoaderOption("Forge", "Forge", "forge.png", "经典模组加载器"),
            new LoaderOption("Fabric", "Fabric", "fabric.png", "轻量快速加载器"),
            new LoaderOption("NeoForge", "NeoForge", "neoforge.png", "Forge 的继任者"),
            new LoaderOption("Quilt", "Quilt", "quilt.png", "Fabric 生态分支"),
            new LoaderOption("LiteLoader", "LiteLoader", "liteloader.png", "轻量 Mod 框架"),
            new LoaderOption("Fabric API", "Fabric API", "fabric.png", "Fabric 模组前置库"));

    public LoaderSelectPage(LauncherConfig config, DownloadManager downloadManager,
                            VersionManager versionManager, LogConsole log,
                            VersionInfo mcVersion, Runnable onBack,
                            PageStack pageStack, Runnable onInstalled,
                            LoaderSelectionController selectionController) {
        this.config = config;
        this.downloadManager = downloadManager;
        this.versionManager = versionManager;
        this.log = log;
        this.mcVersion = mcVersion;
        this.onBack = onBack;
        this.pageStack = pageStack;
        this.onInstalled = onInstalled;
        this.selectionController = selectionController;
        // 购物车变化（版本页点"确定"）时自动刷新本页卡片与下载按钮
        this.selectionController.setOnChange(this::refreshSelection);
        getStyleClass().add("page");
        long t0 = System.nanoTime();
        buildUi();
        if (Boolean.getBoolean("acl.ui.timing")) {
            try {
                java.nio.file.Files.writeString(
                        com.mclauncher.CachePaths.root().resolve("ui-timing.log"),
                        System.currentTimeMillis() + " build=LoaderSelectPage cost="
                                + ((System.nanoTime() - t0) / 1_000_000) + "ms"
                                + System.lineSeparator(),
                        java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (Exception ignored) {
            }
        }
    }

    /** 加载器图标缓存：页面反复进出时不再重复解码 */
    private static final java.util.Map<String, javafx.scene.image.Image> ICON_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private void buildUi() {
        HBox top = new HBox(12);
        top.setAlignment(Pos.CENTER_LEFT);
        CardButton backBtn = new CardButton("← 返回");
        backBtn.setOnAction(e -> onBack.run());
        Text title = new Text("选择加载器");
        title.getStyleClass().add("page-title");
        Label mcLabel = new Label("Minecraft " + mcVersion.getId());
        mcLabel.getStyleClass().add("loader-mc-label");
        instanceNameField.setPromptText("实例名称（必填）");
        instanceNameField.setPrefWidth(190);
        instanceNameField.getStyleClass().add("loader-instance-name");
        top.getChildren().addAll(backBtn, title, mcLabel, instanceNameField);

        GridPane grid = new GridPane();
        grid.getStyleClass().add("loader-grid");
        grid.setHgap(14);
        grid.setVgap(14);
        int cols = 3;
        for (int i = 0; i < cols; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / cols);
            grid.getColumnConstraints().add(cc);
        }
        // 骨架：先占位 5 个空卡片，真正内容分帧填充（每帧一张），
        // 这样切页动画能立刻开始，不会先冻结 100ms+
        java.util.List<VBox> placeholders = new java.util.ArrayList<>();
        for (int i = 0; i < LOADERS.size(); i++) {
            VBox placeholder = new VBox();
            placeholder.getStyleClass().add("loader-card");
            placeholder.setMinSize(0, 148);
            placeholder.setPrefSize(0, 148);
            placeholder.setMaxSize(Double.MAX_VALUE, 148);
            placeholders.add(placeholder);
            grid.add(placeholder, i % cols, i / cols);
            GridPane.setHgrow(placeholder, Priority.ALWAYS);
        }

        VBox body = new VBox(10, grid);
        VBox.setVgrow(body, Priority.ALWAYS);

        // 右下角"开始下载"大按钮：绝对定位于 StackPane，默认隐藏，购物车非空时显示
        startDownloadBtn = new Button("下载");
        startDownloadBtn.getStyleClass().addAll("btn-primary", "start-download-btn");
        startDownloadBtn.setOnAction(e -> startDownloadAll());
        startDownloadBtn.setVisible(false);
        startDownloadBtn.setManaged(false);
        StackPane content = new StackPane(body, startDownloadBtn);
        StackPane.setAlignment(startDownloadBtn, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(startDownloadBtn, new Insets(0, 6, 6, 0));
        VBox.setVgrow(content, Priority.ALWAYS);

        getChildren().addAll(top, content);
        setSpacing(14);
        // 顶部留白加大，让卡片网格整体下移一点（保持简洁）
        setPadding(new Insets(56, 24, 24, 24));

        refreshSelection();
        fillCardsProgressively(grid, placeholders, 0);
    }

    /** 每帧填充一张卡片，保持 UI 线程短任务 */
    private void fillCardsProgressively(GridPane grid, java.util.List<VBox> placeholders, int index) {
        if (index >= LOADERS.size()) {
            refreshSelection();
            return;
        }
        javafx.application.Platform.runLater(() -> {
            VBox real = buildCard(LOADERS.get(index));
            GridPane.setHgrow(real, Priority.ALWAYS);
            grid.getChildren().remove(placeholders.get(index));
            grid.add(real, index % 3, index / 3);
            fillCardsProgressively(grid, placeholders, index + 1);
        });
    }

    private VBox buildCard(LoaderOption opt) {
        VBox card = new VBox(8);
        card.getStyleClass().add("loader-card");
        card.setAlignment(Pos.CENTER);
        card.setMinSize(0, 148);
        card.setPrefSize(0, 148);
        card.setMaxSize(Double.MAX_VALUE, 148);

        ImageView icon = createIcon(opt.image());
        icon.getStyleClass().add("loader-icon");
        Label name = new Label(opt.displayName());
        name.getStyleClass().add("loader-name");
        Label tip = new Label("不安装");
        tip.getStyleClass().add("loader-tip");
        Label enter = new Label("→");
        enter.getStyleClass().add("loader-enter");
        card.getChildren().addAll(icon, name, tip, enter);
        tipLabels.put(opt.id(), tip);
        card.setOnMouseClicked(e -> {
            // 再次点击已选中的卡片 = 取消选择（否则用户无法去掉选错的加载器）
            String current = selectionController.selections().get(opt.id());
            if (current != null && !current.isBlank()) {
                selectionController.remove(opt.id());
                com.mclauncher.AuditLog.write("loader", "deselect " + opt.id());
                refreshSelection();
                return;
            }
            openLoaderVersion(opt);
        });
        return card;
    }

    /** 加载本地图片图标：40x40 按纵横比缩放；资源缺失时返回空白 ImageView，不崩溃 */
    private static ImageView createIcon(String image) {
        ImageView icon = new ImageView();
        try {
            java.net.URL url = LoaderSelectPage.class.getResource("/images/loader/" + image);
            if (url == null) {
                System.err.println("[LoaderSelectPage] 图标资源不存在: /images/loader/" + image);
                return icon;
            }
            javafx.scene.image.Image cached = ICON_CACHE.get(image);
            if (cached == null) {
                cached = new javafx.scene.image.Image(url.toExternalForm());
                ICON_CACHE.put(image, cached);
            }
            icon.setImage(cached);
        } catch (Exception e) {
            System.err.println("[LoaderSelectPage] 加载图标失败: /images/loader/" + image
                    + " - " + e.getMessage());
        }
        icon.setFitWidth(40);
        icon.setFitHeight(40);
        icon.setPreserveRatio(true);
        return icon;
    }

    private void openLoaderVersion(LoaderOption opt) {
        pageStack.push(new LoaderVersionPage(config, downloadManager, versionManager,
                log, mcVersion, opt, pageStack::pop, onInstalled, selectionController));
    }

    /** 购物车变化时刷新：卡片状态文本（不安装 / 已选: 版本号）+ "开始下载"按钮可见性 */
    /** 丢弃过期/非法选择（例如卡片缓存下来的 Fabric API 版本号），避免一直用错版本安装 */
    private void sanitizeSelection() {
        java.util.Map<String, String> sel = new java.util.HashMap<>(
                selectionController.selections());
        java.util.List<String> stale = new java.util.ArrayList<>();
        for (var e : sel.entrySet()) {
            String v = e.getValue();
            // Fabric API 的版本号本身就带 '+'（如 0.166.2+26.3），不能当成脏数据
            if ("Fabric API".equals(e.getKey())) {
                if (v == null || v.isBlank()) {
                    stale.add(e.getKey());
                }
                continue;
            }
            if (v == null || v.isBlank() || v.contains("+")) {
                stale.add(e.getKey());
            }
        }
        for (String key : stale) {
            selectionController.remove(key);
            com.mclauncher.AuditLog.write("loader", "drop stale selection " + key);
        }
    }

    private void refreshSelection() {
        sanitizeSelection();
        for (LoaderOption opt : LOADERS) {
            Label tip = tipLabels.get(opt.id());
            if (tip == null) {
                continue;
            }
            String v = selectionController.selections().get(opt.id());
            if (v != null && !v.isBlank()) {
                tip.setText("已选: " + v);
                continue;
            }
            // 卡片只表达"本次是否要装"，不显示磁盘安装状态：
            // 否则已装过的 Fabric 会一直显示"已安装"，看起来像仍被选中
            tip.setText("不安装");
        }
        boolean hasSelection = !selectionController.isEmpty();
        startDownloadBtn.setVisible(hasSelection);
        startDownloadBtn.setManaged(hasSelection);
    }

    /** 从 versions/ 里找当前 MC 版本已安装的加载器版本（找不到返回 null） */
    private String installedLoaderVersion(String loaderId) {
        String mc = mcVersion == null ? null : mcVersion.getId();
        if (mc == null) {
            return null;
        }
        Path versions = Path.of(config.getGameDir()).toAbsolutePath().resolve("versions");
        if (!java.nio.file.Files.isDirectory(versions)) {
            return null;
        }
        String lower = loaderId.toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        try (var stream = java.nio.file.Files.list(versions)) {
            for (Path dir : stream.toList()) {
                String name = dir.getFileName().toString();
                String lname = name.toLowerCase(java.util.Locale.ROOT);
                if (!lname.endsWith("-" + mc.toLowerCase(java.util.Locale.ROOT))) {
                    continue;
                }
                if ("fabric".equals(lower) && lname.startsWith("fabric-loader-")) {
                    return name.replace("fabric-loader-", "")
                            .replace("-" + mc, "");
                }
                if ("quilt".equals(lower) && lname.startsWith("quilt-loader-")) {
                    return name.replace("quilt-loader-", "").replace("-" + mc, "");
                }
                if ("forge".equals(lower) && lname.contains("-forge-")) {
                    return name.substring(name.lastIndexOf("-forge-") + 7);
                }
                if ("neoforge".equals(lower) && lname.contains("-neoforge-")) {
                    return name.substring(name.lastIndexOf("-neoforge-") + 10);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 收集购物车全部已选加载器及版本，弹出确认后执行批量下载（沿用 installVersion 纯净版流程） */
    private void startDownloadAll() {
        if (instanceNameField.getText() == null || instanceNameField.getText().isBlank()) {
            log.appendLine("请先填写实例名称");
            instanceNameField.requestFocus();
            return;
        }
        Map<String, String> sel = selectionController.selections();
        if (sel.isEmpty()) {
            return;
        }
        StringBuilder detail = new StringBuilder();
        int count = 0;
        for (LoaderOption opt : LOADERS) {
            String v = sel.get(opt.id());
            if (v != null) {
                detail.append("· ").append(opt.displayName()).append(" ").append(v).append('\n');
                count++;
            }
        }
        final int loaderCount = count;
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        for (LoaderOption opt : LOADERS) {
            String ver = sel.get(opt.id());
            if (ver != null) {
                rows.add(new String[]{opt.displayName(), ver});
            }
        }
        CrashDialog.show(this, "安装加载器", "Minecraft " + mcVersion.getId(), rows,
                null, "#2F6BFF", "开始下载", () -> {
                    log.appendLine("开始安装 " + loaderCount + " 个加载器（Minecraft "
                            + mcVersion.getId() + "）");
                    com.mclauncher.AuditLog.write("loader", "dialog confirm");
                    startInstallNow();
                });
    }

    /** 若购物车里选了 Forge，则用 HMCL 元数据取最新构建并运行官方安装器 */
    private void installForgeIfSelected() {
        String forgeSelection = selectionController.selections().get("Forge");
        boolean forgeSelected = forgeSelection != null && !forgeSelection.isBlank();
        com.mclauncher.AuditLog.write("forge", "selection=" + forgeSelection
                + " all=" + selectionController.selections());
        if (!forgeSelected) {
            return;
        }
        final String mc = mcVersion.getId();
        // 在清空选择之前先捕获用户选中的版本，否则异步任务读到的是空选择
        final String wantedVersion = forgeSelection;
        com.mclauncher.download.DownloadCenter.start("安装 Forge（Minecraft " + mc + "）",
                "准备安装…", task -> {
            try {
                installForgeBlocking(mc, task, wantedVersion);
            } catch (Exception ex) {
                com.mclauncher.AuditLog.write("forge", "task failed: " + ex);
                throw new RuntimeException(ex.getMessage(), ex);
            }
        });
        if (true) {
            return;
        }
        Thread worker = new Thread(() -> {
            try {
                var builds = com.mclauncher.download.MetadataApi.forgeBuilds(mc);
                com.mclauncher.AuditLog.write("forge", "mc=" + mc + " builds=" + builds.size());
                if (builds.isEmpty()) {
                    Platform.runLater(() -> log.appendLine(
                            "MC " + mc + " 没有可用的 Forge 版本"));
                    return;
                }
                var build = builds.get(0);
                com.mclauncher.AuditLog.write("forge", "picked " + build.version());
                Platform.runLater(() -> log.appendLine(
                        "开始安装 Forge " + build.version() + "（MC " + mc + "）"));
                java.nio.file.Path gameDir = java.nio.file.Path.of(config.getGameDir())
                        .toAbsolutePath();
                java.nio.file.Path javaPath = java.nio.file.Path.of(
                        com.mclauncher.version.LoaderInstaller.pickJavaForMc(gameDir, mc),
                        "bin", "java.exe");
                com.mclauncher.core.Task forgeTask = new com.mclauncher.core.Task(
                        "Forge " + build.version(), 2);
                // 优先用 HMCL 式安装（解析 install_profile + 跑 processors），
                // 它不依赖 maven.minecraftforge.net 的 CLI 下载；失败再退回官方安装器。
                final String[] installedRef = new String[1];
                try {
                    java.nio.file.Path installer =
                            com.mclauncher.download.ForgeInstaller.downloadInstaller(build,
                                    line -> Platform.runLater(() -> log.appendLine(line)));
                    var res = com.mclauncher.version.ForgeProfileInstaller.install(gameDir, installer,
                            (msg, pct) -> Platform.runLater(() -> log.appendLine(msg)));
                    installedRef[0] = res.versionId();
                    com.mclauncher.AuditLog.write("forge", "profile install ok " + installedRef[0]);
                    final String doneId = installedRef[0];
                    Platform.runLater(() -> log.appendLine("Forge 安装完成：" + doneId));
                } catch (Exception profileEx) {
                    com.mclauncher.AuditLog.write("forge",
                            "profile install failed: " + profileEx);
                    Platform.runLater(() -> log.appendLine(
                            "HMCL 式安装失败，改用官方安装器：" + profileEx.getMessage()));
                    com.mclauncher.download.ForgeInstaller.install(javaPath, gameDir, build,
                            forgeTask, line -> {
                                String prefix = "[" + forgeTask.percent() + "%] ";
                                Platform.runLater(() -> log.appendLine(prefix + line));
                            });
                }
                // HMCL 的做法：装完加载器后把"当前实例"切到新生成的版本，否则用户看到的
                // 仍是原版（26.3），会以为加载器没装上。
                String installedId = installedRef[0] != null
                        ? installedRef[0] : findForgeVersionDir(gameDir, mc);
                String forgeName = instanceNameField.getText() == null
                        ? "" : instanceNameField.getText().trim();
                if (!forgeName.isBlank() && installedId != null
                        && !forgeName.equals(installedId)
                        && !java.nio.file.Files.exists(gameDir.resolve("versions").resolve(forgeName))) {
                    var forgeResult = new com.mclauncher.version.LoaderInstaller.Result(
                            "forge", installedId,
                            gameDir.resolve("versions").resolve(installedId));
                    try {
                        com.mclauncher.version.LoaderInstaller.bindToInstance(
                                gameDir, forgeName, forgeResult);
                        installedId = forgeName;
                    } catch (Exception ignored) {
                    }
                }
                final String forgeInstalled = installedId;
                Platform.runLater(() -> {
                    if (forgeInstalled != null) {
                        config.setLastVersion(forgeInstalled);
                        new com.mclauncher.config.ConfigManager().save(config);
                        log.appendLine("Forge 安装完成，已切换到实例：" + forgeInstalled);
                    } else {
                        log.appendLine("Forge 安装完成，版本目录已生成");
                    }
                    onInstalled.run();
                });
            } catch (Exception ex) {
                com.mclauncher.AuditLog.write("forge", "install failed: " + ex);
                Platform.runLater(() -> log.appendLine(
                        "Forge 安装失败：" + ex.getMessage()));
            }
        }, "forge-install");
        worker.setDaemon(true);
        worker.start();
    }

    /** 找到刚装好的 Forge 版本目录（<mc>-forge-<版本>） */
    private static String findForgeVersionDir(java.nio.file.Path gameDir, String mc) {
        java.nio.file.Path versions = gameDir.resolve("versions");
        if (!java.nio.file.Files.isDirectory(versions)) {
            return null;
        }
        String best = null;
        long newest = Long.MIN_VALUE;
        try (var stream = java.nio.file.Files.list(versions)) {
            for (java.nio.file.Path dir : stream.toList()) {
                String name = dir.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                if (!name.contains("-forge-")) {
                    continue;
                }
                if (!java.nio.file.Files.isRegularFile(
                        dir.resolve(dir.getFileName().toString() + ".json"))) {
                    continue;
                }
                long t = java.nio.file.Files.getLastModifiedTime(dir).toMillis();
                if (t > newest) {
                    newest = t;
                    best = dir.getFileName().toString();
                }
            }
        } catch (Exception ignored) {
        }
        return best;
    }

    /**
     * 点「开始下载」后的真正动作：
     * 原版已存在就直接装加载器；不存在才先下载原版，装完再继续装加载器。
     * （之前无论是否已有原版都重新走一遍下载，看起来像"点了没反应"）
     */
    private void startInstallNow() {
        java.nio.file.Path gameDir = java.nio.file.Path.of(config.getGameDir()).toAbsolutePath();
        String mc = mcVersion.getId();
        boolean vanillaReady = java.nio.file.Files.isRegularFile(
                gameDir.resolve("versions").resolve(mc).resolve(mc + ".json"));
        if (vanillaReady) {
            log.appendLine("原版 " + mc + " 已存在，直接安装加载器");
            installForgeIfSelected();
            // 其它加载器（Fabric/NeoForge…）走各自的安装流程
            installOtherLoadersIfSelected();
            selectionController.clear();
            onInstalled.run();
        } else {
            startBatchDownload();
        }
    }

    /** 阻塞式安装 Forge：进度写入下载中心任务，异常向上抛出让任务变红 */
    private void installForgeBlocking(String mc, com.mclauncher.download.DownloadCenter.TaskItem task,
                                      String wantedVersion) throws Exception {
        var builds = com.mclauncher.download.MetadataApi.forgeBuilds(mc);
        com.mclauncher.AuditLog.write("forge", "mc=" + mc + " builds=" + builds.size());
        if (builds.isEmpty()) {
            throw new java.io.IOException("MC " + mc + " 没有可用的 Forge 版本");
        }
        // 最新构建有时在镜像上被限速/未缓存，按新→旧挑第一个能下载的
        // 以用户在卡片上选的版本为准；选不到再用最新构建
        String wanted = wantedVersion;
        var build = builds.get(0);
        if (wanted != null && !wanted.isBlank()) {
            for (var b : builds) {
                if (b.version().equals(wanted.trim())) {
                    build = b;
                    break;
                }
            }
        }
        task.setSubtitle("下载 Forge 安装器 " + build.version());
        java.nio.file.Path gameDir = java.nio.file.Path.of(config.getGameDir()).toAbsolutePath();
        java.nio.file.Path installer = null;
        Exception lastDownloadError = null;
        java.util.List<com.mclauncher.download.MetadataApi.ForgeBuild> ordered =
                new java.util.ArrayList<>();
        ordered.add(build);
        for (var b : builds) {
            if (!b.version().equals(build.version())) {
                ordered.add(b);
            }
        }
        for (int i = 0; i < Math.min(4, ordered.size()); i++) {
            var candidateBuild = ordered.get(i);
            try {
                task.setSubtitle("下载 Forge 安装器 " + candidateBuild.version());
                installer = com.mclauncher.download.ForgeInstaller.downloadInstaller(
                        candidateBuild, line -> com.mclauncher.AuditLog.write("forge-dl", line));
                build = candidateBuild;
                break;
            } catch (Exception ex) {
                lastDownloadError = ex;
                com.mclauncher.AuditLog.write("forge",
                        "build " + candidateBuild.version() + " 下载失败：" + ex.getMessage());
            }
        }
        if (installer == null) {
            throw new java.io.IOException("Forge 安装器下载失败（已尝试 " + Math.min(4, builds.size())
                    + " 个构建）", lastDownloadError);
        }
        task.setSubtitle("安装 Forge " + build.version() + "…");
        String installed;
        try {
            var res = com.mclauncher.version.ForgeProfileInstaller.install(gameDir, installer,
                    (msg, pct) -> task.setSubtitle(msg));
            installed = res.versionId();
        } catch (Exception profileEx) {
            com.mclauncher.AuditLog.write("forge", "profile failed: " + profileEx);
            java.nio.file.Path javaPath = java.nio.file.Path.of(
                    com.mclauncher.version.LoaderInstaller.pickJavaForMc(gameDir, mc),
                    "bin", "java.exe");
            com.mclauncher.download.ForgeInstaller.install(javaPath, gameDir, build, null,
                    line -> com.mclauncher.AuditLog.write("forge-cli", line));
            installed = findForgeVersionDir(gameDir, mc);
        }
        if (installed == null) {
            throw new java.io.IOException("安装完成但没找到 Forge 版本目录");
        }
        final String doneId = installed;
        com.mclauncher.AuditLog.write("forge", "installed " + doneId);
        javafx.application.Platform.runLater(() -> {
            config.setLastVersion(doneId);
            new com.mclauncher.config.ConfigManager().save(config);
            log.appendLine("Forge 安装完成，已切换到实例：" + doneId);
            onInstalled.run();
        });
    }

    /** 安装除 Forge 外的加载器（Fabric / NeoForge / Quilt 等） */
    /**
     * 安装非 Forge 的加载器，然后**在安装完成后**再把 Fabric API 放进该实例的 mods。
     * 之前两者并行：Fabric API 先写入，加载器实例还没建好 → 落到了原版目录，
     * 界面自然“看不到 Fabric API”。
     */
    private void installOtherLoadersIfSelected() {
        java.util.Map<String, String> sel = new java.util.HashMap<>(selectionController.selections());
        sel.remove("Forge");
        com.mclauncher.AuditLog.write("loader", "installOthers=" + sel);
        if (sel.isEmpty()) {
            return;
        }
        final String mc = mcVersion.getId();
        final String customName = instanceNameField.getText() == null
                ? "" : instanceNameField.getText().trim();
        if (customName.isBlank()) {
            log.appendLine("请先填写实例名称");
            return;
        }
        final String fabricApiVersion = sel.remove("Fabric API");

        if (!sel.isEmpty()) {
            for (var entry : sel.entrySet()) {
                final String loaderName = entry.getKey();
                final String loaderVersion = entry.getValue();
                com.mclauncher.download.DownloadCenter.start(
                        "安装 " + loaderName + "（Minecraft " + mc + "）", "准备安装…", task -> {
                    try {
                        com.mclauncher.AuditLog.write("loader",
                                loaderName + " install start version=" + loaderVersion);
                        var result = com.mclauncher.version.LoaderInstaller.install(
                                config.getGameDir(), mc,
                                loaderName.toLowerCase(java.util.Locale.ROOT), loaderVersion,
                                (msg, pct) -> task.setSubtitle(msg));
                        com.mclauncher.AuditLog.write("loader", loaderName + " ok " + result);
                        String finalId = result.versionId();
                        if (!customName.isBlank() && !customName.equals(finalId)) {
                            var gameDir2 = java.nio.file.Path.of(config.getGameDir()).toAbsolutePath();
                            java.nio.file.Path targetDir = gameDir2.resolve("versions")
                                    .resolve(customName);
                            if (!java.nio.file.Files.exists(targetDir)) {
                                com.mclauncher.version.LoaderInstaller.bindToInstance(
                                        gameDir2, customName, result);
                                finalId = customName;
                            }
                        }
                        final String installedId = finalId;
                        javafx.application.Platform.runLater(() -> {
                            config.setLastVersion(installedId);
                            new com.mclauncher.config.ConfigManager().save(config);
                            onInstalled.run();
                        });
                        if (fabricApiVersion != null && "Fabric".equals(loaderName)) {
                            java.nio.file.Path apiDir = java.nio.file.Path.of(config.getGameDir())
                                    .toAbsolutePath().resolve("versions").resolve(installedId);
                            if (!java.nio.file.Files.isDirectory(apiDir)) {
                                apiDir = result.versionDir();
                            }
                            installFabricApiInto(apiDir, mc, task);
                        }
                    } catch (Exception ex) {
                        com.mclauncher.AuditLog.write("loader", loaderName + " failed: " + ex);
                        throw new RuntimeException(loaderName + " 安装失败：" + ex.getMessage(), ex);
                    }
                });
            }
        } else if (fabricApiVersion != null) {
            // 只选了 Fabric API：找现成的 Fabric 实例放进去
            com.mclauncher.download.DownloadCenter.start(
                    "安装 Fabric API（Minecraft " + mc + "）", "准备安装…", task -> {
                try {
                    var base = java.nio.file.Path.of(config.getGameDir()).toAbsolutePath();
                    java.nio.file.Path target = null;
                    String selected = config.getLastVersion();
                    if (selected != null && !selected.isBlank()) {
                        java.nio.file.Path selDir = base.resolve("versions").resolve(selected);
                        java.nio.file.Path json = selDir.resolve(selected + ".json");
                        try {
                            if (java.nio.file.Files.isRegularFile(json)
                                    && java.nio.file.Files.readString(json)
                                            .contains("fabric-loader")) {
                                target = selDir;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    try (var stream = java.nio.file.Files.list(base.resolve("versions"))) {
                        for (var d : stream.toList()) {
                            String name = d.getFileName().toString().toLowerCase(
                                    java.util.Locale.ROOT);
                            if (name.startsWith("fabric-loader-") && name.endsWith("-" + mc)) {
                                target = d;
                            }
                        }
                    } catch (Exception ignored) {
                    }
                    if (target == null) {
                        throw new java.io.IOException("没有可用的 Fabric 实例，请先安装 Fabric");
                    }
                    installFabricApiInto(target, mc, task);
                } catch (Exception ex) {
                    com.mclauncher.AuditLog.write("mod", "fabric-api failed: " + ex);
                    throw new RuntimeException("Fabric API 安装失败：" + ex.getMessage(), ex);
                }
            });
        }
    }

    /** 把 Fabric API 下到指定实例的 mods/，并在完成后刷新列表 */
    private void installFabricApiInto(java.nio.file.Path instanceDir, String mc,
                                      com.mclauncher.download.DownloadCenter.TaskItem task)
            throws Exception {
        var file = com.mclauncher.download.ModrinthApi.latestReleaseFileFor("fabric-api", mc, "fabric");
        if (file == null) {
            throw new java.io.IOException("Modrinth 上没有适配 " + mc + " 的 Fabric API");
        }
        java.nio.file.Path mods = instanceDir.resolve("mods");
        java.nio.file.Files.createDirectories(mods);
        task.setSubtitle("下载 " + file.filename());
        com.mclauncher.download.DownloadCenter.download(file.url(), mods.resolve(file.filename()),
                task, com.mclauncher.download.ModrinthApi.USER_AGENT);
        com.mclauncher.AuditLog.write("mod", "fabric-api ok " + file.filename() + " -> " + mods
                + " existsNow=" + java.nio.file.Files.exists(mods.resolve(file.filename())));
        javafx.application.Platform.runLater(onInstalled);
    }

    /** 确认后真正开始批量下载 */
    private void startBatchDownload() {
        if (instanceNameField.getText() == null || instanceNameField.getText().isBlank()) {
            com.mclauncher.AuditLog.write("ui", "instance name required");
            log.appendLine("请先填写实例名称");
            instanceNameField.requestFocus();
            return;
        }
        // 走全局下载中心：注册成任务 → 自动跳转到下载页显示进度与取消按钮
        DownloadCenter.TaskItem task = DownloadCenter.start(
                "Minecraft " + mcVersion.getId(),
                "准备安装…",
                t -> downloadManager.installVersion(mcVersion.getId(),
                        Path.of(config.getGameDir()),
                        (msg, pct) -> {
                            t.setSubtitle(msg);
                            if (pct >= 0) {
                                t.setProgress(pct);
                            }
                        }));
        task.stateProperty().addListener((obs, old, now) -> {
            if (now == DownloadCenter.State.DONE) {
                Platform.runLater(() -> {
                    log.appendLine("Minecraft " + mcVersion.getId() + " 安装完成");
                    // 先按"购物车里选了什么"安装加载器，再清空选择；
                    // 之前先 clear() 导致 installForgeIfSelected 读到的选择已为空，Forge 永远不会装。
                    installForgeIfSelected();
                    // 原版是刚下载的：Fabric/NeoForge 等也要在这一步装，
                    // 否则用户选了 Fabric 却只得到原版（历史 bug）
                    installOtherLoadersIfSelected();
                    selectionController.clear();
                    onInstalled.run();
                });
            } else if (now == DownloadCenter.State.FAILED) {
                Platform.runLater(() -> log.appendLine("批量下载失败：" + task.subtitleProperty().get()));
            }
        });
    }
}