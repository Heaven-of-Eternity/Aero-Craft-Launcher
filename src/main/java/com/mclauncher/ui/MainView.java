package com.mclauncher.ui;

import com.mclauncher.AppInfo;
import com.mclauncher.auth.AuthService;
import com.mclauncher.auth.SkinHeadUtil;
import com.mclauncher.config.Account;
import com.mclauncher.config.AccountManager;
import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.controller.LoaderSelectionController;
import com.mclauncher.core.ArgumentsBuilder;
import com.mclauncher.core.LauncherEngine;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.DownloadManager;
import com.mclauncher.version.VersionInfo;
import com.mclauncher.version.VersionManager;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.util.Duration;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Text;
import javafx.stage.Stage;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 主界面：左侧导航栏（启动/实例管理/下载/设置/账号）+ 页面容器 + 底部账号信息区。
 * 汇集各页面共享依赖（配置、版本、下载、引擎、日志）。
 */
public class MainView {

    private final BorderPane root = new BorderPane();
    private final StackPane contentPane = new StackPane();
    private final Map<Button, Node> pages = new LinkedHashMap<>();
    private Button selectedNav;
    /** 导航包裹层（底层横向长条滑块 + 上层导航按钮），切换后 setViewOrder 确保导航永远在内容页之上 */
    private final StackPane navWrap = new StackPane();
    /** 悬浮岛宿主：给侧栏留出 16px 外边距，使其脱离窗口边缘 */
    private final javafx.scene.layout.StackPane navIslandHost =
            new javafx.scene.layout.StackPane(navWrap);
    /** 导航按钮列：承载 Logo、导航按钮、底部弹性区与账号区 */
    private final VBox nav = new VBox();
    /** 选中高亮滑块：贯穿导航栏的横向长条 Region（宽度铺满减边距、固定高度、微圆角），鼠标穿透不挡点击 */
    private final Region pillSlider = new Region();
    /** 滑块固定高度：比文字略高，视觉为横向长条 */
    private double pillH = 44;
    private ParallelTransition pillAnim;
    /** 首次布局完成后滑块尺寸/坐标已就绪（此时才能拿到按钮真实尺寸） */
    private boolean pillReady;
    /** 上一次有效的滑块 Y，布局未就绪时兜底 */
    private double lastPillY;
    /** 滑块左右距导航栏边缘的内边距（宽度 = 导航栏宽 - 2×12，铺满而非包文字） */
    private static final double PILL_MARGIN_X = 12;
    /** 自绘标题栏：窗口无系统标题栏后承担拖动 + 最小化/关闭 */
    private final HBox titleBar = new HBox();
    private double dragX, dragY;

    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final AccountManager accountManager;
    private final DownloadManager downloadManager;
    private final VersionManager versionManager;
    private final LauncherEngine engine;
    /** 启动页与下载页各自持有独立 LogConsole（JavaFX Node 单父容器限制，避免启动页日志区被下载页抢走） */
    private final LogConsole launchLog = new LogConsole();
    private final LogConsole downloadLog = new LogConsole();
    /** 加载器"购物车"控制器：跨页面持久化已选加载器及版本，MainView 全局持有 */
    private final LoaderSelectionController loaderSelection = new LoaderSelectionController();
    /** 4.4 页面栈：根页面切换 / 子页 push-pop（版本详情） */
    private PageStack pageStack;
    /** 当前正打开的实例详情分区（返回时复原） */
    private int currentDetailSection;
    /** 导航按钮引用（截图等自动化场景需要程序化切页） */
    private Button launchNavRef;

    private static volatile String pendingLaunchId;

    public static void setPendingLaunch(String id) {
        pendingLaunchId = id;
    }

    private void consumePendingLaunch() {
        String id = pendingLaunchId;
        if (id == null || id.isBlank()) {
            return;
        }
        pendingLaunchId = null;
        if (launchNavRef != null) {
            selectNav(launchNavRef);
        }
        javafx.application.Platform.runLater(() -> launchPage.launchInstance(id));
    }
    private Button tunnelNavRef;
    private Button instanceNavRef;

    private final LaunchPage launchPage;
    private final DownloadPage downloadPage;
    private final HmclSettingsPage hmclSettingsPage;
    private final TunnelPage tunnelPage;
    private final AccountPage accountPage;
    private final InstancePage instancePage;
    /** 设置页导航按钮：供下载页「去设置」跳转 */
    private Button settingsNav;
    private Button downloadNav;

    /** 侧边栏底部账号信息区 */
    private final StackPane avatarFrame = new StackPane();
    private final ImageView avatarImg = new ImageView();
    private final Text avatarLetter = new Text();
    private final Label accountName = new Label();
    private final Label accountSubtitle = new Label();
    private final HBox accountBar = new HBox();

    public MainView() {
        configManager = new ConfigManager();
        config = configManager.load();
        HmclSettingsPage.prefetchAvatars();
        javafx.application.Platform.runLater(this::consumePendingLaunch);
        if (!config.getBackupDir().isBlank()) {
            com.mclauncher.version.InstanceBackup.setRoot(
                    java.nio.file.Path.of(config.getBackupDir()));
        }
        // 回收站保留 30 天：启动时后台清理一次过期条目
        Thread trashCleaner = new Thread(() -> {
            try {
                com.mclauncher.version.LocalTrash.purgeExpired(
                        java.nio.file.Path.of(config.getGameDir()).toAbsolutePath());
            } catch (Exception ignored) {
            }
        }, "trash-cleaner");
        trashCleaner.setDaemon(true);
        trashCleaner.start();

        accountManager = new AccountManager(config, configManager);
        applyNetworkSettings();
        downloadManager = new DownloadManager();
        versionManager = new VersionManager(downloadManager);
        engine = new LauncherEngine(new ArgumentsBuilder());
        AuthService authService = new AuthService();

        launchPage = new LaunchPage(config, configManager, versionManager, engine,
                accountManager, authService, launchLog, this::openVersionDetail,
                (version, section) -> openInstanceDetail(version.getId(), section));
        downloadPage = new DownloadPage(config, downloadManager, versionManager,
                downloadLog, this::onVersionInstalled, this::openLoaderSelect,
                this::openModVersions);
        SettingsPage appearancePage = new SettingsPage(config, configManager, launchLog);
        hmclSettingsPage = new HmclSettingsPage(config, configManager, appearancePage,
                () -> {
                    if (launchNavRef != null) {
                        selectNav(launchNavRef);
                    }
                },
                this::openDownloadCenter);
        tunnelPage = new TunnelPage(config, configManager);
        accountPage = new AccountPage(accountManager, launchLog, this::onAccountChanged);
        // 实例管理：选中/删除后联动启动页（写 lastVersion + 刷新单卡）
        instancePage = new InstancePage(config, configManager, versionManager,
                this::onInstanceSelected, this::openInstanceDetail, this::gotoDownloadPage,
                null);

        com.mclauncher.mod.ModCart.load();
        // 预热当前实例的 mods 扫描，进模组详情页时「已安装」判定立即命中
        try {
            java.nio.file.Path gd = java.nio.file.Path.of(config.getGameDir()).toAbsolutePath();
            java.nio.file.Path inst = config.getLastVersion() == null ? null
                    : gd.resolve("versions").resolve(config.getLastVersion()).resolve("mods");
            com.mclauncher.mod.InstalledMods.warm(gd.resolve("mods"), inst);
        } catch (Exception ignored) {
        }
        // 启动自检：把损坏/不完整的实例写进 audit.log，便于排查
        new Thread(() -> {
            var problems = com.mclauncher.version.VersionSelfCheck.checkAll(
                    java.nio.file.Path.of(config.getGameDir()));
            if (!problems.isEmpty()) {
                javafx.application.Platform.runLater(() -> launchPage.showStatus(
                        "实例自检：发现 " + problems.size() + " 个实例异常，详见日志"));
            }
        }, "self-check").start();
        buildUi();
        startIconBackfill();
        launchPage.refreshVersions();
        refreshAccountBar();
    }

    /** 把设置里的代理 / 下载源应用到系统属性与下载器 */
    private void applyNetworkSettings() {
        com.mclauncher.core.NetworkSetup.apply(config);
    }

    private void buildUi() {
        buildTitleBar();
        if (AprilFools.active(config)) {
            launchLog.appendLine("[愚人节] 今日份的幸运值 +1：你家的红石电路今天不会烧。");
        }
        nav.getStyleClass().add("nav-pane");
        // 左侧留白 16px（与 CSS .nav-pane 对齐）：整体向左靠拢，保留呼吸感且防圆角裁切文字
        nav.setPadding(new Insets(8, 10, 2, 16));   // 上下各 8px：账号区贴近侧栏底部，不留大块空白
        nav.setSpacing(6);                            // 导航项节奏 44+6=50，与其他区块间距一致

        // 选中高亮滑块：横向长条 Region 挂导航包裹层（StackPane）最底层，宽度铺满导航栏（左右各留 12px），
        // 高度固定 42，鼠标穿透不挡按钮点击，managed(false) 脱离布局流，后续用 translateY 手动定位到目标按钮
        pillSlider.getStyleClass().add("nav-pill");
        pillSlider.setMouseTransparent(true);
        pillSlider.setPickOnBounds(false);
        pillSlider.setManaged(false);
        // 宽度铺满绑定：宽度 = 导航栏宽 - 左右各 12px 内边距；高度固定 42（比文字略高的横向长条）
        pillSlider.setLayoutX(PILL_MARGIN_X);
        pillSlider.resize(Math.max(0, navWrap.getWidth() - PILL_MARGIN_X * 2), pillH);
        navWrap.widthProperty().addListener((o, ov, nv) ->
                pillSlider.resize(Math.max(0, nv.doubleValue() - PILL_MARGIN_X * 2), pillH));

        Text logo = new Text(AppInfo.SHORT
                + (AprilFools.active(config) ? " 🎉" : ""));
        logo.getStyleClass().add("nav-title");
        // 品牌字后跟版本号（小一号、次级色）
        Label versionTag = new Label("v" + AppInfo.VERSION);
        versionTag.getStyleClass().add("nav-version");
        HBox brandRow = new HBox(6, logo, versionTag);
        brandRow.setAlignment(Pos.CENTER_LEFT);
        brandRow.setPadding(new Insets(0, 10, 8, 4));
        nav.getChildren().add(brandRow);

        Button launchNav = navButton("启动", launchPage, ICON_LAUNCH);
        launchNavRef = launchNav;
        Button instanceNav = navButton("实例管理", instancePage, ICON_INSTANCE);
        instanceNavRef = instanceNav;
        downloadNav = navButton("下载", downloadPage, ICON_DOWNLOAD);
        Button tunnelNav = navButton("联机", tunnelPage, ICON_TUNNEL);
        tunnelNavRef = tunnelNav;
        settingsNav = navButton("设置", hmclSettingsPage, ICON_SETTINGS);
        // 账号入口已移到侧栏底部的账号信息区（点名字进入），不再占用导航项
        nav.getChildren().addAll(launchNav, instanceNav, downloadNav, tunnelNav, settingsNav);

        // 底部弹性区 + 账号信息区（点击跳转账号页）
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        javafx.scene.layout.Region navDivider = new javafx.scene.layout.Region();
        navDivider.getStyleClass().add("nav-divider");
        navDivider.setMinHeight(1);
        navDivider.setPrefHeight(1);
        navDivider.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.VBox.setMargin(navDivider,
                new javafx.geometry.Insets(0, 0, 10, 0));
        nav.getChildren().addAll(spacer, navDivider, buildAccountBar());
        accountBar.getStyleClass().add("account-bar-clickable");
        accountBar.setOnMouseClicked(e -> openAccountPage());

        // 布局联动：nav 任何布局变化（首次布局、间距/尺寸调整、窗口缩放）都重算滑块，保证永远精准贴齐选中按钮
        nav.layoutBoundsProperty().addListener((o, ov, nv) -> {
            if (pillReady && selectedNav != null) repositionPill();
        });

        root.setTop(titleBar);
        // 导航包裹层：底层横向长条滑块（选中高亮背景）+ 上层 nav（透明按钮文字浮在滑块上方）
        navWrap.getStyleClass().add("nav-wrap");
        navWrap.getChildren().add(0, pillSlider);
        navWrap.getChildren().add(nav);
        // 左侧导航固定宽度 150px：min/pref/max 锁死，BorderPane 左侧严格占 150，右侧内容区自动拉伸占据剩余空间
        navWrap.setMinWidth(180);
        navWrap.setPrefWidth(180);
        navWrap.setMaxWidth(180);
        // 代码级圆角裁剪：子节点（滑块/按钮/头像）一律被裁进 20px 圆角内，
        // 避免 JavaFX 在圆角边缘抗锯齿时透出底层的奶白背景形成亮斑
        javafx.scene.shape.Rectangle navClip = new javafx.scene.shape.Rectangle();
        navClip.setArcWidth(40);
        navClip.setArcHeight(40);
        navClip.widthProperty().bind(navWrap.widthProperty());
        navClip.heightProperty().bind(navWrap.heightProperty());
        navWrap.setClip(navClip);
        // 悬浮岛：容器四周留白 16px，侧栏自身是圆角深色卡片
        navIslandHost.setPadding(new javafx.geometry.Insets(16, 16, 16, 16));
        // 固定初始宽度（180 侧栏 + 左右留白 32），供进出设置页时做宽度过渡
        navIslandHost.setPrefWidth(212);
        navIslandHost.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        navIslandHost.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        navIslandHost.setPickOnBounds(false);
        navIslandHost.setStyle("-fx-background-color: transparent;");
        root.setLeft(navIslandHost);
        // 内容区最底层叠背景装饰（大光斑/细线），页面内容在其上方，互不干扰。
        // 注意：装饰层必须脱离 centerStack 直接挂到 root（children 中先于 center 槽位），
        // 不能包进 centerStack —— 否则装饰层负 margin 溢出会撑大 centerStack 的
        // boundsInParent 使其覆盖到标题栏区域，而 centerStack pickOnBounds 默认 true，
        // 会把标题栏区域的鼠标事件全部截获，导致拖拽失效、最小化/关闭按钮点不动。
        // 装饰层自身 mouseTransparent(true) 不参与拾取，挂 root 后对命中零影响。
        Node decor = buildDecorLayer();
        if (decor instanceof StackPane decorPane) {
            decorPane.setPickOnBounds(false);
            decorPane.resize(root.getWidth(), root.getHeight());
            root.widthProperty().addListener((o, ov, nv) -> decorPane.resize(nv.doubleValue(), decorPane.getHeight()));
            root.heightProperty().addListener((o, ov, nv) -> decorPane.resize(decorPane.getWidth(), nv.doubleValue()));
        }
        // 背景装饰必须垫在最底层，否则它的浅色光晕会盖在深色侧栏上，把侧栏洗成灰白
        root.getChildren().add(0, decor);
        StackPane centerStack = new StackPane(contentPane);
        if (AprilFools.active(config)) {
            AprilFoolsRain rain = new AprilFoolsRain();
            rain.setMouseTransparent(true);
            rain.widthProperty().bind(centerStack.widthProperty());
            rain.heightProperty().bind(centerStack.heightProperty());
            centerStack.getChildren().add(rain);
        }
        root.setCenter(centerStack);
        buildDownloadFab(centerStack);
        pageStack = new PageStack(contentPane);
        // 任何下载任务开始都自动切到下载中心页
        DownloadCenter.setOnTaskStarted(t -> openDownloadCenter());

        // 焦点环只在键盘导航时出现：Tab 按下打标记，鼠标按下清掉。
        // JavaFX 没有 :focus-visible，用根节点的 kbd-nav 类模拟。
        root.sceneProperty().addListener((obs, oldScene, scene) -> {
            if (scene == null) {
                return;
            }
            scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
                if (e.getCode() == javafx.scene.input.KeyCode.TAB) {
                    root.getStyleClass().add("kbd-nav");
                }
            });
            scene.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED,
                    e -> root.getStyleClass().remove("kbd-nav"));
        });

        // 默认首屏为「启动」页：内容区初始仅由 selectNav 统一设置，导航默认高亮「启动」
        selectNav(launchNav);
        if (Boolean.getBoolean("acl.selftest.loader")) {
            Platform.runLater(() -> openLoaderSelect(
                    new com.mclauncher.version.VersionInfo("1.21.8", "release")));
        }
        String tcSelftest = System.getProperty("acl.selftest.terracotta");
        if (tcSelftest != null && !"false".equalsIgnoreCase(tcSelftest)) {
            Platform.runLater(() -> {
                selectNav(tunnelNavRef);
                javafx.animation.PauseTransition wait =
                        new javafx.animation.PauseTransition(javafx.util.Duration.seconds(2));
                wait.setOnFinished(e -> tunnelPage.selftestTerracotta(tcSelftest));
                wait.play();
            });
        }
        if (Boolean.getBoolean("acl.selftest.download")) {
            Platform.runLater(() -> selectNav(downloadNav));
        }
        if (Boolean.getBoolean("acl.selftest.settings")) {
            Platform.runLater(() -> {
                selectNav(settingsNav);
                hmclSettingsPage.selectCategory(
                        Integer.getInteger("acl.selftest.category", 1));
            });
        }
        // 首次布局完成后把药丸吸附到「启动」按钮（此时才能拿到真实尺寸/坐标）
        Platform.runLater(() -> initPill(selectedNav));
        // 预热「下载」页：首次切换时再做 CSS/布局会明显卡顿，这里在空闲时先把样式与布局算一遍
        javafx.animation.PauseTransition warm = new javafx.animation.PauseTransition(
                javafx.util.Duration.seconds(2));
        warm.setOnFinished(e -> prewarm(downloadPage));
        warm.play();
    }

    /**
     * 滑块定位核心：宽度铺满导航栏（导航栏宽 - 左右各 12px 边距），左缘固定 12px，
     * 高度固定 42（比文字略高的横向长条），Y 取按钮相对导航包裹层（navWrap）的坐标
     * ——按钮相对 nav 的 boundsInParent + nav 相对 navWrap 的 boundsInParent（坐标系叠加）。
     * setY=false 时仅更新宽度与水平位（供滑动动画接管 Y 轴）。
     */
    private void placePill(Button target, boolean setY) {
        if (target == null) return;
        double pw = Math.max(0, navWrap.getWidth() - PILL_MARGIN_X * 2);
        if (pw <= 0) pw = Math.max(0, 180 - PILL_MARGIN_X * 2); // 首次布局前 navWrap 宽为 0，按固定宽 180 兜底
        double px = PILL_MARGIN_X;
        double py = nav.getBoundsInParent().getMinY() + target.getBoundsInParent().getMinY();
        // 滑块高度跟随按钮实际高度（44），避免样式改了高度而滑块还停在 42 造成 2px 错位
        double targetH = target.getHeight();
        if (!allFinite(pw, px, py, targetH)) {
            // 首次布局前的中间态：坐标可能是 NaN，直接沿用上一次有效值，不做算术
            py = lastPillY;
            pw = Math.max(0, 180 - PILL_MARGIN_X * 2);
            targetH = 44;
        } else {
            lastPillY = py;
        }
        pillH = targetH > 0 ? targetH : 44;
        pillSlider.resize(pw, pillH);
        pillSlider.setLayoutX(px);
        if (setY) pillSlider.setTranslateY(py);
    }

    /**
     * 布局联动入口：nav 布局变化时重算滑块，保证永远精准贴齐选中按钮。
     */
    private void repositionPill() {
        if (!pillReady || selectedNav == null) return;
        placePill(selectedNav, true);
    }

    /**
     * 无动画把滑块吸附到目标按钮（初始定位用）：宽度铺满、左缘固定、Y 对齐按钮坐标。
     * 滑块 managed(false) 脱离布局流，必须显式 resize + setLayoutX 才能获得实际宽高与左缘。
     */
    private void initPill(Button target) {
        if (target == null) return;
        placePill(target, true);
        pillSlider.setScaleX(1.0);
        pillSlider.setScaleY(1.0);
        pillReady = true;
    }

    /**
     * 滑块滑动动画：宽度/水平位固定（铺满不变），TranslateTransition 平滑滑动 Y 轴
     * （250ms，SPLINE 微弹曲线吸附到位）。animated=false 仅用于首次定位。
     */
    /** 所有参与几何运算的坐标必须有限，NaN/Inf 一律退化为直接吸附 */
    static boolean allFinite(double... values) {
        for (double v : values) {
            if (!Double.isFinite(v)) {
                return false;
            }
        }
        return true;
    }

    /** 动画前置条件：两个 Y 都必须是有限值 */
    static boolean canAnimate(double py, double startY) {
        return allFinite(py, startY);
    }

    private void movePillTo(Button target, boolean animated) {
        if (target == null) return;
        if (!pillReady) {
            // 首次布局完成前直接吸附，并把 pillReady 置位；否则后续动画永远被 return 掉
            initPill(target);
            return;
        }
        if (!animated || CardAnimator.isReducedMotion()) {
            placePill(target, true);
            return;
        }
        // 目标几何：先校验再落位，避免把 NaN 写进滑块再纠正
        double py = nav.getBoundsInParent().getMinY() + target.getBoundsInParent().getMinY();
        if (Boolean.getBoolean("acl.selftest.nanPill")) {
            py = Double.NaN;   // 自检开关：强制触发非有限坐标路径
        }
        if (!allFinite(py)) {
            placePill(target, true);
            return;
        }
        if (pillAnim != null) pillAnim.stop();
        placePill(target, false);
        pillSlider.setScaleX(1.0);
        pillSlider.setScaleY(1.0);
        double startY = pillSlider.getTranslateY();
        if (!canAnimate(py, startY)) {
            placePill(target, true);
            return;
        }
        if (Math.abs(startY - py) < 0.5) {
            placePill(target, true);
            return;
        }
        Timeline t = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(pillSlider.translateYProperty(), startY)),
                new KeyFrame(Duration.millis(240),
                        new KeyValue(pillSlider.translateYProperty(), py,
                                Interpolator.SPLINE(0.2, 0.0, 0.2, 1.0))));
        pillAnim = new ParallelTransition(t);
        pillAnim.play();
    }

    /** 新选中的图标先缩小再弹回 */
    private void animateNavIcon(Button btn) {
        if (btn == null || btn.getGraphic() == null || CardAnimator.isReducedMotion()) {
            return;
        }
        javafx.scene.Node g = btn.getGraphic();
        g.setScaleX(0.86);
        g.setScaleY(0.86);
        Timeline t = new Timeline(
                new KeyFrame(Duration.millis(120),
                        new KeyValue(g.scaleXProperty(), 1.07, Interpolator.EASE_OUT),
                        new KeyValue(g.scaleYProperty(), 1.07, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(260),
                        new KeyValue(g.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(g.scaleYProperty(), 1.0, Interpolator.EASE_BOTH)));
        t.play();
    }

    /** 文字颜色过渡：用短暂透明度回落近似颜色渐变，避免读不到 CSS 解析色 */
    private void animateNavText(Button prev, Button next) {
        if (CardAnimator.isReducedMotion()) {
            return;
        }
        for (Button b : new Button[]{prev, next}) {
            if (b == null) {
                continue;
            }
            b.setOpacity(0.55);
            Timeline t = new Timeline(new KeyFrame(Duration.millis(300),
                    new KeyValue(b.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            t.play();
        }
    }

    /**
     * 背景装饰层：2~3 个巨大柔和光斑（低饱和浅蓝/浅粉 + 高斯模糊）+ 极细淡白线条。
     * 置于内容区最底层，全部 mouseTransparent(true)，绝不拦截鼠标点击。
     * 注意：本机 D3D 管线不渲染 Node Effect，高斯模糊不可见时，
     * 大半径 + 低透明度圆形本身即是弥散柔光，视觉上依然成立。
     */
    private Node buildDecorLayer() {
        StackPane decor = new StackPane();
        decor.setMouseTransparent(true);
        decor.setPickOnBounds(false);

        // 光斑 1：左上冰蓝（RadialGradient 中心弥散至边缘透明，等效高斯模糊柔光，零特效开销）
        Circle glowTL = new Circle(240, new RadialGradient(0, 0, 0.5, 0.5, 0.5, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#D4E3F0", 0.45)), new Stop(1, Color.web("#D4E3F0", 0.0))));
        glowTL.setMouseTransparent(true);
        StackPane.setAlignment(glowTL, Pos.TOP_LEFT);
        StackPane.setMargin(glowTL, new Insets(-70, 0, 0, -50));

        // 光斑 2：右下极浅粉
        Circle glowBR = new Circle(300, new RadialGradient(0, 0, 0.5, 0.5, 0.5, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#F5DEE3", 0.40)), new Stop(1, Color.web("#F5DEE3", 0.0))));
        glowBR.setMouseTransparent(true);
        StackPane.setAlignment(glowBR, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(glowBR, new Insets(0, -80, -100, 0));

        // 光斑 3：中上冷灰蓝（打破左右对称，更自然）
        Circle glowC = new Circle(200, new RadialGradient(0, 0, 0.5, 0.5, 0.5, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#E8EFF7", 0.45)), new Stop(1, Color.web("#E8EFF7", 0.0))));
        glowC.setMouseTransparent(true);
        StackPane.setAlignment(glowC, Pos.TOP_CENTER);
        StackPane.setMargin(glowC, new Insets(30, 0, 0, 80));

        // 极细淡白装饰线 ×2
        Line line1 = new Line(0, 0, 420, 0);
        line1.setStroke(Color.web("#FFFFFF", 0.12));
        line1.setStrokeWidth(1);
        line1.setMouseTransparent(true);
        StackPane.setAlignment(line1, Pos.TOP_LEFT);
        StackPane.setMargin(line1, new Insets(110, 0, 0, 140));

        Line line2 = new Line(0, 0, 260, 0);
        line2.setStroke(Color.web("#FFFFFF", 0.10));
        line2.setStrokeWidth(1);
        line2.setMouseTransparent(true);
        StackPane.setAlignment(line2, Pos.TOP_LEFT);
        StackPane.setMargin(line2, new Insets(170, 0, 0, 330));

        decor.getChildren().addAll(glowTL, glowBR, glowC, line1, line2);
        return decor;
    }

    /** 侧边栏底部账号信息区：圆形头像 + 名字 + 可自定义小字 */
    private Node buildAccountBar() {
        avatarFrame.getStyleClass().add("account-avatar-frame");
        avatarFrame.setMinSize(40, 40);
        avatarFrame.setPrefSize(40, 40);
        avatarFrame.setMaxSize(40, 40);

        avatarImg.setFitWidth(40);
        avatarImg.setFitHeight(40);
        avatarImg.setPreserveRatio(true);
        avatarImg.setSmooth(false);

        avatarLetter.getStyleClass().add("account-avatar-letter");
        avatarFrame.getChildren().addAll(avatarImg, avatarLetter);

        accountName.getStyleClass().add("account-name");
        accountSubtitle.getStyleClass().add("account-subtitle");
        accountName.setMaxWidth(Double.MAX_VALUE);
        accountSubtitle.setMaxWidth(Double.MAX_VALUE);
        accountName.setWrapText(false);
        accountSubtitle.setWrapText(false);
        accountSubtitle.setTranslateX(-5);
        accountName.setMinWidth(86);
        VBox info = new VBox(3, accountName, accountSubtitle);
        info.setAlignment(Pos.CENTER_LEFT);
        info.setMinWidth(0);
        info.setPrefWidth(96);
        HBox.setHgrow(info, Priority.ALWAYS);
        accountBar.setMaxWidth(Double.MAX_VALUE);

        accountBar.getStyleClass().add("account-bar");
        accountBar.setAlignment(Pos.CENTER_LEFT);
        accountBar.setSpacing(10);
        accountBar.getChildren().addAll(avatarFrame, info);
        // 视觉微调：整体略向左、向下
        accountBar.setTranslateX(-15);
        accountBar.setTranslateY(12);
        VBox.setMargin(accountBar, new javafx.geometry.Insets(0, 0, 8, 0));
        return accountBar;
    }

    /** 刷新底部账号区：名字 + 小字 + 异步头像（账号切换/备注/头像修改后调用） */
    private void refreshAccountBar() {
        Account acc = accountManager.getCurrent();
        if (acc == null) {
            accountName.setText("未登录");
            accountSubtitle.setText("点击前往账号页");
            avatarLetter.setText("?");
            avatarLetter.setVisible(true);
            return;
        }
        accountName.setText(acc.getName());
        accountSubtitle.setText(acc.getSubtitle());
        avatarLetter.setText(acc.getName().isEmpty() ? "?" : acc.getName().substring(0, 1).toUpperCase());
        avatarLetter.setVisible(true);
        avatarImg.setImage(null);
        // 与账号页共用同一份皮肤缓存：取原始皮肤后本地渲染头部，避免两处来源不一致
        loadSidebarHead(acc, 0);
    }

    /** 拉取皮肤→渲染头像；若中途拿到的是占位皮肤，短暂重试几次 */
    private void loadSidebarHead(Account acc, int attempt) {
        SkinHeadUtil.loadHeadCached(acc, 40, head -> {
            if (head != null) {
                avatarImg.setImage(head);
                avatarImg.setSmooth(false);
                avatarLetter.setVisible(false);
            } else {
                avatarImg.setImage(null);
                avatarLetter.setVisible(true);
            }
        });
    }

    /**
     * 自绘标题栏：浅色极简。窗口无系统边框后负责拖动窗口与最小化/关闭。
     */
    private void buildTitleBar() {
        titleBar.getStyleClass().add("title-bar");
        titleBar.setAlignment(Pos.CENTER_LEFT);
        titleBar.setMinHeight(40);
        titleBar.setPrefHeight(40);
        titleBar.setMaxHeight(40);

        // 品牌标识只保留在左侧导航顶部（单一 ACL），标题栏仅承担拖拽与窗口按钮
        // 弹性占位：把最小化/关闭按钮推到标题栏最右侧（右上角）
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button minBtn = new Button();
        minBtn.setGraphic(LucideIcons.node(LucideIcons.MINUS, 14));
        minBtn.getStyleClass().addAll("title-bar-btn", "title-bar-min");
        minBtn.setOnAction(e -> {
            e.consume();
            if (titleBar.getScene() != null && titleBar.getScene().getWindow() instanceof Stage s) {
                s.setIconified(true);
            }
        });

        Button closeBtn = new Button();
        closeBtn.setGraphic(LucideIcons.node(LucideIcons.X, 14));
        closeBtn.getStyleClass().addAll("title-bar-btn", "title-bar-close");
        closeBtn.setOnAction(e -> {
            e.consume();
            if (titleBar.getScene() != null && titleBar.getScene().getWindow() instanceof Stage s) {
                s.close();
            }
        });

        titleBar.getChildren().addAll(spacer, minBtn, closeBtn);
        titleBar.setOnMousePressed(this::titleBarMousePressed);
        titleBar.setOnMouseDragged(this::titleBarMouseDragged);
    }


    /** 标题栏图标按钮（16x16 线框） */
    private Button iconAction(String svg, String tooltip, Runnable action) {
        Button button = new Button();
        button.getStyleClass().add("title-bar-icon");
        javafx.scene.shape.SVGPath path = new javafx.scene.shape.SVGPath();
        path.setContent(svg);
        path.getStyleClass().add("title-bar-icon-glyph");
        button.setGraphic(path);
        button.setTooltip(new javafx.scene.control.Tooltip(tooltip));
        button.setOnAction(e -> action.run());
        return button;
    }

    private void titleBarMousePressed(MouseEvent e) {
        dragX = e.getScreenX();
        dragY = e.getScreenY();
    }

    private void titleBarMouseDragged(MouseEvent e) {
        if (titleBar.getScene() != null && titleBar.getScene().getWindow() instanceof Stage s) {
            s.setX(s.getX() + e.getScreenX() - dragX);
            s.setY(s.getY() + e.getScreenY() - dragY);
            dragX = e.getScreenX();
            dragY = e.getScreenY();
        }
    }

    /** 导航线性图标常量（16x16 逻辑坐标，线框风；CSS .nav-icon 控制描边颜色） */
    private static final String ICON_LAUNCH = LucideIcons.PLAY;
    private static final String ICON_INSTANCE = LucideIcons.GRID;
    private static final String ICON_DOWNLOAD = LucideIcons.DOWNLOAD;
    private static final String ICON_TUNNEL = LucideIcons.GLOBE;
    private static final String ICON_SETTINGS = LucideIcons.SETTINGS;
    private static final String ICON_ACCOUNT = LucideIcons.USER;

    private Button navButton(String label, Node page, String iconData) {
        Button btn = new Button(label);
        btn.getStyleClass().addAll("nav-button", "nav-item");
        btn.setMaxWidth(Double.MAX_VALUE);
        if (iconData != null && !iconData.isEmpty()) {
            btn.setGraphic(navIcon(iconData));
        }
        btn.setOnAction(e -> selectNav(btn));
        pages.put(btn, page);
        return btn;
    }

    /** 导航图标：Lucide 24×24 描边，缩放到 17px，颜色由 CSS .lucide-icon 控制 */
    private Node navIcon(String data) {
        return LucideIcons.node(data, 16);
    }

    /** 右下角下载悬浮球：仅在有任务时出现，点击进入下载中心页 */
    private void buildDownloadFab(StackPane centerStack) {
        StackPane fab = new StackPane();
        fab.getStyleClass().add("fab");
        fab.setPickOnBounds(false);
        // 固定 52×52：StackPane 默认会把可拉伸的子节点撑满，不锁尺寸就会变成整块透明层，
        // 圆形跑到内容区正中、角标飞到窗口右上角。
        fab.setMinSize(52, 52);
        fab.setPrefSize(52, 52);
        fab.setMaxSize(52, 52);

        Circle bg = new Circle(26);
        bg.getStyleClass().add("fab-bg");

        SVGPath glyph = new SVGPath();
        glyph.setContent("M 10 2 L 10 16 M 4 10 L 10 17 L 16 10 M 3 21 L 17 21");
        glyph.getStyleClass().add("fab-icon");
        StackPane glyphBox = new StackPane(glyph);
        glyphBox.setMouseTransparent(true);
        glyphBox.setMinSize(52, 52);
        glyphBox.setPrefSize(52, 52);
        glyphBox.setMaxSize(52, 52);
        glyphBox.setAlignment(Pos.CENTER);

        Label badge = new Label();
        badge.getStyleClass().add("fab-badge");
        badge.setMouseTransparent(true);
        badge.setVisible(false);
        badge.setManaged(false);
        StackPane.setAlignment(badge, Pos.TOP_RIGHT);

        fab.getChildren().addAll(bg, glyphBox, badge);
        fab.setOnMouseClicked(e -> {
            e.consume();
            openDownloadCenter();
        });

        // 直接作为 centerStack 的子节点并按对齐定位：不额外套全尺寸层，
        // 避免一个铺满内容区的透明 StackPane 抢走卡片点击。
        // 悬浮球挂到场景根浮层：位于所有页面之上、抽屉遮罩之下，不会与侧栏重叠
        com.mclauncher.ui.GlobalOverlay.installFab(fab);

        Runnable refresh = () -> {
            int n = DownloadCenter.tasks().size();
            badge.setText(String.valueOf(n));
            // 有下载任务才出现；角标同步显示任务数
            badge.setVisible(n > 0);
            badge.setManaged(n > 0);
            boolean show = n > 0;
            if (show == fab.isVisible()) {
                return;
            }
            fab.setVisible(show);
            if (show) {
                fab.setScaleX(0.86);
                fab.setScaleY(0.86);
                fab.setOpacity(0);
                javafx.animation.FadeTransition ft =
                        new javafx.animation.FadeTransition(javafx.util.Duration.millis(160), fab);
                ft.setToValue(1);
                javafx.animation.ScaleTransition st =
                        new javafx.animation.ScaleTransition(javafx.util.Duration.millis(160), fab);
                st.setToX(1);
                st.setToY(1);
                new javafx.animation.ParallelTransition(ft, st).play();
            }
        };
        fab.setVisible(DownloadCenter.hasTasks());
        badge.setText(String.valueOf(DownloadCenter.tasks().size()));
        DownloadCenter.tasks().addListener(
                (javafx.collections.ListChangeListener<DownloadCenter.TaskItem>) c -> refresh.run());    }

    /** 直接启动指定实例（测试游戏 / 外部脚本） */
    public void launchInstance(String id) {
        if (launchNavRef != null) {
            selectNav(launchNavRef);
        }
        javafx.application.Platform.runLater(() -> launchPage.launchInstance(id));
    }

    /** 从"进入世界"或外部启动脚本调用：设置 quickPlay 目标并立刻启动该实例 */
    public void launchInstanceWithQuickPlay(String instanceId, String world) {
        if (world != null && !world.isBlank()) {
            config.setQuickPlayTarget(world);
            configManager.save(config);
        }
        if (launchNavRef != null) {
            selectNav(launchNavRef);
        }
        javafx.application.Platform.runLater(() -> launchPage.launchInstance(instanceId));
    }

    private void selectNav(Button btn) {
        // 重复点击当前按钮：不执行动画、不重复切换页面（状态与滑块均已就位）
        if (selectedNav == btn && pillReady) {
            return;
        }
        Button prevNav = selectedNav;
        int dir = 0;
        if (prevNav != null) {
            int oldIdx = nav.getChildren().indexOf(prevNav);
            int newIdx = nav.getChildren().indexOf(btn);
            dir = Integer.compare(newIdx, oldIdx);
        }
        if (selectedNav != null) {
            selectedNav.getStyleClass().remove("selected");
        }
        selectedNav = btn;
        selectedNav.getStyleClass().add("selected");
        pillSlider.setVisible(true);
        accountBar.getStyleClass().remove("account-bar-selected");
        // 胶囊水滴式滑动 + 图标回弹 + 文字颜色过渡
        movePillTo(btn, true);
        animateNavIcon(btn);
        animateNavText(prevNav, btn);
        // 主页面切换不做左右位移（整页横移会像“弹一下”），只有内容轻微上浮
        pageStack.setNavDirection(0);
        // 4.4 根页面切换走 PageStack（带 4.2 淡入过渡）
        // 点到别的页面后，「返回实例」不再保留
        if (downloadPage != null) {
            downloadPage.hideBackToInstance();
        }
        // 离开实例页就收起批量管理，避免切回来后仍停留在选择状态
        if (instanceNavRef != null && btn != instanceNavRef) {
            instancePage.exitBatchManageIfNeeded();
        }
        pageStack.showRoot(pages.get(btn));
        if (btn.getText().equals("账号")) {
            accountPage.refresh();
            accountPage.animateRows();
        } else if (btn.getText().equals("实例管理")) {
            instancePage.refresh();
        } else if (btn.getText().equals("下载")) {
            // 等页面切换动画走完再同步实例列表，避免与首屏渲染抢 UI 线程
            javafx.animation.PauseTransition delay = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(160));
            delay.setOnFinished(e -> {
                downloadPage.syncTargetInstances();
                downloadPage.markVisible();
            });
            delay.play();
        } else if (btn.getText().equals("联机")) {
            tunnelPage.animateListIn();

        }
        // 设置页：全屏显示，隐藏左侧深色导航，返回其它页面时恢复
        boolean settings = btn == settingsNav;
        // 侧栏进出设置页：淡出 + 轻微左移后隐藏，回来时反向淡入，避免布局瞬间跳变
        animateSidebar(!settings);
        // 兜底：动画/回调有任何遗漏时，320ms 后强制把侧栏恢复到应有的状态
        javafx.animation.PauseTransition ensure = new javafx.animation.PauseTransition(
                javafx.util.Duration.millis(320));
        ensure.setOnFinished(e -> {
            if (settings) {
                return;
            }
            navIslandHost.setVisible(true);
            navIslandHost.setManaged(true);
            if (navIslandHost.getPrefWidth() < 100) {
                navIslandHost.setPrefWidth(212);
            }
            navIslandHost.setOpacity(1);
            navIslandHost.setTranslateX(0);
            if (root.getLeft() == null) {
                root.setLeft(navIslandHost);
            }
        });
        ensure.play();
        // 导航置顶：保证左侧导航永远在内容页（含 push 出的子页、装饰层）之上。
        // 注意：必须用 setViewOrder 而非 toFront —— toFront 会把 navWrap 移到 BorderPane
        // children 末尾，在首次布局前触发会导致 BorderPane 丢失 left 槽位（getLeft() 变 null），
        // 左侧导航不再布局、内容区占满全宽，整个界面崩塌。
        // 「进入世界」：交给启动页按 quickPlay 启动
        InstanceDetailPage.worldLauncher = this::launchInstanceWithQuickPlay;
        InstancePage.launchHook = this::launchInstance;
        navWrap.setViewOrder(-1);
    }

    /** 当前的侧栏显隐意图：动画 onFinished 前若意图已反转，就不能再把侧栏隐藏掉 */
    private boolean sidebarWanted = true;
    private javafx.animation.Timeline sidebarAnim;

    /** 在离屏场景里跑一遍 applyCss + layout，把首次显示的成本提前摊掉 */
    private void prewarm(javafx.scene.Node node) {
        try {
            if (node == null || node.getScene() != null) {
                return;
            }
            javafx.scene.layout.StackPane holder = new javafx.scene.layout.StackPane(node);
            javafx.scene.Scene off = new javafx.scene.Scene(holder, 900, 600);
            var css = MainView.class.getResource("/styles/theme.css");
            if (css != null) {
                off.getStylesheets().add(css.toExternalForm());
            }
            holder.applyCss();
            holder.resize(900, 600);
            holder.layout();
            holder.getChildren().clear();
        } catch (Exception ignored) {
        }
    }

    /** 侧栏宽度过渡：进入设置页时 212 → 0，回来时 0 → 212，内容区宽度随之平滑变化 */
    private void animateSidebar(boolean show) {
        boolean wasWanted = sidebarWanted;
        sidebarWanted = show;
        if (sidebarAnim != null) {
            sidebarAnim.stop();
            sidebarAnim = null;
        }
        double full = 212;   // 180 侧栏 + 左右各 16 的留白
        // 状态没变就不要重播入场动画：之前每次切页都会把侧栏重置到 -18px 再滑进来
        if (show && wasWanted && navIslandHost.isVisible()
                && navIslandHost.getOpacity() >= 0.99
                && Math.abs(navIslandHost.getTranslateX()) < 0.5
                && Math.abs(navIslandHost.getPrefWidth() - full) < 0.5) {
            navWrap.setVisible(true);
            navWrap.setManaged(true);
            return;
        }
        if (!show && !wasWanted && !navIslandHost.isVisible()) {
            return;
        }
        navIslandHost.setManaged(true);
        navIslandHost.setVisible(true);
        // 实例详情页曾把整个 navWrap 隐藏掉；任何一次导航都要先恢复它
        navWrap.setVisible(true);
        navWrap.setManaged(true);
        if (root.getLeft() == null) {
            root.setLeft(navIslandHost);
        }
        navIslandHost.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        navIslandHost.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);

        if (CardAnimator.isReducedMotion()) {
            navIslandHost.setPrefWidth(show ? full : 0);
            navIslandHost.setVisible(show);
            navIslandHost.setManaged(show);
            navIslandHost.setOpacity(1);
            return;
        }
        javafx.util.Duration d = javafx.util.Duration.millis(240);
        javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(d,
                        new javafx.animation.KeyValue(navIslandHost.prefWidthProperty(),
                                show ? full : 0, Motion.EASE_OUT),
                        new javafx.animation.KeyValue(navIslandHost.opacityProperty(),
                                show ? 1 : 0, Motion.EASE_OUT),
                        new javafx.animation.KeyValue(navIslandHost.translateXProperty(),
                                show ? 0 : -18, Motion.EASE_OUT)));
        if (!show) {
            timeline.setOnFinished(e -> {
                // 动画期间用户已经切回其它页面：放弃隐藏，避免"左侧空白"
                if (sidebarWanted) {
                    return;
                }
                navIslandHost.setVisible(false);
                navIslandHost.setManaged(false);
                navIslandHost.setOpacity(1);
                navIslandHost.setTranslateX(0);
            });
        } else {
            navIslandHost.setOpacity(0);
            navIslandHost.setTranslateX(-18);
        }
        sidebarAnim = timeline;
        timeline.play();
    }

    /** 打开账号页：入口是侧栏底部的账号信息区（导航栏已不再放"账号"项） */
    private void openAccountPage() {
        if (selectedNav != null) {
            selectedNav.getStyleClass().remove("selected");
            selectedNav = null;
        }
        pillSlider.setVisible(false);
        accountBar.getStyleClass().add("account-bar-selected");
        pageStack.showRoot(accountPage);
        accountPage.refresh();
        accountPage.animateRows();
        navIslandHost.setVisible(true);
        navIslandHost.setManaged(true);
        if (root.getLeft() == null) {
            root.setLeft(navIslandHost);
        }
    }

    /** 打开版本详情子页（版本卡片三条杠菜单触发） */
    /**
     * 打开实例详情页：进入时用实例自己的功能导航“顶替”左侧总导航（root.setLeft(null)），
     * 整页占满窗口宽度；返回时恢复总导航，避免两级侧栏并排。
     */
    /** 跳到「下载」页（实例管理里的「新建」用） */
    private void gotoDownloadPage() {
        if (downloadNav != null) {
            selectNav(downloadNav);
        }
    }

    /** 打开下载中心页（重复调用不会叠多层） */
    private void openDownloadCenter() {
        if (pageStack.top() instanceof DownloadCenterPage) {
            return;
        }
        pageStack.push(new DownloadCenterPage(pageStack::pop));
    }


    private void openInstanceDetail(String instanceId) {
        openInstanceDetail(instanceId, 0);
    }

    /** 打开实例详情并定位到指定分区（0 模组 / 1 资源包 / 2 地图 / 3 数据包 / 4 日志） */
    private void openInstanceDetail(String instanceId, int section) {
        this.currentDetailSection = section;
        Path gameDir = Path.of(config.getGameDir());
        root.setLeft(null);
        navWrap.setVisible(false);
        navWrap.setManaged(false);
        Runnable back = () -> {
            pageStack.pop();
            navWrap.setVisible(true);
            navWrap.setManaged(true);
            root.setLeft(navIslandHost);
        };
        pageStack.push(new InstanceDetailPage(instanceId, gameDir, config, configManager, back, section,
                (cat, inst) -> {
                    String targetId = inst;
                    int targetSection = this.currentDetailSection;
                    pageStack.pop();
                    navWrap.setVisible(true);
                    navWrap.setManaged(true);
                    if (root.getLeft() == null) {
                        root.setLeft(navIslandHost);
                    }
                    selectNav(downloadNav);
                    downloadPage.openCategory(cat, targetId);
                    downloadPage.setBackToInstance(targetId,
                            () -> openInstanceDetail(targetId, targetSection));
                }));
    }

    private void openVersionDetail(VersionInfo version) {
        pageStack.push(new VersionDetailPage(version, config, launchLog, pageStack::pop));
    }

    /**
     * 逐页截图（用于生成文档/预览图）：切换每个页面与分区，落盘为 PNG。
     * 由系统属性 acl.shoot=<目录> 触发，纯程序化操作，不依赖任何点击。
     */
    public void shootAllPages(java.nio.file.Path dir) throws Exception {
        java.nio.file.Files.createDirectories(dir);
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<Runnable> actions = new java.util.ArrayList<>();

        actions.add(() -> selectNav(launchNavRef)); names.add("01-启动");
        actions.add(() -> selectNav(instanceNavRef)); names.add("02-实例管理");

        for (var cat : ModResourcePage.Category.values()) {
            String label = switch (cat) {
                case PACK -> "03-下载-整合包";
                case MOD -> "04-下载-模组";
                case RESOURCE -> "05-下载-资源包";
                case SHADER -> "06-下载-光影";
                case DATAPACK -> "07-下载-数据包";
            };
            actions.add(() -> {
                selectNav(downloadNav);
                downloadPage.openCategory(cat, null);
            });
            names.add(label);
        }

        actions.add(() -> selectNav(settingsNav));
        names.add("08-设置-游戏设置");
        actions.add(() -> selectNav(settingsNav));
        names.add("09-设置-主题设置");

        java.util.List<String> instances = versionManager.scanLocal(
                        java.nio.file.Path.of(config.getGameDir())).stream()
                .map(VersionInfo::getId).toList();
        if (!instances.isEmpty()) {
            String first = instances.get(0);
            String[] detailNames = {"10-实例-模组", "11-实例-资源包", "12-实例-地图",
                    "13-实例-数据包", "14-实例-日志"};
            for (int i = 0; i < detailNames.length; i++) {
                final int section = i;
                actions.add(() -> openInstanceDetail(first, section));
                names.add(detailNames[i]);
            }
        }

        captureStep(dir, names, actions, 0);
    }

    private void captureStep(java.nio.file.Path dir, java.util.List<String> names,
                             java.util.List<Runnable> actions, int index) {
        if (index >= actions.size()) {
            javafx.application.Platform.exit();
            return;
        }
        actions.get(index).run();
        javafx.animation.PauseTransition wait =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(900));
        wait.setOnFinished(e -> {
            javafx.application.Platform.runLater(() -> {
                saveSnapshot(dir.resolve(names.get(index) + ".png"));
                javafx.animation.PauseTransition next =
                        new javafx.animation.PauseTransition(javafx.util.Duration.millis(350));
                next.setOnFinished(x -> captureStep(dir, names, actions, index + 1));
                next.play();
            });
        });
        wait.play();
    }

    private void saveSnapshot(java.nio.file.Path file) {
        try {
            var scene = getRoot().getScene();
            if (scene == null) {
                return;
            }
            javafx.scene.image.WritableImage img =
                    new javafx.scene.image.WritableImage((int) scene.getWidth(),
                            (int) scene.getHeight());
            scene.snapshot(img);
            int w = (int) img.getWidth();
            int h = (int) img.getHeight();
            java.awt.image.BufferedImage out =
                    new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            javafx.scene.image.PixelReader reader = img.getPixelReader();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    out.setRGB(x, y, reader.getArgb(x, y));
                }
            }
            javax.imageio.ImageIO.write(out, "png", file.toFile());
        } catch (Exception ignored) {
        }
    }

    /** 下载页箭头 → 加载器选择子页（PageStack push，顶部显示当前 MC 版本） */
    /** 打开项目版本选择页（模组 / 资源包 / 光影 / 世界 / 整合包共用） */
    private void openModVersions(String projectId, String title,
                                 ModResourcePage.Category category, String instanceId,
                                 String source) {
        if (source != null && source.contains("CurseForge")) {
            CurseProjectPage page = new CurseProjectPage(projectId, title, config,
                    instanceId, pageStack::pop);
            page.setProjectOpener((id, t2) ->
                    openModVersions(id, t2, category, instanceId, "CurseForge"));
            pageStack.push(page);
            return;
        }
        pageStack.push(new ModVersionPage(projectId, title, config, category, instanceId,
                pageStack::pop, (id, t, c, inst) ->
                        openModVersions(id, t, c, inst, "Modrinth")));
    }

    private void openLoaderSelect(VersionInfo version) {
        // 每次为新的游戏版本选加载器时从空开始，避免沿用上一次的选择
        loaderSelection.clear();
        pageStack.push(new LoaderSelectPage(config, downloadManager, versionManager,
                downloadLog, version, pageStack::pop, pageStack, this::onVersionInstalled,
                loaderSelection));
    }

    private void onVersionInstalled() {
        launchPage.refreshVersions();
        // 新装的版本要立刻出现在「实例管理」里，不能等用户手动切页
        instancePage.refresh();
    }

    /** 实例管理选中/新建/删除后联动启动页：写 lastVersion 并刷新单卡 */
    private void onInstanceSelected(String versionId) {
        config.setLastVersion(versionId);
        configManager.save(config);
        launchPage.refreshVersions();
    }

    private void onAccountChanged() {
        refreshAccountBar();
    }

    public BorderPane getRoot() {
        return root;
    }

    /** 实例图标补全：启动后台任务，完成后刷新实例列表 */
    private void startIconBackfill() {
        Thread iconFetcher = new Thread(() -> {
            try {
                Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
                // 预取当前实例的模组/资源包/光影图标，抽屉打开时直接命中缓存
                String last = config.getLastVersion();
                if (last != null && !last.isBlank()) {
                    InstanceModDrawer.prefetchIcons(gameDir.resolve("versions").resolve(last));
                }
                var missing = InstanceIconFetcher.missingIconInstances(gameDir);
                if (!missing.isEmpty()) {
                    InstanceIconFetcher.fetchMissing(gameDir, missing, n -> {
                        if (n > 0) {
                            instancePage.refresh();
                        }
                    });
                }
            } catch (Exception ignored) {
            }
        }, "instance-icon-bootstrap");
        iconFetcher.setDaemon(true);
        iconFetcher.start();
    }
}
