package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.DownloadManager;
import com.mclauncher.version.VersionComparator;
import com.mclauncher.version.VersionInfo;
import com.mclauncher.version.VersionManager;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Text;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * 下载中心页（重构版，仿 HMCL 排版，浅色高级主题）：
 * 顶部 6 大分类入口（游戏 / 整合包 / 模组 / 资源包 / 光影 / 世界），
 * 默认进入「游戏」板块（原版版本列表：镜像源 / 线程数 / 正式版-快照-全部筛选 / 搜索定位）；
 * 「整合包」板块为本地实例列表 + 在线搜索占位；
 * 「模组 / 资源包 / 光影 / 世界」复用 {@link ModResourcePage} 资源搜索模板（Modrinth 源）。
 */
public class DownloadPage extends VBox {

    private final LauncherConfig config;
    private final DownloadManager downloadManager;
    private final VersionManager versionManager;
    private final LogConsole log;
    private final Runnable onInstalled;
    private final Consumer<VersionInfo> openLoaderSelect;

    // ---- 游戏板块（原下载页逻辑保留） ----
    private final ComboBox<DownloadManager.Mirror> mirrorBox = new ComboBox<>();
    private final ComboBox<Integer> threadBox = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final Button searchBtn = new Button();
    private final Label progressLabel = new Label();
    private final Button releaseFilter = new Button("正式版");
    private final Button snapshotFilter = new Button("快照");
    private final Button allFilter = new Button("全部");
    private final VBox versionList = new VBox();
    private final ScrollPane versionScroll = new ScrollPane(versionList);

    // ---- 分类 Tab ----
    private final List<Button> catTabs = new ArrayList<>();
    private final StackPane content = new StackPane();
    private Button activeTab;
    private final javafx.scene.layout.Pane tabOverlay = new javafx.scene.layout.Pane();
    private final javafx.scene.layout.Region tabUnderline = new javafx.scene.layout.Region();
    private StackPane tabStack;
    private double tabBaseline = 0;

    // ---- 各板块 ----
    private final VBox gameView = new VBox();
    private ModResourcePage packPage;
    private ModResourcePage modPage;
    private ModResourcePage resPage;
    private ModResourcePage shaderPage;
    private ModResourcePage datapackPage;

    private enum FilterMode { RELEASE, SNAPSHOT, ALL }

    private List<VersionInfo> allVersions = new ArrayList<>();
    private final List<HBox> cards = new ArrayList<>();
    private FilterMode filterMode = FilterMode.RELEASE;

    private final ModResourcePage.OpenVersions openModVersions;

    public DownloadPage(LauncherConfig config, DownloadManager downloadManager,
                        VersionManager versionManager, LogConsole log, Runnable onInstalled,
                        Consumer<VersionInfo> openLoaderSelect,
                        ModResourcePage.OpenVersions openModVersions) {
        this.openModVersions = openModVersions;
        this.config = config;
        this.downloadManager = downloadManager;
        this.versionManager = versionManager;
        this.log = log;
        this.onInstalled = onInstalled;
        this.openLoaderSelect = openLoaderSelect;
        getStyleClass().add("page");
        // 减少动效开关：关闭后所有动效时长归零直接终态
        CardAnimator.setReducedMotion(config.isReduceMotion());
        buildUi();
        // 默认进入「游戏」板块：自动拉取远程版本
        selectTab(catTabs.get(0));
        loadRemoteVersions();
    }

    /** 从实例详情跳转过来时显示的返回按钮 */
    private final Button backToInstance = new Button();
    private Runnable onBackToInstance;

    /** 由实例详情跳转进入：显示「返回实例」入口 */
    public void setBackToInstance(String instanceName, Runnable onBack) {
        this.onBackToInstance = onBack;
        backToInstance.setText("← " + (instanceName == null || instanceName.isBlank()
                ? "返回实例" : instanceName));
        backToInstance.setVisible(true);
        backToInstance.setManaged(true);
    }

    /** 供外部在目标实例变化时收起「返回实例」 */
    public void hideBackToInstance() {
        clearBackToInstance();
    }

    private void clearBackToInstance() {
        onBackToInstance = null;
        backToInstance.setVisible(false);
        backToInstance.setManaged(false);
    }

    private void buildUi() {
        Text title = new Text("下载");
        title.getStyleClass().add("page-title");

        backToInstance.getStyleClass().add("dl-back-instance");
        backToInstance.setVisible(false);
        backToInstance.setManaged(false);
        backToInstance.setOnAction(e -> {
            Runnable back = onBackToInstance;
            clearBackToInstance();
            if (back != null) {
                back.run();
            }
        });
        HBox titleRow = new HBox(12, title, backToInstance);
        titleRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        // ---- 顶部 6 分类入口 ----
        String[] labels = {"游戏", "整合包", "模组", "资源包", "光影", "数据包"};
        HBox tabRow = new HBox(8);
        tabRow.setAlignment(Pos.CENTER_LEFT);
        for (String label : labels) {
            Button tab = new Button(label);
            tab.getStyleClass().add("cat-tab");
            tab.setOnAction(e -> switchTab(tab));
            catTabs.add(tab);
            tabRow.getChildren().add(tab);
        }
        catTabs.get(0).getStyleClass().add("active");
        tabUnderline.getStyleClass().add("cat-underline");
        tabUnderline.setManaged(false);
        tabUnderline.setMouseTransparent(true);
        tabUnderline.setPrefHeight(2);
        tabUnderline.setPrefWidth(40);
        // unmanaged 节点不会被父容器布局，宽度变化必须自己 resize
        tabUnderline.prefWidthProperty().addListener((o, a, b) ->
                tabUnderline.resize(b.doubleValue(), 2));
        tabUnderline.resize(40, 2);
        tabOverlay.getChildren().add(tabUnderline);
        tabOverlay.setPickOnBounds(false);
        tabOverlay.prefWidthProperty().bind(tabRow.widthProperty());
        tabOverlay.prefHeightProperty().bind(tabRow.heightProperty());
        tabStack = new StackPane(tabRow, tabOverlay);
        tabStack.setAlignment(Pos.CENTER_LEFT);
        Platform.runLater(() -> moveUnderline(catTabs.get(0), false));

        // ---- 游戏板块 ----
        buildGameView();
        // ---- 整合包板块：在线搜索（Modrinth modpack），与模组/资源包共用同一套列表 ----
        packPage = new ModResourcePage(config, ModResourcePage.Category.PACK, this::scanInstances,
                config.getLastVersion() == null ? "" : config.getLastVersion(), openModVersions);

        // ---- 资源类板块（共用模板，各自保留搜索状态） ----
        List<String> instances = scanInstances();
        String current = config.getLastVersion() == null ? "" : config.getLastVersion();
        modPage = new ModResourcePage(config, ModResourcePage.Category.MOD, this::scanInstances, current, openModVersions);
        resPage = new ModResourcePage(config, ModResourcePage.Category.RESOURCE, this::scanInstances, current, openModVersions);
        shaderPage = new ModResourcePage(config, ModResourcePage.Category.SHADER, this::scanInstances, current, openModVersions);
        datapackPage = new ModResourcePage(config, ModResourcePage.Category.DATAPACK, this::scanInstances, current, openModVersions);
        // 目标实例一旦被切换，"返回实例"入口就失效，立即收起
        for (ModResourcePage page : new ModResourcePage[]{packPage, modPage, resPage,
                shaderPage, datapackPage}) {
            if (page != null) {
                page.setOnTargetInstanceChanged(this::clearBackToInstance);
            }
        }

        content.getChildren().addAll(gameView, packPage, modPage, resPage, shaderPage, datapackPage);
        // 内容左右滑：跟手 + 按距离/速度吸附，松手带轻微回弹
        final double[] dragStart = {0, 0};
        final double[] lastX = {0};
        final long[] lastT = {0};
        final boolean[] dragging = {false};
        content.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> {
            dragStart[0] = e.getScreenX();
            dragStart[1] = e.getScreenY();
            lastX[0] = e.getScreenX();
            lastT[0] = System.currentTimeMillis();
            dragging[0] = false;
        });
        content.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, e -> {
            double dx = e.getScreenX() - dragStart[0];
            double dy = e.getScreenY() - dragStart[1];
            if (!dragging[0] && Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy) * 1.5) {
                dragging[0] = true;
            }
            if (!dragging[0] || activeTab == null) {
                return;
            }
            int idx = catTabs.indexOf(activeTab);
            if ((idx == 0 && dx > 0) || (idx == catTabs.size() - 1 && dx < 0)) {
                dx *= 0.25;
            }
            javafx.scene.Node page = content.getChildren().get(idx);
            page.setTranslateX(Math.max(-90, Math.min(90, dx)));
            page.setOpacity(1 - Math.min(0.3, Math.abs(dx) / 360));
            lastX[0] = e.getScreenX();
            lastT[0] = System.currentTimeMillis();
            e.consume();
        });
        content.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_RELEASED, e -> {
            if (!dragging[0] || activeTab == null) {
                return;
            }
            dragging[0] = false;
            int idx = catTabs.indexOf(activeTab);
            javafx.scene.Node page = content.getChildren().get(idx);
            double dx = page.getTranslateX();
            long now = System.currentTimeMillis();
            double velocity = (e.getScreenX() - lastX[0]) / Math.max(1, now - lastT[0]);
            boolean fling = Math.abs(velocity) > 0.55;
            boolean pass = Math.abs(dx) > 60 || (fling && Math.signum(velocity) == Math.signum(dx));
            int step = dx < 0 ? 1 : -1;
            int target = pass ? idx + step : idx;
            if (target >= 0 && target < catTabs.size() && target != idx) {
                selectTab(catTabs.get(target));
            } else {
                javafx.animation.Timeline back = new javafx.animation.Timeline(
                        new javafx.animation.KeyFrame(javafx.util.Duration.millis(120),
                                new javafx.animation.KeyValue(page.translateXProperty(), -dx * 0.08,
                                        javafx.animation.Interpolator.EASE_OUT)),
                        new javafx.animation.KeyFrame(javafx.util.Duration.millis(260),
                                new javafx.animation.KeyValue(page.translateXProperty(), 0,
                                        javafx.animation.Interpolator.EASE_BOTH),
                                new javafx.animation.KeyValue(page.opacityProperty(), 1)));
                back.play();
            }
            e.consume();
        });
        content.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(content, Priority.ALWAYS);

        getChildren().addAll(titleRow, tabStack, content);
        setSpacing(12);
        setPadding(new Insets(20));
    }

    /** 显示某个板块：沿切换方向轻推淡入（仅内容区，不影响整页） */
    private void showOnlyWithSlide(VBox target, int dir) {
        showOnly(target);
        if (target == null || CardAnimator.isReducedMotion()) {
            return;
        }
        for (javafx.scene.Node n : content.getChildren()) {
            if (n != target) {
                n.setTranslateX(0);
                n.setOpacity(1);
            }
        }
        target.setTranslateX(dir * 18);
        target.setOpacity(0.8);
        javafx.animation.Timeline t = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(170),
                        new javafx.animation.KeyValue(target.translateXProperty(), -dir * 2.0,
                                javafx.animation.Interpolator.EASE_OUT),
                        new javafx.animation.KeyValue(target.opacityProperty(), 1,
                                javafx.animation.Interpolator.EASE_OUT)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(280),
                        new javafx.animation.KeyValue(target.translateXProperty(), 0,
                                javafx.animation.Interpolator.EASE_BOTH)));
        t.setOnFinished(e -> target.setTranslateX(0));
        t.play();
    }

    /** 下划线跟随选中标签，切换时先拉宽再收尾 */
    private void moveUnderline(Button tab, boolean animated) {
        if (tab == null) {
            return;
        }
        Platform.runLater(() -> {
            javafx.geometry.Bounds b = tab.localToScene(tab.getBoundsInLocal());
            javafx.geometry.Bounds o = tabOverlay.localToScene(tabOverlay.getBoundsInLocal());
            if (o.getWidth() <= 0 || b.getWidth() <= 0) {
                Platform.runLater(() -> moveUnderline(tab, animated));
                return;
            }
            double x = b.getMinX() - o.getMinX();
            double w = b.getWidth();
            tabUnderline.setLayoutY(Math.max(0, o.getHeight() - 3));
            if (!animated) {
                tabUnderline.setLayoutX(x);
                tabUnderline.setPrefWidth(w);
                return;
            }
            double sx = tabUnderline.getLayoutX();
            double sw = tabUnderline.getPrefWidth();
            javafx.animation.Timeline t = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.ZERO,
                            new javafx.animation.KeyValue(tabUnderline.layoutXProperty(), sx),
                            new javafx.animation.KeyValue(tabUnderline.prefWidthProperty(), sw)),
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(150),
                            new javafx.animation.KeyValue(tabUnderline.layoutXProperty(),
                                    sx + (x - sx) * 0.72, javafx.animation.Interpolator.EASE_OUT),
                            new javafx.animation.KeyValue(tabUnderline.prefWidthProperty(),
                                    Math.max(sw, w) + 12, javafx.animation.Interpolator.EASE_OUT)),
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(260),
                            new javafx.animation.KeyValue(tabUnderline.layoutXProperty(), x,
                                    javafx.animation.Interpolator.EASE_BOTH),
                            new javafx.animation.KeyValue(tabUnderline.prefWidthProperty(), w,
                                    javafx.animation.Interpolator.EASE_BOTH)));
            t.play();
        });
    }

    /** 切换分类 Tab（选中态高亮 + 内容切换） */
    private void switchTab(Button tab) {
        if (tab == activeTab) {
            return;
        }
        selectTab(tab);
    }

    /** 切到「下载」页时调用：所有资源页的「下载到实例」对齐当前选中实例 */
    public void syncTargetInstances() {
        for (ModResourcePage page : new ModResourcePage[]{
                packPage, modPage, resPage, shaderPage, datapackPage}) {
            if (page != null) {
                page.syncTargetInstance();
            }
        }
    }

    /** 跳到指定分类，并把「下载到实例」切到给定实例（从实例详情页跳转用） */
    public void openCategory(ModResourcePage.Category category, String instanceId) {
        int index = switch (category) {
            case PACK -> 1;
            case MOD -> 2;
            case RESOURCE -> 3;
            case SHADER -> 4;
            case DATAPACK -> 5;
        };
        ModResourcePage page = switch (category) {
            case PACK -> packPage;
            case MOD -> modPage;
            case RESOURCE -> resPage;
            case SHADER -> shaderPage;
            case DATAPACK -> datapackPage;
        };
        page.selectInstance(instanceId);
        selectTab(catTabs.get(index));
    }

    private void selectTab(Button tab) {
        int dir = 0;
        if (activeTab != null) {
            dir = Integer.compare(catTabs.indexOf(tab), catTabs.indexOf(activeTab));
        }
        for (Button b : catTabs) {
            b.getStyleClass().remove("active");
        }
        tab.getStyleClass().add("active");
        if (activeTab != null) {
            activeTab.setOpacity(0.55);
            javafx.animation.Timeline back = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(200),
                            new javafx.animation.KeyValue(activeTab.opacityProperty(), 1,
                                    javafx.animation.Interpolator.EASE_BOTH)));
            back.play();
        }
        tab.setOpacity(0.55);
        javafx.animation.Timeline fadeIn = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(240),
                        new javafx.animation.KeyValue(tab.opacityProperty(), 1,
                                javafx.animation.Interpolator.EASE_BOTH)));
        fadeIn.play();
        activeTab = tab;
        moveUnderline(tab, true);
        switch (tab.getText()) {
            case "游戏" -> {
                showOnlyWithSlide(gameView, dir);
                // 自愈：从别的页签切回来发现列表是空的，重新拉一次（会先显示占位行）
                if (versionList.getChildren().isEmpty()) {
                    if (!cachedRemote.isEmpty()) {
                        allVersions = new ArrayList<>(cachedRemote);
                        applyFilter();
                    } else {
                        loadRemoteVersions();
                    }
                }
            }
            case "整合包" -> {
                showOnlyWithSlide(packPage, dir);
                packPage.refreshOnShow();
            }
            case "模组" -> {
                showOnlyWithSlide(modPage, dir);
                modPage.refreshOnShow();
            }
            case "资源包" -> {
                showOnlyWithSlide(resPage, dir);
                resPage.refreshOnShow();
            }
            case "光影" -> {
                showOnlyWithSlide(shaderPage, dir);
                shaderPage.refreshOnShow();
            }
            case "数据包" -> {
                showOnlyWithSlide(datapackPage, dir);
                datapackPage.refreshOnShow();
            }
            default -> showOnlyWithSlide(gameView, dir);
        }
    }

    private void showOnly(VBox target) {
        for (var child : content.getChildren()) {
            boolean visible = child == target;
            child.setVisible(visible);
            child.setManaged(visible);
        }
        // 切换分类时内容做一次轻微上浮淡入，避免白框硬切
        Animator.slideUp(target, 10, 200, Animator.Easing.EASE_IN_OUT);
    }

    // ==================== 游戏板块（原下载页逻辑） ====================

    private void buildGameView() {
        // 镜像源
        mirrorBox.getItems().addAll(DownloadManager.Mirror.values());
        mirrorBox.setValue(DownloadManager.Mirror.BMCLAPI);
        mirrorBox.setCellFactory(c -> new ListCell<>() {
            @Override
            protected void updateItem(DownloadManager.Mirror item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item.label());
            }
        });
        mirrorBox.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(DownloadManager.Mirror item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item.label());
            }
        });
        Label mirrorLabel = new Label("镜像源");
        mirrorLabel.getStyleClass().add("field-label");

        // 线程数
        threadBox.getItems().addAll(4, 8, 16);
        threadBox.setValue(16);
        threadBox.setValue(Math.max(16, config.getDownloadThreads()));
        Label threadLabel = new Label("线程数");
        threadLabel.getStyleClass().add("field-label");

        HBox mirrorRow = new HBox(8, mirrorLabel, mirrorBox, threadLabel, threadBox);
        mirrorRow.setAlignment(Pos.CENTER_LEFT);
        mirrorRow.getStyleClass().add("panel-card");
        StackPane mirrorWrapper = UiUtils.wrapWithShadow(mirrorRow, 16);

        // 筛选按钮行：正式版 / 快照 / 全部（默认正式版）
        releaseFilter.getStyleClass().addAll("filter-btn", "active");
        snapshotFilter.getStyleClass().add("filter-btn");
        allFilter.getStyleClass().add("filter-btn");
        releaseFilter.setOnAction(e -> setFilter(FilterMode.RELEASE));
        snapshotFilter.setOnAction(e -> setFilter(FilterMode.SNAPSHOT));
        allFilter.setOnAction(e -> setFilter(FilterMode.ALL));
        HBox filterRow = new HBox(8, releaseFilter, snapshotFilter, allFilter);
        filterRow.setAlignment(Pos.CENTER_LEFT);

        // 搜索定位：挪进筛选行、靠右，与「全部」同一水平线，不再单独占一张卡
        searchField.getStyleClass().add("dl-search");
        searchField.setPromptText("输入版本号定位");
        searchField.setPrefWidth(230);
        searchField.setOnAction(e -> searchLocate());
        searchBtn.getStyleClass().add("btn-secondary");
        searchBtn.setPrefSize(32, 32);
        SVGPath magnifier = new SVGPath();
        magnifier.setContent("M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 "
                + "16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16 "
                + "c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5z"
                + "m-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 "
                + "11.99 14 9.5 14z");
        magnifier.getStyleClass().add("dl-magnifier");
        searchBtn.setGraphic(magnifier);
        searchBtn.setOnAction(e -> searchLocate());

        Region filterSpacer = new Region();
        HBox.setHgrow(filterSpacer, Priority.ALWAYS);
        filterRow.getChildren().addAll(filterSpacer, searchField, searchBtn);

        // 版本列表小卡片（行距 8 由 .dl-card 背景 insets 收缩实现，spacing 归 0）
        versionList.setSpacing(8);
        versionList.setPadding(new Insets(6));
        versionScroll.setFitToWidth(true);
        versionScroll.getStyleClass().addAll("panel-card");
        SmoothScroll.install(versionScroll);
        StackPane listWrapper = UiUtils.wrapWithShadow(versionScroll, 16);
        VBox.setVgrow(listWrapper, Priority.ALWAYS);

        gameView.setSpacing(10);
        gameView.getChildren().addAll(filterRow, listWrapper);
        gameView.setPadding(new Insets(0));

        progressLabel.getStyleClass().add("hint");
    }

    private void setFilter(FilterMode mode) {
        filterMode = mode;
        releaseFilter.getStyleClass().remove("active");
        snapshotFilter.getStyleClass().remove("active");
        allFilter.getStyleClass().remove("active");
        switch (mode) {
            case RELEASE -> releaseFilter.getStyleClass().add("active");
            case SNAPSHOT -> snapshotFilter.getStyleClass().add("active");
            case ALL -> allFilter.getStyleClass().add("active");
        }
        applyFilter();
    }

    /** 拉取远程版本清单（后台线程），按最新在上最老在下排序 */
    /** 上一次成功获取的远程版本清单：失败时先顶上，避免整页空白 */
    private static List<VersionInfo> cachedRemote = new ArrayList<>();

    private void loadRemoteVersions() {
        downloadManager.configure(mirrorBox.getValue(), threadBox.getValue());
        progressLabel.setText("正在获取远程版本清单...");
        // 先给出占位，任何时刻都不会出现"纯空白列表"
        if (allVersions.isEmpty() && cachedRemote.isEmpty()) {
            showPlaceholder("正在获取版本清单…", null);
        } else if (allVersions.isEmpty()) {
            allVersions = new ArrayList<>(cachedRemote);
            applyFilter();
        }
        new Thread(() -> {
            try {
                List<VersionInfo> versions = versionManager.fetchRemote();
                versions.sort(Comparator.comparing(
                        VersionInfo::getId, VersionComparator.INSTANCE).reversed());
                Platform.runLater(() -> {
                    allVersions = new ArrayList<>(versions);
                    cachedRemote = new ArrayList<>(versions);
                    progressLabel.setText("共获取 " + versions.size() + " 个远程版本");
                    applyFilter();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    log.appendLine("获取远程版本失败: " + ex.getMessage()
                            + "（可切换 BMCLAPI 镜像重试）");
                    progressLabel.setText("获取失败，请检查网络或切换镜像源");
                    if (!cachedRemote.isEmpty()) {
                        allVersions = new ArrayList<>(cachedRemote);
                        applyFilter();
                    } else {
                        showLoadError();
                    }
                });
            }
        }, "remote-refresh").start();
    }

    /** 列表占位行：loading 时无按钮，失败时带重试 */
    private void showPlaceholder(String text, Runnable retry) {
        versionList.getChildren().clear();
        cards.clear();
        javafx.scene.control.Label tip = new javafx.scene.control.Label(text);
        tip.getStyleClass().add("hint");
        javafx.scene.layout.HBox row = new javafx.scene.layout.HBox(12, tip);
        if (retry != null) {
            javafx.scene.control.Button button = new javafx.scene.control.Button("重试");
            button.getStyleClass().add("detail-action");
            button.setOnAction(e -> retry.run());
            row.getChildren().add(button);
        }
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(18, 20, 18, 20));
        row.getStyleClass().add("dl-card");
        versionList.getChildren().add(row);
    }

    /** 列表为空时的兜底：给出提示与重试按钮，而不是一片空白 */
    private void showLoadError() {
        showPlaceholder("没能获取版本列表，可能是网络问题", this::loadRemoteVersions);
    }

    /** 筛选变化代数：用于丢弃过期的分批渲染任务 */
    private int filterGeneration;

    /** 按类型筛选，重建版本列表（分批渲染，避免几百张卡片一次性构建卡死） */
    private void applyFilter() {
        if (allVersions.isEmpty()) {
            return;
        }
        final int generation = ++filterGeneration;
        List<VersionInfo> shown = allVersions.stream()
                .filter(this::matchFilter)
                .toList();
        versionList.getChildren().clear();
        cards.clear();
        progressLabel.setText("显示 " + shown.size() + " / " + allVersions.size() + " 个版本");
        fillCards(shown, 0, generation);
    }

    /** 切换筛选：只做一次很轻的淡入（无缩放过冲），避免突兀 */
    private void popListOnce() {
        if (com.mclauncher.ui.CardAnimator.isReducedMotion()) {
            versionList.setOpacity(1);
            return;
        }
        versionList.setOpacity(0);
        javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(260),
                        new javafx.animation.KeyValue(versionList.opacityProperty(), 1,
                                Motion.EASE_OUT)));
        timeline.play();
    }

    /** 每批 20 张卡片，构建完让出一帧，保证点击/滚动不被长任务卡住 */
    private void fillCards(List<VersionInfo> shown, int from, int generation) {
        if (generation != filterGeneration) {
            return;   // 用户又切了筛选，丢弃这一批
        }
        int to = Math.min(shown.size(), from + 8);
        java.util.List<javafx.scene.Node> batch = new java.util.ArrayList<>();
        for (int i = from; i < to; i++) {
            HBox card = buildCard(shown.get(i));
            if (!com.mclauncher.ui.CardAnimator.isReducedMotion()) {
                card.setOpacity(0);
                card.setTranslateY(9);
            }
            cards.add(card);
            versionList.getChildren().add(card);
            batch.add(card);
        }

        // 全部卡片构建完后统一播放一次入场，避免每批各自从 0 开始错峰导致"整块闪出"
        if (to >= shown.size()) {
            CardAnimator.playStaggered(new java.util.ArrayList<>(cards));
        }
        if (to < shown.size()) {
            // 用 1ms 定时器而不是 runLater：给输入/滚动留出真正的一帧
            javafx.animation.PauseTransition next = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(1));
            next.setOnFinished(ev -> fillCards(shown, to, generation));
            next.play();
        }
    }

    private boolean matchFilter(VersionInfo v) {
        return switch (filterMode) {
            case RELEASE -> isRelease(v);
            case SNAPSHOT -> isSnapshot(v);
            case ALL -> true;
        };
    }

    private boolean isRelease(VersionInfo v) {
        String t = v.getType();
        if ("release".equals(t)) {
            return true;
        }
        return "latest".equals(t)
                && v.getId().toLowerCase(Locale.ROOT).contains("latest-release");
    }

    private boolean isSnapshot(VersionInfo v) {
        String t = v.getType();
        String id = v.getId().toLowerCase(Locale.ROOT);
        if ("snapshot".equals(t)) {
            return true;
        }
        if ("latest".equals(t)) {
            return id.contains("latest-snapshot");
        }
        return id.contains("pre") || id.contains("rc") || id.contains("snapshot");
    }

    private String typeLabel(VersionInfo v) {
        return switch (v.getType()) {
            case "release" -> "正式版";
            case "snapshot" -> "快照";
            case "latest" -> v.getId().contains("latest-release") ? "最新正式版" : "最新快照";
            default -> v.getType();
        };
    }

    private static javafx.scene.image.Image VERSION_THUMB;

    /** 版本卡左侧缩略图（Minecraft 泥土方块 logo） */
    private static javafx.scene.image.Image versionThumb() {
        if (VERSION_THUMB == null) {
            var url = DownloadPage.class.getResource("/images/version-thumb.png");
            if (url != null) {
                VERSION_THUMB = new javafx.scene.image.Image(url.toExternalForm(),
                        80, 80, true, true);
            }
        }
        return VERSION_THUMB;
    }

    /** 版本小卡片：左侧缩略图 + 名称/类型，右侧箭头 */
    private HBox buildCard(VersionInfo v) {
        HBox card = new HBox(10);
        card.getStyleClass().add("dl-card");
        card.setUserData(v.getId());

        VBox info = new VBox(3);
        Label name = new Label(InstanceLabels.title(
                java.nio.file.Paths.get(config.getGameDir()), v.getId()));
        name.getStyleClass().add("dl-name");
        Label type = new Label(typeLabel(v));
        type.getStyleClass().add("dl-type");
        info.getChildren().addAll(name, type);
        HBox.setHgrow(info, Priority.ALWAYS);

        SVGPath chevron = new SVGPath();
        chevron.setContent("M 1.5 2 L 7.5 9 L 1.5 16");
        chevron.getStyleClass().add("card-chevron");
        Button arrow = new Button();
        arrow.setGraphic(chevron);
        arrow.getStyleClass().add("dl-arrow");
        arrow.setOnAction(e -> openLoaderSelect.accept(v));

        card.setCursor(javafx.scene.Cursor.HAND);
        // 双击整行进详情：自己算两次按下的间隔，
        // 不依赖原生 clickCount（高 DPI / 合成事件下并不可靠）
        card.setOnMousePressed(e -> {
            long now = System.currentTimeMillis();
            Object last = card.getProperties().get("lastClick");
            long prev = last instanceof Long l ? l : 0L;
            if (now - prev < 450) {
                card.getProperties().remove("lastClick");
                openLoaderSelect.accept(v);
            } else {
                card.getProperties().put("lastClick", now);
            }
        });

        javafx.scene.image.Image thumb = versionThumb();
        javafx.scene.Node cover;
        if (thumb != null) {
            javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(thumb);
            view.setFitWidth(40);
            view.setFitHeight(40);
            view.setPreserveRatio(true);
            javafx.scene.shape.Rectangle clip =
                    new javafx.scene.shape.Rectangle(40, 40);
            clip.setArcWidth(20);
            clip.setArcHeight(20);
            view.setClip(clip);
            cover = view;
        } else {
            cover = new Label("");
        }
        card.getChildren().addAll(cover, info, arrow);
        return card;
    }

    /** 放大镜搜索：滚动定位 + 闪烁高亮 */
    private void searchLocate() {
        String q = searchField.getText().trim();
        if (q.isEmpty() || cards.isEmpty()) {
            progressLabel.setText("请输入版本号后点击放大镜定位");
            return;
        }
        String lower = q.toLowerCase(Locale.ROOT);
        int target = -1;
        for (int i = 0; i < cards.size(); i++) {
            String id = ((String) cards.get(i).getUserData()).toLowerCase(Locale.ROOT);
            if (id.equals(lower)) {
                target = i;
                break;
            }
        }
        if (target < 0) {
            for (int i = 0; i < cards.size(); i++) {
                String id = ((String) cards.get(i).getUserData()).toLowerCase(Locale.ROOT);
                if (id.contains(lower)) {
                    target = i;
                    break;
                }
            }
        }
        if (target < 0) {
            progressLabel.setText("未找到匹配版本：" + q);
            return;
        }
        double max = Math.max(1, cards.size() - 1);
        versionScroll.setVvalue(target / max);
        flashCard(cards.get(target));
        progressLabel.setText("已定位：" + q);
    }

    /** 卡片闪烁高亮（10 次交替后复位） */
    private void flashCard(HBox card) {
        final int[] count = {0};
        Timeline tl = new Timeline(new KeyFrame(Duration.millis(280), e -> {
            boolean on = count[0] % 2 == 0;
            if (on) {
                card.getStyleClass().add("search-flash");
            } else {
                card.getStyleClass().remove("search-flash");
            }
            count[0]++;
            if (count[0] >= 10) {
                card.getStyleClass().remove("search-flash");
            }
        }));
        tl.setCycleCount(10);
        tl.play();
    }

    // ==================== 工具方法 ====================

    /** 扫描 gameDir/versions 下已安装实例 ID（按名称排序） */
    private List<String> scanInstances() {
        Path versionsDir = Paths.get(config.getGameDir()).toAbsolutePath()
                .resolve("versions");
        if (!Files.isDirectory(versionsDir)) {
            return new ArrayList<>();
        }
        try (Stream<Path> stream = Files.list(versionsDir)) {
            List<Path> dirs = stream.filter(Files::isDirectory)
                    .filter(p -> Files.isRegularFile(p.resolve(p.getFileName() + ".json")))
                    .toList();
            // 被别的实例继承的底包不单独作为下载目标：
            // 否则 Fabric 26.3 和它的底包 26.3 会同时出现，看起来像重复实例
            java.util.Set<String> referenced = new java.util.HashSet<>();
            for (Path dir : dirs) {
                try {
                    String id = dir.getFileName().toString();
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(dir.resolve(id + ".json"))).getAsJsonObject();
                    if (root.has("inheritsFrom")) {
                        referenced.add(root.get("inheritsFrom").getAsString());
                    }
                } catch (Exception ignored) {
                }
            }
            return dirs.stream()
                    .map(p -> p.getFileName().toString())
                    .filter(id -> !referenced.contains(id))
                    .sorted(String::compareTo)
                    .toList();
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    private long dirSize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            return stream.filter(Files::isRegularFile)
                    .mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            return 0L;
                        }
                    }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    private long lastModified(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try {
            Path json = dir.resolve(dir.getFileName().toString() + ".json");
            return Files.getLastModifiedTime(
                    Files.isRegularFile(json) ? json : dir).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private String formatSize(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) {
            return String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024));
        }
        if (bytes >= 1024L * 1024) {
            return String.format("%.1f MB", bytes / (1024.0 * 1024));
        }
        return String.format("%.0f KB", bytes / 1024.0);
    }

    private String formatTime(long millis) {
        if (millis <= 0) {
            return "未知";
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        return sdf.format(new java.util.Date(millis));
    }
}
