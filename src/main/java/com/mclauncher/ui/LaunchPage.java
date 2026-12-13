package com.mclauncher.ui;

import com.mclauncher.version.LoaderDetector;

import com.mclauncher.mod.ModConflictDetector;

import com.mclauncher.crash.CrashLogExporter;

import com.mclauncher.crash.CrashAnalyzer;

import com.mclauncher.auth.AuthResult;
import com.mclauncher.auth.AuthService;
import com.mclauncher.config.AccountManager;
import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.core.LauncherEngine;
import com.mclauncher.version.VersionInfo;
import com.mclauncher.version.VersionManager;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.text.Text;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 启动页：单一版本卡片（上次游玩版本）+ 三操作（绿色启动 / 红色停止 / 三条杠菜单）。
 * 全部版本在「实例管理」页管理；日志控制台已从启动页移除（下载页等处仍保留）。
 */
public class LaunchPage extends VBox {

    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final VersionManager versionManager;
    private final LauncherEngine engine;
    private final AccountManager accountManager;
    private final AuthService authService;
    private final LogConsole log;
    /** 打开版本详情回调（MainView 注入，push 到 PageStack） */
    private final Consumer<VersionInfo> onOpenDetail;
    /** 打开实例详情并定位分区：0 模组 / 1 资源包 / 2 地图 / 3 数据包 */
    private final java.util.function.BiConsumer<VersionInfo, Integer> onOpenInstanceSection;

    private VersionInfo currentVersion;
    /** 可切换实例列表（滚轮切换用） */
    private List<VersionInfo> allVersions = List.of();
    private int versionIndex = 0;
    /** 自动补齐前置后跳过一次性弹窗，避免"补完还弹"的死循环 */
    private boolean skipDependencyCheck;
    private double scrollAccum = 0;
    private long lastSwitchAt = 0;
    private final javafx.animation.PauseTransition scrollReset =
            new javafx.animation.PauseTransition(javafx.util.Duration.millis(180));
    private final HBox launchCard = new HBox();
    private final StackPane carouselHost = new StackPane();
    private final HBox carouselCard = new HBox();
    private final HBox carouselIcon = new HBox();
    private final Label carouselName = new Label();
    private final VBox carouselText = new VBox();
    private final HBox carouselTags = new HBox();
    private final StackPane cardIcon = new StackPane();
    private final Label cardIdLabel = new Label();
    private final Label cardMetaLabel = new Label();
    private final Button startBtn = new Button("▶");
    // ---- 愚人节：分裂躲藏模式 ----
    private boolean aprilDodge;
    private int dodgeCount;
    private javafx.scene.layout.Pane dodgeLayer;
    private final java.util.List<Button> dodgeClones = new java.util.ArrayList<>();
    private static final int MAX_DODGE_CLONES = 10;
    private StackPane surrenderBtn;
    private StackPane pageHost;
    private com.mclauncher.ui.MiningOverlay mining;
    private final Button stopBtn = new Button("⏸");
    private final Button menuBtn = new Button("☰");
    /** 仅本次启动生效的临时覆盖（不写盘） */
    private volatile TempLaunchDialog.Options tempLaunchOptions;
    private final Label statusLabel = new Label();
    private final Label tipLabel = new Label();
    // 右侧状态栏：实例信息 + 快捷操作 + 最近日志
    /** 右栏时钟与运行时长：时/分/秒各自定宽，避免数字宽度变化导致抖动 */
    private final Label clockText = new Label("--:--:--");
    private final Label clockH = new Label("--");
    private final Label clockM = new Label("--");
    private final Label clockS = new Label("--");
    private final Label clockSub = new Label("本地时间");
    private final Label uptimeLabel = new Label("0 分");
    /** 实例切换按钮的下拉箭头（展开时旋转 180°） */
    private javafx.scene.shape.SVGPath switchCaret;
    private javafx.scene.transform.Rotate caretRotate;
    private javafx.scene.layout.StackPane instanceOverlay;
    private final Circle heartDot = new Circle(4);
    private final java.time.Instant startedAt = java.time.Instant.now();

    public LaunchPage(LauncherConfig config, ConfigManager configManager,
                      VersionManager versionManager,
                      LauncherEngine engine, AccountManager accountManager,
                      AuthService authService, LogConsole log,
                      Consumer<VersionInfo> onOpenDetail,
                      java.util.function.BiConsumer<VersionInfo, Integer> onOpenInstanceSection) {
        StatusAutoHide.install(statusLabel);
        this.config = config;
        this.configManager = configManager;
        this.versionManager = versionManager;
        this.engine = engine;
        this.accountManager = accountManager;
        this.authService = authService;
        this.log = log;
        this.onOpenDetail = onOpenDetail;
        this.onOpenInstanceSection = onOpenInstanceSection;
        // 游戏异常退出 → 崩溃弹窗（导出崩溃日志 / 取消）
        this.engine.setCrashHandler((code, analysis, tail) -> showCrashDialog(code, analysis, tail));

        getStyleClass().add("page");
        buildUi();
        // 隐藏自检开关：-Dacl.selftest.launch=true 时自动点击一次「启动」，用于端到端验证
        if (Boolean.getBoolean("acl.selftest.launch")) {
            Platform.runLater(() -> {
                refreshVersions();
                Platform.runLater(this::startGame);
            });
        }
        // 时钟每秒刷新；离开场景后自动停，避免常驻空转
        javafx.animation.Timeline tick = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.seconds(1), e -> {
                    var scene = getScene();
                    if (scene == null || scene.getWindow() == null
                            || !scene.getWindow().isShowing()) {
                        return;   // 窗口隐藏时不再每秒唤醒 UI 线程
                    }
                    if (scene.getWindow() instanceof javafx.stage.Stage st && st.isIconified()) {
                        return;
                    }
                    updateClock();
                    updateUptime();
                }));
        tick.setCycleCount(javafx.animation.Animation.INDEFINITE);
        tick.play();
        // 只给纯数字的时钟用等宽字体；「0 分」这类中英混排保持正常字体
        applyTabularFont(clockText);
        updateClock();
        updateUptime();
    }

    /** 愚人节：场上出现多个「开玩！」按钮，只有一个是真身；点到假的会再分裂一个 */
    private void enableAprilFoolsDodge() {
        aprilDodge = true;
        dodgeCount = 0;
        dodgeClones.clear();
        startBtn.setVisible(false);
        startBtn.setManaged(false);

        dodgeLayer = new javafx.scene.layout.Pane();
        dodgeLayer.setPickOnBounds(false);
        dodgeLayer.setManaged(false);
        if (pageHost != null) {
            dodgeLayer.prefWidthProperty().bind(pageHost.widthProperty());
            dodgeLayer.prefHeightProperty().bind(pageHost.heightProperty());
            pageHost.getChildren().add(dodgeLayer);
            StackPane.setAlignment(dodgeLayer, Pos.TOP_LEFT);
            // 覆盖在所有 UI 上方：viewOrder 越小越靠前，并置顶
            dodgeLayer.setViewOrder(-10);
            dodgeLayer.toFront();
        } else {
            dodgeLayer.prefWidthProperty().bind(widthProperty());
            dodgeLayer.prefHeightProperty().bind(heightProperty());
            getChildren().add(dodgeLayer);
        }

        // 初始就摆 3 个：其中只有 1 个是真身，另外 2 个点错会继续分裂
        spawnDodgeClone(true);
        spawnDodgeClone(false);
        spawnDodgeClone(false);

        // 鼠标靠近任何一个按钮就把它弹走（场景可能尚未建立，等 scene 可用后再挂）
        sceneProperty().addListener((obs, oldScene, scene) -> attachDodgeTracker(scene));
        attachDodgeTracker(getScene());
    }

    private void spawnDodgeClone(boolean real) {
        Button clone = new Button("开玩！");
        clone.getStyleClass().addAll(startBtn.getStyleClass());
        clone.setPrefSize(96, 38);
        clone.setMinSize(96, 38);
        clone.setMaxSize(96, 38);
        clone.setOpacity(real ? 1 : 0.98);
        clone.setUserData(real);

        placeRandomly(clone);
        clone.setOnMouseEntered(e -> {
            if (aprilDodge) {
                placeRandomly(clone);
            }
        });
        clone.setOnMouseClicked(e -> {
            e.consume();
            if (Boolean.TRUE.equals(clone.getUserData())) {
                endAprilDodge();
                startGame();
                return;
            }
            // 点到假按钮：分裂一个（最多 10 个）
            clone.setOpacity(0.55);
            if (dodgeClones.size() < MAX_DODGE_CLONES) {
                spawnDodgeClone(false);
            }
        });

        dodgeClones.add(clone);
        dodgeLayer.getChildren().add(clone);
        clone.setViewOrder(-10);
        clone.toFront();
    }

    /** 给场景挂鼠标追踪：靠近任一克隆按钮就让它弹走 */
    private void attachDodgeTracker(javafx.scene.Scene scene) {
        if (scene == null || Boolean.TRUE.equals(scene.getProperties().get("acl.dodgeTracker"))) {
            return;
        }
        scene.getProperties().put("acl.dodgeTracker", Boolean.TRUE);
        scene.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_MOVED, e -> {
            if (!aprilDodge) {
                return;
            }
            for (Button clone : new java.util.ArrayList<>(dodgeClones)) {
                javafx.geometry.Bounds b = clone.localToScene(clone.getBoundsInLocal());
                if (b == null) {
                    continue;
                }
                double cx = b.getMinX() + b.getWidth() / 2;
                double cy = b.getMinY() + b.getHeight() / 2;
                if (Math.hypot(e.getSceneX() - cx, e.getSceneY() - cy) < 90
                        && Math.random() < 0.7) {
                    placeRandomly(clone);
                }
            }
        });
    }

    /** 在窗口安全区内随机摆放：平滑滑动 + 轻微挤压回弹，不再瞬移 */
    private void placeRandomly(Button node) {
        double w = Math.max(600, getWidth());
        double h = Math.max(400, getHeight());
        double bw = 96;
        double bh = 38;
        double minX = 150;                        // 避开左侧导航
        double maxX = Math.max(minX + 20, w - 40 - bw);
        double minY = 96;                         // 避开标题栏
        double maxY = Math.max(minY + 20, h - 120 - bh);

        double targetX = minX + Math.random() * (maxX - minX);
        double targetY = minY + Math.random() * (maxY - minY);

        double curX = node.getLayoutX() + node.getTranslateX();
        double curY = node.getLayoutY() + node.getTranslateY();
        double fromX = curX;
        double fromY = curY;
        // 首次出现直接就位，之后才做动画
        boolean first = node.getProperties().get("placed") == null;
        node.getProperties().put("placed", Boolean.TRUE);

        node.setLayoutX(0);
        node.setLayoutY(0);
        node.setTranslateX(fromX);
        node.setTranslateY(fromY);

        if (first) {
            node.setTranslateX(targetX);
            node.setTranslateY(targetY);
            return;
        }

        javafx.animation.Interpolator ease =
                javafx.animation.Interpolator.SPLINE(0.16, 0.86, 0.22, 1);
        javafx.animation.Timeline slide = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(180),
                        new javafx.animation.KeyValue(node.translateXProperty(), targetX, ease),
                        new javafx.animation.KeyValue(node.translateYProperty(), targetY, ease)));
        // 跑动时挤一下，到位后弹回
        javafx.animation.Timeline squash = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(70),
                        new javafx.animation.KeyValue(node.scaleXProperty(), 0.92, ease),
                        new javafx.animation.KeyValue(node.scaleYProperty(), 0.92, ease)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(200),
                        new javafx.animation.KeyValue(node.scaleXProperty(), 1, ease),
                        new javafx.animation.KeyValue(node.scaleYProperty(), 1, ease)));
        slide.play();
        squash.play();
    }

    /** 结束逃跑：恢复真按钮，清掉所有克隆 */
    private void endAprilDodge() {
        aprilDodge = false;
        startBtn.setVisible(true);
        startBtn.setManaged(true);
        startBtn.setTranslateX(0);
        startBtn.setTranslateY(0);
        startBtn.setScaleX(1);
        startBtn.setScaleY(1);
        if (dodgeLayer != null) {
            if (pageHost != null) {
                pageHost.getChildren().remove(dodgeLayer);
            }
            getChildren().remove(dodgeLayer);
            dodgeLayer = null;
        }
        dodgeClones.clear();
        if (surrenderBtn != null) {
            surrenderBtn.setVisible(false);
            surrenderBtn.setManaged(false);
        }
    }

    /** 右下角白旗：投降后按钮不再逃跑 */
    private void buildSurrenderFlag() {
        if (!com.mclauncher.ui.AprilFools.active(config) || surrenderBtn != null) {
            return;
        }
        javafx.scene.shape.SVGPath flag = new javafx.scene.shape.SVGPath();
        flag.setContent("M 4 2 L 4 18 M 4 3 L 14 3 L 14 10 L 4 10 Z");
        flag.getStyleClass().add("flag-icon");
        Label tip = new Label("投降");
        tip.setStyle("-fx-font-size: 11px; -fx-text-fill: #9A948A;");
        VBox box = new VBox(2, flag, tip);
        box.setAlignment(Pos.CENTER);
        StackPane btn = new StackPane(box);
        btn.getStyleClass().add("surrender-btn");
        // 关键：StackPane 默认会被撑满父容器，必须锁死尺寸
        btn.setMinSize(64, 72);
        btn.setPrefSize(64, 72);
        btn.setMaxSize(64, 72);
        btn.setOnMouseClicked(e -> {
            endAprilDodge();
            statusLabel.setText("你投降了，启动按钮不再逃跑");
        });
        surrenderBtn = btn;
        surrenderBtn.managedProperty().bind(surrenderBtn.visibleProperty());
    }

    /** 愚人节：按钮轻微抖动一下（可重复触发，不干扰点击） */
    private void shake(javafx.scene.Node node) {
        javafx.animation.Timeline t = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.ZERO,
                        new javafx.animation.KeyValue(node.translateXProperty(), 0)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(70),
                        new javafx.animation.KeyValue(node.translateXProperty(), -3,
                                Motion.EASE_OUT)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(140),
                        new javafx.animation.KeyValue(node.translateXProperty(), 3,
                                Motion.EASE_OUT)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(210),
                        new javafx.animation.KeyValue(node.translateXProperty(), -2,
                                Motion.EASE_OUT)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(280),
                        new javafx.animation.KeyValue(node.translateXProperty(), 0,
                                Motion.EASE_OUT)));
        t.play();
    }

    private void buildUi() {
        Text title = new Text("启动");
        title.getStyleClass().add("page-title");
        HBox titleRow = new HBox(10, title);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        if (com.mclauncher.ui.AprilFools.active(config)) {
            Label badge = new Label("今日限定");
            badge.getStyleClass().add("april-badge");
            titleRow.getChildren().add(badge);
        }

        // 单卡轮播：一次只显示一个实例，滚轮上下切换，尺寸保持原卡片高度
        carouselName.getStyleClass().add("version-row-name");
        carouselTags.getStyleClass().add("version-tags");
        carouselTags.setSpacing(6);
        carouselText.getChildren().setAll(carouselName, carouselTags);
        carouselText.setSpacing(7);
        carouselText.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(carouselText, Priority.ALWAYS);

        carouselCard.getStyleClass().addAll("version-row", "version-carousel-card");
        carouselCard.setAlignment(Pos.CENTER_LEFT);
        carouselCard.setSpacing(12);

        carouselCard.setMaxWidth(Double.MAX_VALUE);
        carouselHost.getChildren().setAll(carouselCard);
        carouselHost.getStyleClass().add("version-carousel");
        carouselHost.setAlignment(Pos.CENTER_LEFT);
        carouselHost.setMinHeight(110);
        carouselHost.setPrefHeight(110);
        carouselHost.setMaxHeight(110);

        startBtn.getStyleClass().add("btn-start");
        startBtn.setText("");
        startBtn.setGraphic(LucideIcons.node(LucideIcons.PLAY, 18));
        if (com.mclauncher.ui.AprilFools.active(config)) {
            startBtn.setText("开玩！");
            enableAprilFoolsDodge();
        }
        startBtn.setOnAction(e -> startGame());
        stopBtn.getStyleClass().add("btn-stop");
        stopBtn.setText("");
        stopBtn.setGraphic(LucideIcons.node(LucideIcons.PAUSE, 16));
        stopBtn.setDisable(true);
        stopBtn.setOnAction(e -> stopGame());
        menuBtn.getStyleClass().add("btn-menu");
        menuBtn.setText("");
        menuBtn.setGraphic(LucideIcons.node(LucideIcons.MENU, 16));
        menuBtn.setOnAction(e -> showMenu());

        // 三条杠后面的倒三角：点开实例切换列表
        Button switchBtn = new Button();
        switchBtn.getStyleClass().add("inst-switch-btn");
        switchCaret = new javafx.scene.shape.SVGPath();
        switchCaret.setContent("M 5 7 L 10 13 L 15 7");
        switchCaret.getStyleClass().add("inst-switch-caret");
        caretRotate = new javafx.scene.transform.Rotate(0, 10, 10);
        switchCaret.getTransforms().add(caretRotate);
        switchBtn.setGraphic(switchCaret);
        switchBtn.setTooltip(new javafx.scene.control.Tooltip("切换实例"));
        switchBtn.setOnAction(e -> showInstanceSwitcher(switchBtn));
        HBox actions = new HBox(8, startBtn, stopBtn, menuBtn, switchBtn);
        actions.setAlignment(Pos.CENTER_RIGHT);

        // 按钮放进卡片内部右侧，卡片随主列宽度铺满
        carouselCard.getChildren().setAll(carouselIcon, carouselText, actions);
        HBox.setHgrow(carouselHost, Priority.ALWAYS);

        statusLabel.getStyleClass().add("hint");

        VBox main = new VBox(12, carouselHost, statusLabel);
        main.setAlignment(Pos.TOP_LEFT);
        HBox.setHgrow(main, Priority.ALWAYS);

        // ---- 右侧状态栏：时钟 / 运行时长 ----
        VBox rail = new VBox(12, railClockCard(), railUptimeCard());
        rail.setMinWidth(300);
        rail.setPrefWidth(300);
        rail.setMaxWidth(300);
        rail.setAlignment(Pos.TOP_LEFT);

        HBox shell = new HBox(40, main, rail);
        shell.setAlignment(Pos.TOP_LEFT);
        VBox page = new VBox(16, titleRow, shell);
        page.setAlignment(Pos.TOP_LEFT);
        mining = new com.mclauncher.ui.MiningOverlay(
                java.nio.file.Paths.get(config.getGameDir()).toAbsolutePath());
        this.pageHost = new StackPane(page, mining);
        StackPane pageHost = this.pageHost;
        buildSurrenderFlag();
        if (surrenderBtn != null) {
            pageHost.getChildren().add(surrenderBtn);
            StackPane.setAlignment(surrenderBtn, Pos.BOTTOM_RIGHT);
            StackPane.setMargin(surrenderBtn,
                    new Insets(0, 22, 22, 0));
        }
        pageHost.setAlignment(Pos.TOP_LEFT);
        StackPane.setAlignment(page, Pos.TOP_LEFT);
        VBox.setVgrow(pageHost, Priority.ALWAYS);
        getChildren().add(pageHost);
        mining.setOnCancel(() -> {
            engine.stopGame();
            mining.cancel();
            startBtn.setDisable(false);
            stopBtn.setDisable(true);
            statusLabel.setText("已取消启动");
        });
        // 滚轮切换实例：仅在鼠标悬停于版本卡片区域时生效
        carouselHost.addEventHandler(javafx.scene.input.ScrollEvent.SCROLL,
                this::handleWheelScroll);
        // 启动页同样支持拖入整合包
        ModpackDropZone.install(this, Paths.get(config.getGameDir()).toAbsolutePath(),
                f -> refreshVersions());
        setSpacing(0);
        setPadding(new Insets(24, 26, 24, 28));
    }

    /** 把某个实例写进轮播卡（含图标与标签） */
    private void fillCarousel(VersionInfo v) {
        Path versionsDir = Paths.get(config.getGameDir()).toAbsolutePath().resolve("versions");
        carouselIcon.setMinSize(44, 44);
        carouselIcon.setPrefSize(44, 44);
        carouselIcon.setMaxSize(44, 44);
        carouselIcon.getChildren().setAll(
                InstanceIcons.create(versionsDir.resolve(v.getId()), v.getId(), 44));
        carouselName.setText(InstanceLabels.title(Paths.get(config.getGameDir()), v.getId()));
        String loader = LoaderDetector.detect(versionsDir.resolve(v.getId()), v.getId());
        carouselTags.getChildren().setAll(tag(LoaderDetector.displayName(loader), "tag-loader"));
        String mc = com.mclauncher.version.LoaderInstaller
                .resolveMinecraftVersion(Paths.get(config.getGameDir()), v.getId());
        if (!mc.isBlank()) {
            carouselTags.getChildren().add(tag(mc, "tag-mc"));
        }
    }

    private Label tag(String text, String styleClass) {
        Label l = new Label(text);
        l.getStyleClass().addAll("tag", styleClass);
        return l;
    }

    /** 选中实例（不带动画，首次渲染用） */
    private void selectVersion(VersionInfo v) {
        currentVersion = v;
        versionIndex = Math.max(0, allVersions.indexOf(v));
        fillCarousel(v);
        startBtn.setDisable(engine.isRunning());
        stopBtn.setDisable(!engine.isRunning());
        statusLabel.setText("");
        config.setLastVersion(v.getId());
        configManager.save(config);
        refreshRail();
    }


    /** 右栏第一张：时钟（左图标 / 右时间，24 小时制精确到秒） */
    private VBox railClockCard() {
        Label title = new Label("时间");
        title.getStyleClass().add("rail-title");

        javafx.scene.shape.SVGPath clock = new javafx.scene.shape.SVGPath();
        clock.setContent("M 8 1 A 7 7 0 1 0 8 15 A 7 7 0 1 0 8 1 Z M 8 4 L 8 8 L 11 10");
        clock.getStyleClass().add("rail-clock-icon");

        clockText.getStyleClass().add("rail-clock");
        HBox timeRow = new HBox(clockText);
        timeRow.setAlignment(Pos.CENTER_LEFT);
        clockSub.getStyleClass().add("rail-key");

        VBox right = new VBox(2, timeRow, clockSub);
        right.setAlignment(Pos.CENTER_LEFT);
        HBox row = new HBox(12, clock, right);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(right, Priority.ALWAYS);

        VBox card = new VBox(10, title, row);
        card.getStyleClass().addAll("panel-card", "rail-card");
        return card;
    }

    /** 右栏第二张：启动器运行时长（左呼吸灯仪表盘 / 右时长，只显示时分） */
    private VBox railUptimeCard() {
        Label title = new Label("运行时长");
        title.getStyleClass().add("rail-title");

        // 呼吸灯：琥珀圆点 + 外环，2s 一呼一吸（减少动效时不闪）
        Circle halo = new Circle(11, javafx.scene.paint.Color.rgb(0, 0, 0, 0.06));
        heartDot.getStyleClass().add("accent-fill");
        StackPane dial = new StackPane(halo, heartDot);
        dial.setMinSize(24, 24);
        dial.setPrefSize(24, 24);
        dial.setMaxSize(24, 24);

        if (!CardAnimator.isReducedMotion()) {
            javafx.animation.Timeline pulse = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.ZERO,
                            new javafx.animation.KeyValue(halo.opacityProperty(), 0.10),
                            new javafx.animation.KeyValue(halo.scaleXProperty(), 0.85),
                            new javafx.animation.KeyValue(halo.scaleYProperty(), 0.85)),
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(1600),
                            new javafx.animation.KeyValue(halo.opacityProperty(), 0.30),
                            new javafx.animation.KeyValue(halo.scaleXProperty(), 1.15),
                            new javafx.animation.KeyValue(halo.scaleYProperty(), 1.15)));
            pulse.setAutoReverse(true);
            pulse.setCycleCount(javafx.animation.Animation.INDEFINITE);
            pulse.play();
            // 页面不可见时停掉呼吸灯，避免后台持续出帧
            visibleProperty().addListener((o, was, now) -> {
                if (now) {
                    pulse.play();
                } else {
                    pulse.pause();
                }
            });
        }

        uptimeLabel.getStyleClass().add("rail-uptime");
        Label sub = new Label("本次启动");
        sub.getStyleClass().add("rail-key");
        VBox right = new VBox(2, uptimeLabel, sub);
        right.setAlignment(Pos.CENTER_LEFT);

        HBox row = new HBox(12, dial, right);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(right, Priority.ALWAYS);

        VBox card = new VBox(10, title, row);
        card.getStyleClass().addAll("panel-card", "rail-card");
        return card;
    }

    /** 刷新右栏（版本切换 / 启动器状态变化时调用） */
    private void refreshRail() {
        // 只给纯数字的时钟用等宽字体；「0 分」这类中英混排保持正常字体
        applyTabularFont(clockText);
        updateClock();
        updateUptime();
    }

    /** 24 小时制，精确到秒 */
    /** 时间/百分比等数字统一等宽，避免逐位跳动 */
    private void applyTabularFont(Label label) {
        if (label != null && !label.getStyleClass().contains("tabular-num")) {
            label.getStyleClass().add("tabular-num");
        }
    }

    private void updateClock() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        clockText.setText(now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
        clockSub.setText(now.format(java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd")));
    }

    /** 本次启动器运行时长：只显示小时与分钟 */
    private void updateUptime() {
        long minutes = java.time.Duration.between(startedAt, java.time.Instant.now()).toMinutes();
        long h = minutes / 60;
        long m = minutes % 60;
        uptimeLabel.setText(h > 0 ? h + " 小时 " + m + " 分" : m + " 分");
    }

    static void dbg(String m) {
        try {
            java.nio.file.Path f = java.nio.file.Path.of(
                    System.getenv().getOrDefault("APPDATA", "."), "ACL", "start-debug.log");
            java.nio.file.Files.writeString(f, m + System.lineSeparator(),
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 打开本地目录 */
    private void openFolder(Path dir) {
        try {
            Files.createDirectories(dir);
            new ProcessBuilder("explorer.exe", dir.toAbsolutePath().toString()).start();
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 原版实例里有模组：自动安装对应加载器，然后重新启动 */
    private void showInstallLoaderDialog(VersionInfo version, Path gameDir) {
        Path modsDir = LoaderDetector.modsDir(gameDir, version.getId());
        var detection = com.mclauncher.version.LoaderInstaller.detect(modsDir);
        if (detection.total() == 0) {
            // 未开版本隔离时模组在游戏根目录
            Path rootMods = gameDir.resolve("mods");
            var rootDetection = com.mclauncher.version.LoaderInstaller.detect(rootMods);
            if (rootDetection.total() > 0) {
                modsDir = rootMods;
                detection = rootDetection;
            }
        }
        String needed = detection.loader();
        if (needed.isEmpty()) {
            needed = "fabric";   // 判断不出来时默认 Fabric（现代模组最常见）
        }
        String targetMc = com.mclauncher.version.LoaderInstaller
                .resolveMinecraftVersion(gameDir, version.getId());
        if (targetMc.isBlank()) {
            targetMc = version.getId();
        }
        String label = LoaderDetector.displayName(needed);
        java.util.List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"实例", version.getId()});
        rows.add(new String[]{"目标版本", targetMc});
        rows.add(new String[]{"模组统计", detection.summary()});
        rows.add(new String[]{"当前状态", "原版（未安装加载器）"});
        rows.add(new String[]{"安装器", "将安装 " + label + " " + targetMc + " 并绑定到实例"});

        String loader = needed;
        String mcForInstall = targetMc;
        CrashDialog.show(this, "缺少加载器", "需要 " + label,
                rows, "安装完成后会自动开始下载游戏文件",
                "#5B7C99", "安装并启动", () -> installLoaderThenLaunch(version, gameDir, loader, mcForInstall));
    }

    /** 后台安装加载器，完成后刷新版本列表 */
    private void installLoaderThenLaunch(VersionInfo version, Path gameDir, String loader,
                                         String mcVersion) {
        statusLabel.setText("正在安装 " + LoaderDetector.displayName(loader) + "…");
        log.appendLine("[加载器] 开始安装 " + loader + " 到 " + version.getId());
        var task = com.mclauncher.download.DownloadCenter.start(
                "安装加载器 " + LoaderDetector.displayName(loader),
                "准备中…", t -> {
                    var result = com.mclauncher.version.LoaderInstaller.install(
                            gameDir.toString(), mcVersion, loader,
                            (msg, pct) -> {
                                t.setSubtitle(msg);
                                if (pct >= 0) {
                                    t.setProgress(pct);
                                }
                            });
                    // 把加载器绑定到当前实例，实例自身就成为 fabric/forge 版本
                    com.mclauncher.version.LoaderInstaller.bindToInstance(
                            gameDir, version.getId(), result);
                    // 未开版本隔离时，实例里的 mods 需要合并到游戏根目录才会被加载
                    if (!config.isVersionIsolation()) {
                        com.mclauncher.version.LoaderInstaller.mergeIntoGameDir(
                                gameDir, version.getId());
                    }
                    t.setSubtitle("已安装并绑定：" + result.versionId());
                });
        task.stateProperty().addListener((obs, o, now) -> {
            if (now == com.mclauncher.download.DownloadCenter.State.DONE) {
                javafx.application.Platform.runLater(() -> {
                    statusLabel.setText("加载器已安装，重新启动即可");
                    refreshVersions();
                });
            } else if (now == com.mclauncher.download.DownloadCenter.State.FAILED) {
                javafx.application.Platform.runLater(() -> {
                    statusLabel.setText("加载器安装失败：" + task.subtitleProperty().get());
                    java.util.List<String[]> errRows = new ArrayList<>();
                    errRows.add(new String[]{"加载器", LoaderDetector.displayName(loader)});
                    errRows.add(new String[]{"目标版本", mcVersion});
                    errRows.add(new String[]{"失败原因", task.subtitleProperty().get()});
                    CrashDialog.show(this, "加载器安装失败", "未完成",
                            errRows, "可查看下载中心日志后重试", "#E5484D",
                            "知道了", () -> { });
                });
            }
        });
    }

    /** 启动前冲突弹窗：导出崩溃日志 / 取消（取消则本次不启动） */
    private void showModConflictDialog(VersionInfo version, Path gameDir, String loader,
                                       List<ModConflictDetector.Conflict> conflicts) {
        String detail = "实例 " + version.getId() + "（" + LoaderDetector.displayName(loader)
                + "）检测到 " + conflicts.size() + " 处冲突：\n\n"
                + ModConflictDetector.describe(conflicts);
        log.appendLine("[模组冲突] " + conflicts.size() + " 处问题，已阻止启动");
        java.util.List<String[]> rows = new ArrayList<>();
        for (ModConflictDetector.Conflict c : conflicts) {
            rows.add(new String[]{c.title(), c.detail()});
        }
        CrashDialog.show(this, "无法启动", conflicts.size() + " 处冲突",
                rows, null,
                "#E5484D", () -> {
                    try {
                        Path report = CrashLogExporter.export(gameDir, "模组冲突",
                                detail, new ArrayList<>());
                        setStatusLink("崩溃日志已导出：" + report, report);
                        log.appendLine("崩溃日志已导出：" + report);
                    } catch (Exception e) {
                        statusLabel.setText("导出失败：" + e.getMessage());
                    }
                });
    }

    /** 取 crash-reports 里最新的报告开头几行（没有返回 null） */
    private String readCrashReportExcerpt(java.nio.file.Path gameDir) {
        try {
            java.nio.file.Path dir = gameDir.resolve("crash-reports");
            if (!Files.isDirectory(dir)) {
                return null;
            }
            java.nio.file.Path newest = null;
            try (var stream = Files.list(dir)) {
                for (java.nio.file.Path p : stream.toList()) {
                    if (!Files.isRegularFile(p)) {
                        continue;
                    }
                    // 只认本次启动之后写入的报告（留 5 秒容差），否则不显示，避免张冠李戴
                    long modified = Files.getLastModifiedTime(p).toMillis();
                    if (launchStartedAt > 0 && modified < launchStartedAt - 5_000) {
                        continue;
                    }
                    if (newest == null || Files.getLastModifiedTime(p)
                            .compareTo(Files.getLastModifiedTime(newest)) > 0) {
                        newest = p;
                    }
                }
            }
            if (newest == null) {
                return null;
            }
            java.util.List<String> lines = Files.readAllLines(newest,
                    java.nio.charset.StandardCharsets.UTF_8);
            StringBuilder sb = new StringBuilder();
            int taken = 0;
            for (String line : lines) {
                if (line.isBlank() && taken > 0) {
                    continue;
                }
                sb.append(line.length() > 70 ? line.substring(0, 70) + "…" : line)
                        .append((char) 10);
                if (++taken >= 3) {
                    break;
                }
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** 安装 OptiFine：下载官方安装器并在游戏目录启动（GUI 由官方提供） */
    private void installOptiFine() {
        VersionInfo v = currentVersion;
        if (v == null) {
            statusLabel.setText("请先选择一个实例");
            return;
        }
        String mc = v.getId();
        try {
            Path json = gameDir().resolve("versions").resolve(v.getId())
                    .resolve(v.getId() + ".json");
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    mc = root.get("inheritsFrom").getAsString();
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        final String mcVersion = mc;
        statusLabel.setText("准备安装 OptiFine（" + mcVersion + "）…");
        Thread t = new Thread(() -> {
            try {
                String installed = com.mclauncher.download.OptiFineInstaller.install(
                        Path.of(System.getProperty("java.home"), "bin", "javaw.exe"),
                        gameDir(), mcVersion,
                        line -> javafx.application.Platform.runLater(() -> log.appendLine(line)));
                javafx.application.Platform.runLater(() -> {
                    if (installed != null) {
                        statusLabel.setText("OptiFine 已安装：" + installed);
                        refreshVersions();
                    } else {
                        statusLabel.setText("OptiFine 安装未完成");
                    }
                });
            } catch (Exception ex) {
                javafx.application.Platform.runLater(() ->
                        statusLabel.setText("OptiFine 安装失败：" + ex.getMessage()));
            }
        }, "optifine-install");
        t.setDaemon(true);
        t.start();
    }

    /** 游戏异常退出：弹窗展示分析结论，可一键导出崩溃日志 */
    private void showCrashDialog(int exitCode,
                                 CrashAnalyzer.CrashAnalysis analysis, List<String> tail) {
        // 崩溃后立刻收掉"启动中"过场，并恢复按钮状态，
        // 否则动画会一直转、看起来像还在启动
        try {
            mining.cancel();
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        startBtn.setDisable(false);
        stopBtn.setDisable(true);
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        String detail = (analysis.crashed()
                ? "原因：" + analysis.cause() + "\n建议：" + analysis.suggestion()
                : "游戏进程异常退出（退出码 " + exitCode + "），日志中未匹配到已知崩溃模式。")
                + "\n\n常见原因：模组冲突、内存不足、Java 版本不匹配。";
        statusLabel.setText("游戏崩溃（退出码 " + exitCode + "）");
        java.util.List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"原因", analysis.crashed() ? analysis.cause() : "未匹配到已知崩溃模式"});
        rows.add(new String[]{"建议", analysis.crashed()
                ? analysis.suggestion() : "查看启动日志，或用「导出崩溃日志」发给他人分析。"});
        // 与 HMCL 一致：直接把崩溃报告/日志末尾摆出来，不用先去翻文件
        String reportExcerpt = readCrashReportExcerpt(gameDir);
        if (reportExcerpt != null) {
            rows.add(new String[]{"崩溃报告", reportExcerpt});
        }
        if (tail != null && !tail.isEmpty()) {
            java.util.List<String> last = tail.subList(Math.max(0, tail.size() - 3), tail.size());
            java.util.List<String> shortLines = new ArrayList<>();
            for (String line : last) {
                shortLines.add(line.length() > 70 ? line.substring(0, 70) + "…" : line);
            }
            rows.add(new String[]{"日志末尾",
                    String.join(String.valueOf((char) 10), shortLines)});
        }
        CrashDialog.show(this, "游戏崩溃", "退出码 " + exitCode, rows,
                null,
                "#E5484D", () -> {
            try {
                Path report = CrashLogExporter.export(gameDir, "游戏崩溃", detail, tail);
                setStatusLink("崩溃日志已导出：" + report, report);
                log.appendLine("崩溃日志已导出：" + report);
            } catch (Exception e) {
                statusLabel.setText("导出失败：" + e.getMessage());
            }
        });
    }

    /** 状态栏里的可点击路径：主题色 + 点击打开所在文件夹 */
    private void setStatusLink(String text, Path target) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().add("status-link");
        statusLabel.setOnMouseClicked(e -> {
            try {
                Path dir = Files.isDirectory(target) ? target : target.getParent();
                java.awt.Desktop.getDesktop().open(dir.toFile());
            } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
            }
        });
        // 文字被其它消息替换后，自动恢复普通样式
        statusLabel.textProperty().addListener(new javafx.beans.value.ChangeListener<>() {
            @Override
            public void changed(javafx.beans.value.ObservableValue<? extends String> o,
                                String before, String now) {
                if (now == null || !now.equals(text)) {
                    statusLabel.getStyleClass().remove("status-link");
                    statusLabel.setOnMouseClicked(null);
                    statusLabel.textProperty().removeListener(this);
                }
            }
        });
    }

    /** 带图标的菜单项 */
    private javafx.scene.control.MenuItem item(String text, String svg, Runnable action) {
        javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(text);
        String lucide = LucideIcons.forLabel(text);
        if (lucide != null) {
            mi.setGraphic(LucideIcons.node(lucide, 15));
        } else {
            javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
            icon.setContent(svg);
            icon.getStyleClass().add("menu-glyph");
            mi.setGraphic(icon);
        }
        mi.setOnAction(e -> action.run());
        return mi;
    }

    private java.nio.file.Path gameDir() {
        return Paths.get(config.getGameDir()).toAbsolutePath();
    }

    private void openLogs() {
        java.nio.file.Path latest = gameDir().resolve("logs").resolve("latest.log");
        javafx.stage.Stage stage = new javafx.stage.Stage();
        stage.initOwner(getScene() == null ? null : getScene().getWindow());
        stage.setTitle("启动日志 · " + (currentVersion == null ? "" : currentVersion.getId()));
        LogConsole console = new LogConsole();
        javafx.scene.Scene scene = new javafx.scene.Scene(
                new javafx.scene.layout.StackPane(console), 820, 560);
        var css = LaunchPage.class.getResource("/styles/theme.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
        // 独立场景需要注入主题调色板
        try {
            var cfg = new com.mclauncher.config.ConfigManager().load();
            scene.getRoot().setStyle(com.mclauncher.ui.ThemeManager.palette(
                    javafx.scene.paint.Color.web(cfg.getAccentHex())));
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        stage.setScene(scene);
        stage.show();

        // 实时跟随 logs/latest.log（HMCL 同款做法：游戏自己写文件，我们 tail 它）
        Thread tailer = new Thread(() -> {
            long pos = 0;
            boolean running = true;
            while (running && stage.isShowing()) {
                try {
                    if (!Files.isRegularFile(latest)) {
                        Thread.sleep(300);
                        continue;
                    }
                    long size = Files.size(latest);
                    if (size < pos) {
                        pos = 0;   // 文件被重建（新一局游戏）
                    }
                    if (size > pos) {
                        try (var raf = new java.io.RandomAccessFile(latest.toFile(), "r")) {
                            raf.seek(pos);
                            String line;
                            while ((line = raf.readLine()) != null) {
                                String text = new String(line.getBytes(
                                        java.nio.charset.StandardCharsets.ISO_8859_1),
                                        java.nio.charset.StandardCharsets.UTF_8);
                                final String out = text;
                                javafx.application.Platform.runLater(
                                        () -> console.appendLine(out));
                            }
                            pos = raf.getFilePointer();
                        }
                    }
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    running = false;
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    try {
                        Thread.sleep(400);
                    } catch (InterruptedException e) {
                        running = false;
                    }
                }
            }
        }, "log-tail");
        tailer.setDaemon(true);
        stage.setOnHidden(e -> tailer.interrupt());
        tailer.start();
    }

    /** 打开实例详情的指定分区 */
    private void openSection(int section) {
        if (currentVersion != null && onOpenInstanceSection != null) {
            onOpenInstanceSection.accept(currentVersion, section);
        }
    }

    /** 判断游戏是否已经真正启动（日志出现渲染/声音/窗口相关标记） */
    private static boolean isGameReady(String line) {
        if (line == null) {
            return false;
        }
        String t = line.toLowerCase(java.util.Locale.ROOT);
        return t.contains("sound engine started")
                || t.contains("openal initialized")
                || t.contains("backend library:")
                || t.contains("created: ")
                || t.contains("lwjgl version")
                || t.contains("setting user:");
    }

    /** 启动游戏后自动弹出的日志窗口（与下载页共用同一个 LogConsole 实例） */
    private void showLogWindow() {
        javafx.stage.Stage stage = new javafx.stage.Stage();
        com.mclauncher.ui.WindowIcons.apply(stage);
        stage.initModality(javafx.stage.Modality.NONE);
        if (getScene() != null) {
            stage.initOwner(getScene().getWindow());
        }
        stage.setTitle("游戏日志");
        javafx.scene.layout.StackPane root = new javafx.scene.layout.StackPane(log);
        root.getStyleClass().add("surface-soft");
        root.setPadding(new javafx.geometry.Insets(12));
        javafx.scene.Scene scene = new javafx.scene.Scene(root, 860, 520);
        scene.getStylesheets().add(
                LaunchPage.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.show();
    }

    /** 实例切换弹层：与启动卡片同宽，展开在卡片下方；滚轮滚动、点击切换 */
    private void animateCaret(boolean open) {
        if (caretRotate == null) {
            return;
        }
        javafx.animation.Timeline t = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.ZERO,
                        new javafx.animation.KeyValue(caretRotate.angleProperty(),
                                caretRotate.getAngle())),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(180),
                        new javafx.animation.KeyValue(caretRotate.angleProperty(),
                                open ? 180 : 0,
                                javafx.animation.Interpolator.EASE_BOTH)));
        t.play();
    }

    private void showInstanceSwitcher(javafx.scene.Node anchor) {
        if (instanceOverlay != null) {
            hideInstanceOverlay();
            return;
        }
        if (allVersions == null || allVersions.isEmpty()) {
            refreshVersions();
        }
        if (allVersions == null || allVersions.isEmpty()) {
            statusLabel.setText("还没有已安装的实例");
            return;
        }
        // 找到启动卡片节点：弹层宽度与它完全一致
        javafx.scene.Node card = anchor;
        for (int i = 0; i < 4 && card != null; i++) {
            if (card.getStyleClass().stream().anyMatch(c -> c.contains("card"))) {
                break;
            }
            card = card.getParent();
        }
        if (card == null) {
            card = anchor;
        }
        javafx.scene.Node cardNode = card;

        VBox list = new VBox(2);
        list.getStyleClass().add("inst-switch-list");
        int currentIndex = 0;
        for (VersionInfo v : allVersions) {
            if (currentVersion != null && currentVersion.getId().equals(v.getId())) {
                currentIndex = list.getChildren().size();
            }
            javafx.scene.Node row = instanceRow(v, this::hideInstanceOverlay);
            if (currentVersion != null && currentVersion.getId().equals(v.getId())) {
                row.getStyleClass().add("inst-switch-current");
            }
            list.getChildren().add(row);
        }
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("inst-switch-scroll");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        SmoothScroll.install(scroll);

        double width = Math.max(280, card.getLayoutBounds().getWidth());
        scroll.setPrefViewportWidth(width - 2);
        scroll.setPrefViewportHeight(Math.min(340, allVersions.size() * 54 + 10));

        javafx.scene.layout.StackPane cardBox = new javafx.scene.layout.StackPane(scroll);
        cardBox.setStyle("-fx-background-color: #FFFFFF; -fx-background-radius: 14;"
                + " -fx-border-color: #E6E8EB; -fx-border-radius: 14; -fx-border-width: 1;");
        cardBox.setPrefWidth(width);
        cardBox.setMinWidth(width);
        cardBox.setMaxWidth(width);
        cardBox.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        cardBox.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        javafx.scene.effect.DropShadow shadow = new javafx.scene.effect.DropShadow();
        shadow.setRadius(16);
        shadow.setOffsetY(6);
        shadow.setColor(javafx.scene.paint.Color.rgb(15, 23, 42, 0.16));
        cardBox.setEffect(shadow);
        cardBox.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                e -> e.consume());

        javafx.scene.layout.StackPane overlay = new javafx.scene.layout.StackPane(cardBox);
        overlay.setPickOnBounds(true);
        overlay.setStyle("-fx-background-color: transparent;");
        overlay.setOnMousePressed(e -> hideInstanceOverlay());
        javafx.scene.layout.StackPane.setAlignment(cardBox, Pos.TOP_LEFT);

        javafx.geometry.Point2D origin = pageHost.sceneToLocal(
                cardNode.localToScene(0, 0));
        double y = origin.getY() + cardNode.getLayoutBounds().getHeight() + 6;
        double x = origin.getX();
        javafx.scene.layout.StackPane.setMargin(cardBox,
                new Insets(Math.max(0, y), 0, 0, Math.max(0, x)));

        pageHost.getChildren().add(overlay);
        overlay.setFocusTraversable(true);
        overlay.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                hideInstanceOverlay();
            }
        });
        overlay.requestFocus();
        instanceOverlay = overlay;
        animateCaret(true);

        cardBox.setOpacity(0);
        cardBox.setTranslateY(-6);
        javafx.animation.FadeTransition fade =
                new javafx.animation.FadeTransition(javafx.util.Duration.millis(140), cardBox);
        fade.setFromValue(0);
        fade.setToValue(1);
        javafx.animation.TranslateTransition slide =
                new javafx.animation.TranslateTransition(javafx.util.Duration.millis(160),
                        cardBox);
        slide.setFromY(-6);
        slide.setToY(0);
        fade.play();
        slide.play();
    }

    /** 关闭实例切换层 */
    private void hideInstanceOverlay() {
        if (instanceOverlay == null) {
            return;
        }
        javafx.scene.layout.StackPane overlay = instanceOverlay;
        instanceOverlay = null;
        animateCaret(false);
        javafx.animation.FadeTransition fade = new javafx.animation.FadeTransition(
                javafx.util.Duration.millis(110), overlay);
        fade.setFromValue(1);
        fade.setToValue(0);
        fade.setOnFinished(e -> pageHost.getChildren().remove(overlay));
        fade.play();
    }

    /** 切换列表的一行：头像 + 名称 + 标签 + 简介 */
    private javafx.scene.Node instanceRow(VersionInfo v, Runnable close) {
        Path dir = gameDir().resolve("versions").resolve(v.getId());
        javafx.scene.layout.StackPane icon = InstanceIcons.create(dir, v.getId(), 36);

        String loader = LoaderDetector.detect(dir, v.getId());
        String mc = v.getId();
        try {
            Path json = dir.resolve(v.getId() + ".json");
            if (java.nio.file.Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        java.nio.file.Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    mc = root.get("inheritsFrom").getAsString();
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }

        Label name = new Label(InstanceLabels.title(Paths.get(config.getGameDir()), v.getId()));
        name.getStyleClass().add("inst-switch-name");
        VBox texts = new VBox(0, name);
        texts.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(texts, Priority.ALWAYS);

        HBox row = new HBox(10, icon, texts);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("inst-switch-item");
        row.setOnMouseClicked(e -> {
            close.run();
            selectVersion(v);
        });
        return row;
    }

    /** 三条杠菜单（复用同一个实例，避免每次点击都新建一个带阴影的弹层叠加） */
    private ContextMenu instanceMenu;

    /** 三条杠菜单：模组/地图/数据包管理 + 版本详情 + 删除 */
    private void showMenu() {
        if (instanceMenu != null && instanceMenu.isShowing()) {
            instanceMenu.hide();      // 再点一次即收起，而不是叠一层新菜单
            return;
        }
        ContextMenu menu = instanceMenu != null ? instanceMenu : new ContextMenu();
        instanceMenu = menu;
        javafx.scene.control.MenuItem launchItem = item("启动此实例",
                "M 4 3 L 16 10 L 4 17 Z", this::startGame);
        javafx.scene.control.MenuItem tempItem = item("临时启动参数…",
                "M 4 6 H 16 M 4 10 H 16 M 4 14 H 10", () -> TempLaunchDialog.show(
                        getScene() == null ? null : getScene().getWindow(),
                        java.nio.file.Path.of(config.getGameDir()),
                        currentVersion == null ? "" : currentVersion.getId(),
                        options -> {
                            tempLaunchOptions = options.persist() ? null : options;
                            statusLabel.setText(options.persist()
                                    ? "已保存实例参数"
                                    : options.isEmpty()
                                    ? "已清除临时参数" : "已设置临时参数（仅本次）");
                        }));
        javafx.scene.control.MenuItem modsItem = item("模组管理",
                "M 3 3 H 7 V 7 H 3 Z M 9 3 H 13 V 7 H 9 Z M 3 9 H 7 V 13 H 3 Z "
                        + "M 9 9 H 13 V 13 H 9 Z", () -> openSection(0));
        javafx.scene.control.MenuItem savesItem = item("存档管理",
                "M 3 5.5 L 8 4 L 9.5 5.6 L 16.4 5.6 L 16.4 15 L 3 15 Z",
                () -> openSection(2));
        javafx.scene.control.MenuItem detailItem = item("打开实例详情",
                "M 10 4 A 6 6 0 1 1 9.99 4 Z M 10 8 L 10 12 M 10 14 L 10 14.1",
                () -> openSection(0));
        javafx.scene.control.MenuItem folderItem = item("打开游戏目录",
                "M 3 5.5 L 8 4 L 9.5 5.6 L 16.4 5.6 L 16.4 15 L 3 15 Z",
                () -> openFolder(gameDir()));
        javafx.scene.control.MenuItem logItem = item("查看启动日志",
                "M 3 4 H 16 M 3 8 H 16 M 3 12 H 9", this::openLogs);
        javafx.scene.control.MenuItem optifineItem = item("安装 OptiFine",
                "M 10 3 L 10 13 M 6 9 L 10 13 L 14 9 M 4 16 H 16",
                this::installOptiFine);
        javafx.scene.control.MenuItem crashDirItem = item("崩溃日志",
                "M 4 4 H 16 V 16 H 4 Z M 10 8 V 12 M 10 14 L 10 14.1",
                () -> {
                    Path dir = gameDir().resolve("crash-reports");
                    try {
                        java.nio.file.Files.createDirectories(dir);
                        java.awt.Desktop.getDesktop().open(dir.toFile());
                    } catch (Exception ex) {
                        statusLabel.setText("无法打开崩溃日志文件夹");
                    }
                });
        javafx.scene.control.MenuItem copyIdItem = item("复制实例名",
                "M 6 3 H 15 V 12 M 3 6 H 12 V 15 H 3 Z", () -> {
                    javafx.scene.input.ClipboardContent content =
                            new javafx.scene.input.ClipboardContent();
                    if (currentVersion != null) {
                        content.putString(currentVersion.getId());
                    }
                    javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
                    statusLabel.setText("已复制实例名");
                });
        javafx.scene.control.MenuItem deleteItem = item("删除版本",
                "M 4 5 L 16 5 M 3 5 L 4 17 L 16 17 L 17 5 M 7 5 L 7 2.5 L 13 2.5 L 13 5",
                this::deleteVersion);
        deleteItem.getStyleClass().add("menu-danger");
        if (deleteItem.getGraphic() != null) {
            deleteItem.getGraphic().getStyleClass().add("menu-glyph-danger");
        }

        menu.getItems().setAll(launchItem, modsItem, savesItem, detailItem,
                new SeparatorMenuItem(),
                folderItem, logItem, optifineItem, crashDirItem, copyIdItem,
                new SeparatorMenuItem(), deleteItem);
        menu.show(menuBtn, Side.BOTTOM, 0, 4);
    }

    /** 本次启动开始时间：用于过滤"旧的崩溃报告"，避免弹窗显示别的会话的错误 */
    private long launchStartedAt = 0L;

    private void startGame() {
        VersionInfo version = currentVersion;
        if (version == null) {
            statusLabel.setText("请先在「下载」页安装版本或新建实例");
            return;
        }
        if (engine.isRunning()) {
            statusLabel.setText("游戏已在运行中，请先停止");
            return;
        }
        launchStartedAt = System.currentTimeMillis();
        // 启动前模组冲突检测（HMCL 式）：有问题先弹窗，用户导出报告或取消
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        String loader = LoaderDetector.detect(
                gameDir.resolve("versions").resolve(version.getId()), version.getId());
        Path modsDir = LoaderDetector.modsDir(gameDir, version.getId());
        List<ModConflictDetector.Conflict> conflicts = ModConflictDetector.scan(modsDir, loader);
        // 只有“错误”级冲突阻止启动；缺前置等警告只记录，不拦
        List<ModConflictDetector.Conflict> blocking = new ArrayList<>();
        int warnings = 0;
        for (ModConflictDetector.Conflict c : conflicts) {
            if ("错误".equals(c.level())) {
                blocking.add(c);
            } else {
                warnings++;
            }
        }
        if (skipDependencyCheck) {
            skipDependencyCheck = false;
            log.appendLine("[模组检查] 已尝试补齐前置，本次直接启动");
            statusLabel.setText("");
            launchNow(version);
            return;
        }
        // 先把“缺少前置”单独收集：只有它才允许自动补齐
        java.util.LinkedHashSet<String> idSet = new java.util.LinkedHashSet<>();
        for (ModConflictDetector.Conflict c : conflicts) {
            if ("警告".equals(c.level()) && c.title().startsWith("缺少前置：")) {
                String dep = c.title().substring("缺少前置：".length()).trim();
                if (!dep.isEmpty()) {
                    idSet.add(dep);
                }
            }
        }
        java.util.List<String> missingIds = new java.util.ArrayList<>(idSet);

        if (!missingIds.isEmpty() && blocking.isEmpty()) {
            // 缺前置默认拦一次：给出清单，允许玩家明确选择“仍然启动”
            log.appendLine("[模组检查] 缺少 " + missingIds.size() + " 个前置");
            javafx.scene.layout.VBox list = new javafx.scene.layout.VBox(6);
            list.getStyleClass().add("dep-list");
            int visibleRows = Math.min(5, missingIds.size());
            for (int i = 0; i < visibleRows; i++) {
                list.getChildren().add(depRow(missingIds.get(i)));
            }
            javafx.scene.control.Label toggle = new javafx.scene.control.Label();
            toggle.getStyleClass().add("dep-toggle");
            if (missingIds.size() > visibleRows) {
                final boolean[] expanded = {false};
                toggle.setText("展开全部（" + missingIds.size() + "）");
                toggle.setOnMouseClicked(ev -> {
                    expanded[0] = !expanded[0];
                    list.getChildren().clear();
                    int n = expanded[0] ? missingIds.size() : visibleRows;
                    for (int i = 0; i < n; i++) {
                        list.getChildren().add(depRow(missingIds.get(i)));
                    }
                    toggle.setText(expanded[0] ? "收起" : "展开全部（" + missingIds.size() + "）");
                });
                list.getChildren().add(toggle);
            }
            javafx.scene.layout.VBox content = new javafx.scene.layout.VBox(8);
            javafx.scene.control.Label hint = new javafx.scene.control.Label(
                    "以下模组的前置不在 mods 目录，可以自动补齐：");
            hint.getStyleClass().add("cdlg-msg");
            content.getChildren().addAll(hint, list);
            ChoiceDialog.show(this, "缺少前置", content,
                    "自动补齐前置", "仍然启动",
                    () -> autoFixDependencies(version, missingIds),
                    () -> launchNow(version));
            return;
        }

        if (warnings > 0 && blocking.isEmpty()) {
            // 其它警告（如加载器不匹配）：只提示，不提供“自动补齐”
            log.appendLine("[模组检查] " + warnings + " 条警告（非缺少前置）");
            StringBuilder sb = new StringBuilder();
            for (ModConflictDetector.Conflict c : conflicts) {
                if (!"错误".equals(c.level())) {
                    sb.append("· ").append(c.title()).append('\n');
                }
            }
            javafx.scene.control.Label hint = new javafx.scene.control.Label(
                    "检测到以下警告，建议确认后再启动：");
            hint.getStyleClass().add("cdlg-msg");
            javafx.scene.control.Label body = new javafx.scene.control.Label(sb.toString().trim());
            body.setWrapText(true);
            javafx.scene.layout.VBox content = new javafx.scene.layout.VBox(8, hint, body);
            ChoiceDialog.show(this, "模组警告", content,
                    "仍然启动", "取消",
                    () -> launchNow(version),
                    () -> { /* 取消：留在启动页 */ });
            return;
        }
        conflicts = blocking;
        if (!conflicts.isEmpty()) {
            // 原版实例里却有模组：直接提供“安装加载器”，而不是只让用户导出日志
            String[] modFiles = LoaderDetector.modsDir(gameDir, version.getId()).toFile().list();
            if ("vanilla".equals(loader) && modFiles != null && modFiles.length > 0) {
                // 整合包导入的实例：按 acl-modpack.txt 里记录的加载器自动补齐，不再弹窗询问
                var packInfo = com.mclauncher.mod.ModpackImporter.readInfo(
                        gameDir.resolve("versions").resolve(version.getId()), version.getId());
                String autoLoader = packInfo == null ? "" : packInfo.loader();
                if (!autoLoader.isBlank() && !"vanilla".equals(autoLoader)) {
                    String mc = packInfo.minecraftVersion() == null
                            || packInfo.minecraftVersion().isBlank()
                            ? com.mclauncher.version.LoaderInstaller
                                    .resolveMinecraftVersion(gameDir, version.getId())
                            : packInfo.minecraftVersion();
                    statusLabel.setText("正在自动安装加载器 " + autoLoader + "…");
                    log.appendLine("[加载器] 整合包实例缺少加载器，自动安装 " + autoLoader + " " + mc);
                    installLoaderThenLaunch(version, gameDir, autoLoader, mc);
                } else {
                    showInstallLoaderDialog(version, gameDir);
                }
            } else {
                showModConflictDialog(version, gameDir, loader, conflicts);
            }
            return;
        }

        launchNow(version);
    }

    /** 一个前置条目：小图标 + 名字 */
    private javafx.scene.layout.HBox depRow(String depId) {
        javafx.scene.control.Label icon = new javafx.scene.control.Label(
                depId.isEmpty() ? "?" : depId.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        icon.getStyleClass().add("dep-icon");
        icon.setMinSize(22, 22);
        icon.setMaxSize(22, 22);
        javafx.scene.layout.StackPane chip = new javafx.scene.layout.StackPane(icon);
        chip.setMinSize(22, 22);
        chip.setMaxSize(22, 22);
        // 异步换成真实项目图标（找不到就保留首字母）
        String mc = com.mclauncher.version.LoaderInstaller
                .resolveMinecraftVersion(Paths.get(config.getGameDir()),
                        currentVersion == null ? "" : currentVersion.getId());
        new Thread(() -> {
            String url = com.mclauncher.download.ModrinthApi.resolveIconUrl(depId, mc);
            javafx.scene.image.Image img = IconLoader.load(
                    com.mclauncher.download.ModrinthApi.rewriteCdn(url));
            if (img == null) {
                return;
            }
            javafx.application.Platform.runLater(() -> {
                javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(img);
                view.setFitWidth(22);
                view.setFitHeight(22);
                view.setPreserveRatio(true);
                javafx.scene.shape.Rectangle clip =
                        new javafx.scene.shape.Rectangle(22, 22);
                clip.setArcWidth(12);
                clip.setArcHeight(12);
                view.setClip(clip);
                chip.getChildren().setAll(view);
            });
        }, "dep-icon").start();
        javafx.scene.control.Label name = new javafx.scene.control.Label(depId);
        name.getStyleClass().add("dep-name");
        javafx.scene.layout.HBox row = new javafx.scene.layout.HBox(9, chip, name);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        row.getStyleClass().add("dep-row");
        return row;
    }

    /** 自动补齐缺失前置：下载中心里跑，完成后重新校验并启动 */
    private void autoFixDependencies(VersionInfo version, java.util.List<String> missingIds) {
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        Path modsDir = LoaderDetector.modsDir(gameDir, version.getId());
        String mc = com.mclauncher.version.LoaderInstaller
                .resolveMinecraftVersion(gameDir, version.getId());
        String loader = LoaderDetector.detect(
                gameDir.resolve("versions").resolve(version.getId()), version.getId());
        log.appendLine("[前置补齐] 开始补齐 " + missingIds.size() + " 个前置");
        var task = com.mclauncher.download.DownloadCenter.start("补齐前置模组",
                "准备中…", t -> {
                    var result = com.mclauncher.mod.DependencyFixer.fix(modsDir, mc, loader,
                            missingIds, (msg, pct) -> {
                                t.setSubtitle(msg);
                                if (pct >= 0) {
                                    t.setProgress(pct);
                                }
                            }, t::setIconUrl);
                    t.setSubtitle(result.summary());
                });
        task.stateProperty().addListener((obs, o, now) -> {
            if (now == com.mclauncher.download.DownloadCenter.State.DONE) {
                javafx.application.Platform.runLater(() -> {
                    statusLabel.setText("前置补齐完成，继续启动…");
                    skipDependencyCheck = true;
                    startGame();
                });
            } else if (now == com.mclauncher.download.DownloadCenter.State.FAILED) {
                javafx.application.Platform.runLater(() ->
                        statusLabel.setText("前置补齐失败：" + task.subtitleProperty().get()));
            }
        });
    }

    /** 真正执行启动（校验与弹窗之后调用） */
    private void launchNow(VersionInfo version) {
        config.setLastVersion(version.getId());
        startBtn.setDisable(true);
        stopBtn.setDisable(false);
        new Thread(() -> {
            try {
                com.mclauncher.config.Account current = accountManager.getCurrent();
                AuthResult auth = authService.authenticate(current);
                String authlibServer = current != null && "authlib".equals(current.getType())
                        ? current.getAuthServer() : null;
                if (config.isOpenLogWindow()) {
                    Platform.runLater(this::showLogWindow);
                }
                mining.start();
                java.util.function.Consumer<String> sink = line -> {
                    log.appendLine(line);
                    // 出现这些标记说明游戏窗口/渲染/声音已就绪，可以收起过场
                    if (mining.isRunning() && isGameReady(line)) {
                        Platform.runLater(() -> {
                            mining.finish();
                            if (config.isHideAfterLaunch()) {
                                javafx.stage.Window window = getScene() == null
                                        ? null : getScene().getWindow();
                                if (window instanceof javafx.stage.Stage stage) {
                                    stage.hide();
                                }
                            }
                        });
                    }
                };
                if (config.isAutoBackup() && config.getBackupIntervalHours() > 0) {
                    Thread autoBackup = new Thread(() -> com.mclauncher.version.AutoBackup.maybe(
                            java.nio.file.Path.of(config.getGameDir()), version.getId(),
                            config.getBackupIntervalHours(), config.getAutoBackupScope()),
                            "auto-backup");
                    autoBackup.setDaemon(true);
                    autoBackup.start();
                }
                // 未显式指定 Java 时，按版本 json 的 javaVersion 自动匹配已安装 Java
                String autoJavaOld = config.getJavaPath();
                boolean autoJavaApplied = false;
                if ((config.getGameJavaPath() == null || config.getGameJavaPath().isBlank())
                        && (tempLaunchOptions == null
                        || tempLaunchOptions.javaPath() == null
                        || tempLaunchOptions.javaPath().isBlank())) {
                    java.util.List<com.mclauncher.core.JavaDetector.JavaInfo> javas =
                            com.mclauncher.core.JavaDetector.detectAll();
                    int need = parseIntSafe(version.getJavaVersion());
                    if (need > 0) {
                        for (var j : javas) {
                            if (j.majorVersion() == need) {
                                config.setJavaPath(j.path());
                                autoJavaApplied = true;
                                break;
                            }
                        }
                    }
                }
                var tempOptions = tempLaunchOptions;
                com.mclauncher.version.InstanceSettingsApplier.Snapshot tempSnapshot = null;
                if (tempOptions != null && !tempOptions.isEmpty()) {
                    tempSnapshot = com.mclauncher.version.InstanceSettingsApplier.apply(config,
                            TempLaunchDialog.toSettings(tempOptions));
                }
                engine.launch(config, version, auth, authlibServer, sink, () ->
                        Platform.runLater(() -> {
                            startBtn.setDisable(false);
                            stopBtn.setDisable(true);
                            statusLabel.setText("");
                            if (config.isAutoBackupOnExit()) {
                                Thread exitBackup = new Thread(() ->
                                        com.mclauncher.version.AutoBackup.force(
                                                java.nio.file.Path.of(config.getGameDir()),
                                                version.getId(), config.getAutoBackupScope()), "exit-backup");
                                exitBackup.setDaemon(true);
                                exitBackup.start();
                            }
                            if (config.isHideAfterLaunch() && getScene() != null
                                    && getScene().getWindow() instanceof javafx.stage.Stage stage) {
                                stage.show();
                                stage.toFront();
                            }
                        }));
                if (autoJavaApplied) {
                    config.setJavaPath(autoJavaOld);
                }
                if (tempSnapshot != null) {
                    tempSnapshot.restore(config);
                    tempLaunchOptions = null;   // 只生效一次
                }
                Platform.runLater(() -> statusLabel.setText("游戏启动中..."));
                // 兜底：异常情况下最多展示 120 秒，避免过场永远挡着
                javafx.animation.PauseTransition guard =
                        new javafx.animation.PauseTransition(javafx.util.Duration.seconds(120));
                guard.setOnFinished(e -> Platform.runLater(mining::finish));
                guard.play();
            } catch (Exception ex) {
                Platform.runLater(mining::cancel);
                log.appendLine("启动失败: " + ex.getMessage());
                String failMsg = ex.getMessage() == null ? "" : ex.getMessage();
                if (failMsg.toLowerCase(java.util.Locale.ROOT).contains("java")
                        && (failMsg.contains("版本") || failMsg.toLowerCase().contains("version")
                        || failMsg.contains("未找到") || failMsg.contains("不存在"))) {
                    int need = 21;
                    try {
                        need = Integer.parseInt(version.getJavaVersion());
                    } catch (Exception ignored) {
                    }
                    int requiredMajor = need;
                    ConfirmDialog.show(this, "Java 不可用",
                                    failMsg + "\n\n点下面按钮自动检测并配置，找不到合适的会自动下载。",
                            "自动修复", false,
                            () -> JavaSetup.quickFix(
                                    getScene() == null ? null : getScene().getWindow(),
                                    config, configManager, requiredMajor,
                                    msg -> log.appendLine("[Java] " + msg),
                                    this::startGame));
                }
                Platform.runLater(() -> {
                    statusLabel.setText("启动失败：" + ex.getMessage());
                    startBtn.setDisable(false);
                    stopBtn.setDisable(true);
                });
            }
        }, "launch-thread").start();
    }

    /** 刷新启动页单卡：优先上次游玩版本，失效时回退第一个版本 */
    /** 供外部（如启动自检）显示一条状态提示，数秒后自动消失 */
    public void showStatus(String text) {
        statusLabel.setText(text);
    }

    /** 供"进入世界"调用：按版本 id 立即启动（quickPlay 目标已在配置里设置） */
    public void launchInstance(String versionId) {
        if (allVersions == null || allVersions.isEmpty()) {
            refreshVersions();
        }
        for (VersionInfo v : allVersions) {
            if (v.getId().equals(versionId)) {
                launchNow(v);
                return;
            }
        }
    }

    public void refreshVersions() {
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        Path versionsDir = gameDir.resolve("versions");
        List<VersionInfo> versions = versionManager.scanLocal(gameDir);
        if (!Files.isDirectory(versionsDir) || versions.isEmpty()) {
            allVersions = List.of();
            currentVersion = null;
            carouselHost.setVisible(false);
            carouselHost.setManaged(false);
            statusLabel.setText(!Files.isDirectory(versionsDir) ? "游戏目录未就绪" : "");
            refreshRail();
            return;
        }
        carouselHost.setVisible(true);
        carouselHost.setManaged(true);
        allVersions = versions;
        VersionInfo target = null;
        // 只有一个实例时：直接默认它，不受历史 lastVersion 影响
        if (versions.size() == 1) {
            target = versions.get(0);
        }
        String last = target == null ? config.getLastVersion() : "";
        if (last != null && !last.isBlank()) {
            for (VersionInfo v : versions) {
                if (v.getId().equals(last)) {
                    target = v;
                    break;
                }
            }
        }
        if (target == null) {
            target = versions.get(0);
        }
        selectVersion(target);
        if (!target.getId().equals(config.getLastVersion())) {
            config.setLastVersion(target.getId());
        }
    }

    /** 滚轮切换实例：上下滑动动画，阻尼落位 */
    private void handleWheelScroll(javafx.scene.input.ScrollEvent e) {
        if (allVersions.size() <= 1) {
            return;
        }
        scrollAccum += e.getDeltaY();
        e.consume();
        if (Math.abs(scrollAccum) < 4) {
            scrollReset.playFromStart();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastSwitchAt < 120) {
            return;
        }
        int dir = scrollAccum > 0 ? -1 : 1;
        scrollAccum = 0;
        lastSwitchAt = now;
        int next = (versionIndex + dir + allVersions.size()) % allVersions.size();
        switchCarousel(next, dir);
    }

    /** 竖向滑动切换：旧卡上移淡出 → 新卡从下方滑入 */
    private void switchCarousel(int next, int dir) {
        versionIndex = next;
        VersionInfo v = allVersions.get(next);
        double outY = -14 * dir;
        double inY = 14 * dir;

        javafx.animation.FadeTransition fadeOut =
                new javafx.animation.FadeTransition(javafx.util.Duration.millis(110), carouselCard);
        fadeOut.setToValue(0);
        javafx.animation.TranslateTransition moveOut =
                new javafx.animation.TranslateTransition(javafx.util.Duration.millis(110), carouselCard);
        moveOut.setToY(outY);
        moveOut.setInterpolator(javafx.animation.Interpolator.EASE_IN);
        javafx.animation.ParallelTransition out =
                new javafx.animation.ParallelTransition(fadeOut, moveOut);
        out.setOnFinished(ev -> {
            fillCarousel(v);
            carouselCard.setTranslateY(inY);
            javafx.animation.FadeTransition fadeIn =
                    new javafx.animation.FadeTransition(javafx.util.Duration.millis(170), carouselCard);
            fadeIn.setToValue(1);
            javafx.animation.TranslateTransition moveIn =
                    new javafx.animation.TranslateTransition(javafx.util.Duration.millis(170), carouselCard);
            moveIn.setToY(0);
            moveIn.setInterpolator(javafx.animation.Interpolator.SPLINE(0.22, 0.9, 0.3, 1.0));
            new javafx.animation.ParallelTransition(fadeIn, moveIn).play();
            currentVersion = v;
            startBtn.setDisable(engine.isRunning());
            stopBtn.setDisable(!engine.isRunning());
            statusLabel.setText("");
            config.setLastVersion(v.getId());
            configManager.save(config);
            refreshRail();
        });
        out.play();
    }

    private static int parseIntSafe(String text) {
        try {
            return text == null || text.isBlank() ? 0 : Integer.parseInt(text.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private void stopGame() {
        log.appendLine("正在停止游戏...");
        engine.stopGame();
    }

    /** 删除当前版本：弹确认 → 删除 versions/{id}/ 目录 → 清理 lastVersion → 刷新列表 */
    /** 读取实例 json 的 inheritsFrom（没有返回 null） */
    private static String inheritedParent(Path versionDir, String id) {
        try {
            Path json = versionDir.resolve(id + ".json");
            if (!Files.isRegularFile(json)) {
                return null;
            }
            var root = com.google.gson.JsonParser.parseString(
                    Files.readString(json)).getAsJsonObject();
            return root.has("inheritsFrom") ? root.get("inheritsFrom").getAsString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 该原版底包是否只被正在删除的实例使用（没有其它版本继承它） */
    private static boolean onlyUsedByParent(Path gameDir, String parentId) {
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return false;
        }
        try (var stream = Files.list(versions)) {
            for (Path dir : stream.toList()) {
                String id = dir.getFileName().toString();
                if (id.equals(parentId)) {
                    continue;
                }
                Path json = dir.resolve(id + ".json");
                if (!Files.isRegularFile(json)) {
                    continue;
                }
                try {
                    var root = com.google.gson.JsonParser.parseString(
                            Files.readString(json)).getAsJsonObject();
                    if (root.has("inheritsFrom")
                            && parentId.equals(root.get("inheritsFrom").getAsString())) {
                        return false;
                    }
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        return true;
    }

    private void deleteVersion() {
        VersionInfo v = currentVersion;
        if (v == null) {
            statusLabel.setText("当前没有可删除的版本");
            return;
        }
        if (engine.isRunning()) {
            statusLabel.setText("游戏运行中，请先停止游戏再删除版本");
            return;
        }
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        Path versionDir = gameDir.resolve("versions").resolve(v.getId());
        ConfirmDialog.show(this, "删除版本 " + v.getId(),
                "版本目录会移到 .trash（可恢复），libraries 与 assets 不受影响。",
                "删除", true, () -> {
            // 加载器实例被删后，它继承的原版底包会重新作为一张卡出现，
            // 看起来像"删了又冒出一个原版"。这里顺带把只被它使用的底包一起删掉。
            String parent = inheritedParent(versionDir, v.getId());
            Path trashed = com.mclauncher.version.LocalTrash.moveToTrash(gameDir, versionDir);
            if (trashed != null || versionManager.deleteLocal(gameDir, v.getId())) {
                com.mclauncher.version.VersionCleaner.sweepUnusedBases(gameDir);
                // 逐级向上清理：Fabric→26.3、Quilt→26.3 这类链
                String toClean = parent;
                for (int depth = 0; depth < 3 && toClean != null; depth++) {
                    Path parentDir = gameDir.resolve("versions").resolve(toClean);
                    String grand = inheritedParent(parentDir, toClean);
                    boolean unused = onlyUsedByParent(gameDir, toClean);
                    com.mclauncher.AuditLog.write("delete", "parent=" + toClean
                            + " unused=" + unused + " exists=" + Files.isDirectory(parentDir));
                    if (!unused || !Files.isDirectory(parentDir)) {
                        break;
                    }
                    com.mclauncher.version.LocalTrash.moveToTrash(gameDir, parentDir);
                    toClean = grand;
                }
                if (v.getId().equals(config.getLastVersion())) {
                    config.setLastVersion("");
                    configManager.save(config);
                }
                statusLabel.setText("已删除版本：" + v.getId());
                // 删除后自动刷新：剩余版本自动选中或列表置空
                refreshVersions();
            } else {
                statusLabel.setText("删除版本失败：目录不存在或无法删除：" + versionDir);
            }
        });
    }
}
