package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.CurseForgeClient;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.ModrinthApi;
import javafx.application.Platform;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;

/**
 * 资源下载页模板（模组 / 资源包 / 光影 / 世界共用，仿 HMCL 排版）。
 * <p>
 * 顶部操作区：搜索框 + 放大镜 + "下载到实例"ComboBox（第二行排序 / 下载源，
 * 第三行分页区）；列表区为图标 + 名称/标签 + 简介 + 下载按钮的卡片流。
 * 网络请求全部后台线程，请求期间显示 Loading 组件，失败显示红色提示 + 重试。
 * 下载目标映射（真实游戏目录结构：启动时 --gameDir 即 gameDir）：
 * 模组 → gameDir/mods，光影 → gameDir/shaderpacks，资源包 → gameDir/resourcepacks，
 * 世界 → gameDir/saves。zip 解压到目标目录，jar 直接存文件。
 */
public class ModResourcePage extends VBox {

    /** 资源分类：project_type → 目标子目录（相对 gameDir） */
    public enum Category {
        MOD("mod", "模组", "mods"),
        RESOURCE("resourcepack", "资源包", "resourcepacks"),
        SHADER("shader", "光影", "shaderpacks"),   // Modrinth 的类型名是 shader，不是 shaderpack
        DATAPACK("datapack", "数据包", "datapacks"),
        PACK("modpack", "整合包", "modpacks");

        final String projectType;
        final String title;
        final String dirName;

        Category(String projectType, String title, String dirName) {
            this.projectType = projectType;
            this.title = title;
            this.dirName = dirName;
        }

        public String projectType() { return projectType; }
        public String title() { return title; }
        public String dirName() { return dirName; }
    }

    /** 排序选项：显示名 → Modrinth index 参数 */
    private record SortOption(String label, String index) {
    }

    private static final List<SortOption> SORTS = List.of(
            new SortOption("热度", "relevance"),
            new SortOption("名称", "title"),
            new SortOption("日期", "updated"),
            new SortOption("下载量", "downloads"),
            new SortOption("作者", "author"));

    private static final int PAGE_SIZE = 20;
    private static final Pattern MC_VERSION_PATTERN =
            Pattern.compile("\\d+\\.\\d+(\\.\\d+)?");

    private static final String SOURCE_MODRINTH = "Modrinth";
    private static final String SOURCE_CURSEFORGE = "CurseForge";

    /** 通用资源条目：Modrinth 与 CurseForge 统一渲染 */
    private record ResItem(String source, String id, String slug, String title,
                           String description, String iconUrl, String rawIconUrl,
                           String author, long downloads, String dateModified,
                           List<String> categories) {
    }

    private final Category category;
    private final LauncherConfig config;
    private final java.util.function.Supplier<List<String>> instancesSupplier;
    private final String defaultInstance;
    /** CurseForge 客户端：零配置降级链（代理 → 用户Key(可选) → 公共镜像 → cfwidget） */
    private CurseForgeClient curseClient;
    private String lastKey;

    /** 目标实例变化回调（实例切换后收起"返回实例"入口） */
    private Runnable onTargetInstanceChanged;

    /** 外部指定的目标实例（从实例详情跳转过来时设置），优先于下拉框当前值 */
    private volatile String targetInstance;

    public void setOnTargetInstanceChanged(Runnable r) {
        this.onTargetInstanceChanged = r;
    }

    private final TextField searchField = new TextField();
    private final Button searchBtn = new Button();
    private final ComboBox<String> instanceBox = new ComboBox<>();

    /** 刷新下载目标下拉：实例可能在本页创建之后才安装 */
    private void syncInstanceChoices() {
        List<String> now = instancesSupplier.get();
        java.util.LinkedHashMap<String, String> unique = new java.util.LinkedHashMap<>();
        for (String name : now) {
            if (name != null && !name.isBlank()) {
                unique.putIfAbsent(name.trim().toLowerCase(java.util.Locale.ROOT), name);
            }
        }
        java.util.List<String> values = new java.util.ArrayList<>(unique.values());
        if (values.equals(instanceBox.getItems())) {
            return;
        }
        String keep = instanceBox.getValue();
        instanceBox.getItems().setAll(values);
        if (keep != null && values.contains(keep)) {
            instanceBox.setValue(keep);
        } else if (!values.isEmpty()) {
            instanceBox.setValue(values.get(0));
        }
    }

    /** 外部切页时对齐到「启动」页当前实例（下载目标默认跟随选中实例） */
    public void syncTargetInstance() {
        String current = config.getLastVersion();
        if (current != null && !current.isBlank()
                && instanceBox.getItems().contains(current)) {
            instanceBox.setValue(current);
        }
    }
    /** 「查看模组」右侧抽屉 */
    private final Button modsBtn = new Button();
    /** 「查看模组」右侧的购物车抽屉入口 */
    private final Button cartBtn = new Button();
    private final InstanceModDrawer modDrawer = new InstanceModDrawer();
    private final StackPane drawerHost = new StackPane();
    private final javafx.scene.layout.Region scrim = new javafx.scene.layout.Region();
    private final ComboBox<SortOption> sortBox = new ComboBox<>();
    private final ComboBox<String> sourceBox = new ComboBox<>();

    private final Button firstBtn = new Button("第一页");
    private final Button prevBtn = new Button("上一页");
    private final Button nextBtn = new Button("下一页");
    private final Button lastBtn = new Button("最后一页");
    private final Label pageLabel = new Label("第 1 / 共 1 页");
    private final Label statusLabel = new Label();

    private final VBox list = new VBox();
    private final ScrollPane scroll = new ScrollPane(list);
    private final StackPane loadingOverlay = new StackPane();
    private final VBox errorBox = new VBox();
    /** 失败卡片上的「切换 Modrinth」按钮（仅 CurseForge 源失败时显示） */
    private final Button switchToModrinthBtn = new Button("切换 Modrinth");

    private int page = 1;
    private long totalHits = 0;

    /** 卡片节点 properties 中存放条目唯一 key（source:id），供「已入场」去重 */
    private static final String KEY_ITEM = "acl.itemKey";
    /** 滚动停止后的补播定时器（120ms 防抖） */
    private Timeline scrollSettleTimer;

    /** 打开项目版本页的回调（带分类，决定下载落到哪个目录） */
    public interface OpenVersions {
        void open(String projectId, String title, Category category, String instanceId,
                  String source);
    }

    private final OpenVersions openVersions;

    public ModResourcePage(LauncherConfig config, Category category,
                           java.util.function.Supplier<List<String>> instancesSupplier,
                           String defaultInstance, OpenVersions openVersions) {
        this.openVersions = openVersions;
        this.config = config;
        this.category = category;
        this.instancesSupplier = instancesSupplier == null
                ? List::of : instancesSupplier;
        this.defaultInstance = defaultInstance;
        this.curseClient = new CurseForgeClient(config.getCurseForgeApiKey());
        CardAnimator.setReducedMotion(config.isReduceMotion());
        getStyleClass().add("page");
        buildUi();
    }

    private void buildUi() {
        // 第一行：搜索框 + 放大镜 + 下载到实例
        searchField.getStyleClass().add("dl-search");
        searchField.setPromptText("搜索" + category.title + "名称、作者或关键词（支持中英文）");
        searchField.setPrefWidth(340);
        searchField.setPrefHeight(34);
        searchField.setOnAction(e -> doSearch(true));
        searchBtn.getStyleClass().add("btn-secondary");
        searchBtn.setPrefSize(34, 34);
        SVGPath magnifier = new SVGPath();
        magnifier.setContent("M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 "
                + "16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16 "
                + "c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5z"
                + "m-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 "
                + "11.99 14 9.5 14z");
        magnifier.getStyleClass().add("dl-magnifier");
        searchBtn.setGraphic(magnifier);
        searchBtn.setOnAction(e -> doSearch(true));

        // 清空关键词 → 自动恢复默认列表（避免"搜不到后删字仍空白"）
        searchField.textProperty().addListener((o, oldText, newText) -> {
            if ((oldText != null && !oldText.isEmpty())
                    && (newText == null || newText.trim().isEmpty())) {
                javafx.application.Platform.runLater(() -> doSearch(true));
            }
        });

        // 刷新按钮：按当前关键词重新请求
        Button refreshBtn = new Button();
        refreshBtn.getStyleClass().add("btn-secondary");
        refreshBtn.setPrefSize(34, 34);
        refreshBtn.setTooltip(new javafx.scene.control.Tooltip("刷新"));
        SVGPath refresh = new SVGPath();
        // 环形刷新：整圈 + 右上角箭头缺口（实心，20px 下依然清晰）
        refresh.setContent("M17.65 6.35A7.96 7.96 0 0 0 12 4a8 8 0 1 0 7.73 10h-2.08"
                + "A6 6 0 1 1 12 6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z");
        refresh.getStyleClass().add("refresh-glyph");
        refreshBtn.setGraphic(refresh);
        refreshBtn.setOnAction(e -> {
            RESULT_CACHE.clear();
            doSearch(true);
        });

        Label instLabel = new Label("下载到实例");
        instLabel.getStyleClass().add("field-label");
        // 标签与其控件间距 6：HBox 间距 12 + 标签右负边距 -6 = 实际 6
        HBox.setMargin(instLabel, new Insets(0, -6, 0, 0));
        // 列表也可能含重复项（同名不同大小写），统一去重后写入
        List<String> instances = instancesSupplier.get();
        java.util.LinkedHashMap<String, String> unique = new java.util.LinkedHashMap<>();
        for (String name : instances) {
            if (name != null && !name.isBlank()) {
                unique.putIfAbsent(name.trim().toLowerCase(java.util.Locale.ROOT), name);
            }
        }
        instanceBox.getItems().setAll(unique.values());
        // 默认对齐「启动」页当前选中的实例：显式传入 > 启动页当前实例 > 列表第一个
        String preferred = defaultInstance != null && !defaultInstance.isBlank()
                ? defaultInstance
                : config.getLastVersion();
        if (preferred == null || preferred.isBlank() || !instances.contains(preferred)) {
            preferred = instances.isEmpty() ? "" : instances.get(0);
        }
        instanceBox.setValue(preferred);
        instanceBox.setPrefWidth(170);
        // 下拉里显示「Fabric 26.3」这类缩写，但值仍然是真实实例 id
        final java.nio.file.Path gd = java.nio.file.Paths.get(config.getGameDir());
        instanceBox.setConverter(new javafx.util.StringConverter<String>() {
            @Override
            public String toString(String id) {
                return id == null || id.isBlank() ? "" : InstanceLabels.title(gd, id);
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        });
        modsBtn.getStyleClass().add("btn-secondary");
        modsBtn.setText("查看" + kindLabel());
        modsBtn.setOnAction(e -> toggleModDrawer());
        cartBtn.getStyleClass().add("btn-secondary");
        cartBtn.setText("");
        javafx.scene.shape.SVGPath cartGlyph = new javafx.scene.shape.SVGPath();
        // 购物车：车斗 + 两个轮子
        cartGlyph.setContent("M 2 3.2 H 3.6 L 5.1 10.4 C 5.2 10.9 5.6 11.2 6.1 11.2 "
                + "H 12.1 C 12.6 11.2 13 10.9 13.1 10.4 L 14.3 6 H 4.5 "
                + "M 6.4 13.6 A 0.9 0.9 0 1 0 6.4 13.61 "
                + "M 11.6 13.6 A 0.9 0.9 0 1 0 11.6 13.61");
        cartGlyph.getStyleClass().add("cart-glyph");
        // 统一放进 16×16 容器居中，避免路径包围盒不同导致视觉偏心
        javafx.scene.layout.StackPane cartBox =
                new javafx.scene.layout.StackPane(cartGlyph);
        cartBox.setMinSize(16, 16);
        cartBox.setPrefSize(16, 16);
        cartBox.setMaxSize(16, 16);
        cartBox.setAlignment(Pos.CENTER);
        // 角标：显示当前分类购物车里的条目数
        Label cartBadge = new Label();
        cartBadge.getStyleClass().add("cart-badge");
        StackPane cartLayer = new StackPane(cartBox, cartBadge);
        cartLayer.setAlignment(javafx.geometry.Pos.TOP_RIGHT);
        javafx.scene.layout.StackPane.setMargin(cartBadge,
                new Insets(-6, -8, 0, 0));
        cartBtn.setGraphic(cartLayer);
        Runnable refreshBadge = () -> {
            int n = com.mclauncher.mod.ModCart.size(switch (category) {
                case RESOURCE -> com.mclauncher.mod.ModCart.RESOURCE;
                case SHADER -> com.mclauncher.mod.ModCart.SHADER;
                default -> com.mclauncher.mod.ModCart.MOD;
            });
            cartBadge.setText(n > 0 ? String.valueOf(n) : "");
            cartBadge.setVisible(n > 0);
            cartBadge.setManaged(n > 0);
        };
        refreshBadge.run();
        com.mclauncher.mod.ModCart.items(switch (category) {
            case RESOURCE -> com.mclauncher.mod.ModCart.RESOURCE;
            case SHADER -> com.mclauncher.mod.ModCart.SHADER;
            default -> com.mclauncher.mod.ModCart.MOD;
        }).addListener((javafx.collections.ListChangeListener<Object>) c -> refreshBadge.run());
        cartBtn.setTooltip(new javafx.scene.control.Tooltip("购物车"));
        cartBtn.setOnAction(e -> {
            javafx.stage.Window window = getScene() == null ? null : getScene().getWindow();
            String kind = switch (category) {
                case RESOURCE -> com.mclauncher.mod.ModCart.RESOURCE;
                case SHADER -> com.mclauncher.mod.ModCart.SHADER;
                default -> com.mclauncher.mod.ModCart.MOD;
            };
            ModCartDrawer.show(window, config, instanceBox.getValue(), kind);
        });
        // 整合包：下载后直接建成实例，不需要"下载到实例"选择，也没有已安装列表
        if (category == Category.PACK || category == Category.DATAPACK) {
            modsBtn.setVisible(false);
            modsBtn.setManaged(false);
            cartBtn.setVisible(false);
            cartBtn.setManaged(false);
            instLabel.setVisible(false);
            instLabel.setManaged(false);
            instanceBox.setVisible(false);
            instanceBox.setManaged(false);
        }
        HBox row1 = new HBox(12, searchField, searchBtn, refreshBtn, instLabel, instanceBox);
        row1.setAlignment(Pos.CENTER_LEFT);

        // 第二行：排序 + 下载源
        Label sortLabel = new Label("排序");
        sortLabel.getStyleClass().add("field-label");
        HBox.setMargin(sortLabel, new Insets(0, -6, 0, 0));
        sortBox.getItems().setAll(SORTS);
        sortBox.setValue(SORTS.get(0));
        sortBox.setCellFactory(c -> new ListCell<>() {
            @Override
            protected void updateItem(SortOption item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.label());
            }
        });
        sortBox.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(SortOption item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.label());
            }
        });

        Label srcLabel = new Label("下载源");
        srcLabel.getStyleClass().add("field-label");
        HBox.setMargin(srcLabel, new Insets(0, -6, 0, 0));
        sourceBox.getItems().addAll(SOURCE_MODRINTH, SOURCE_CURSEFORGE);
        sourceBox.setValue(SOURCE_MODRINTH);
        HBox row2 = new HBox(12, sortLabel, sortBox, srcLabel, sourceBox, modsBtn, cartBtn);
        row2.setAlignment(Pos.CENTER_LEFT);

        // 工具条透明布局容器：仅承担两行间距（12），无背景无边框；白块由各控件自身提供
        VBox toolbarBar = new VBox(12, row1, row2);
        toolbarBar.getStyleClass().add("toolbar-bar");
        toolbarBar.setMaxWidth(Double.MAX_VALUE);

        // 第三行：分页区
        firstBtn.getStyleClass().add("pager-btn");
        prevBtn.getStyleClass().add("pager-btn");
        nextBtn.getStyleClass().add("pager-btn");
        lastBtn.getStyleClass().add("pager-btn");
        firstBtn.setOnAction(e -> goToPage(1));
        prevBtn.setOnAction(e -> goToPage(page - 1));
        nextBtn.setOnAction(e -> goToPage(page + 1));
        lastBtn.setOnAction(e -> goToPage(totalPages()));
        CardAnimator.attachPagerHoverFx(firstBtn);
        CardAnimator.attachPagerHoverFx(prevBtn);
        CardAnimator.attachPagerHoverFx(nextBtn);
        CardAnimator.attachPagerHoverFx(lastBtn);
        pageLabel.getStyleClass().add("page-total-label");
        statusLabel.getStyleClass().add("hint");
        HBox pager = new HBox(8, firstBtn, prevBtn, pageLabel, nextBtn, lastBtn);
        pager.setAlignment(Pos.CENTER_LEFT);

        // 第四行：状态
        HBox statusRow = new HBox(8, pager, statusLabel);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        // 列表区
        list.setSpacing(12);
        list.setPadding(Insets.EMPTY);
        scroll.setFitToWidth(true);
        list.getStyleClass().add("dl-list");
        scroll.getStyleClass().add("dl-scroll");
        SmoothScroll.install(scroll);
        // 滚动只播一次：滚动停止 120ms 后仅对可视区新增（未入场）卡片补播
        scroll.vvalueProperty().addListener((o, ov, nv) -> scheduleScrollSettle());
        VBox.setVgrow(scroll, Priority.ALWAYS);

        // Loading 覆盖层（透明无框 .loading-container，与全局浅色主题一致）
        loadingOverlay.setAlignment(Pos.CENTER);
        loadingOverlay.setMouseTransparent(true);
        loadingOverlay.setPickOnBounds(false);
        Circle[] dots = new Circle[3];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = new Circle(4);
            dots[i].getStyleClass().add("loading-dot");
        }
        Label loadingText = new Label("Loading");
        loadingText.getStyleClass().add("loading-text");
        HBox dotsBox = new HBox(8, dots);
        dotsBox.setAlignment(Pos.CENTER);
        VBox loadingBox = new VBox(8, dotsBox, loadingText);
        loadingBox.setAlignment(Pos.CENTER);
        loadingBox.getStyleClass().add("loading-container");
        loadingOverlay.getChildren().add(loadingBox);
        loadingOverlay.setVisible(false);
        loadingOverlay.setManaged(false);
        animateDots(dots);

        // 错误提示区
        Label errorText = new Label();
        errorText.getStyleClass().add("res-error");
        errorText.setWrapText(true);
        Button retryBtn = new Button("重试");
        retryBtn.getStyleClass().add("btn-secondary");
        retryBtn.setOnAction(e -> doSearch(false));
        switchToModrinthBtn.getStyleClass().add("btn-secondary");
        switchToModrinthBtn.setOnAction(e -> sourceBox.setValue(SOURCE_MODRINTH));
        switchToModrinthBtn.setVisible(false);
        switchToModrinthBtn.setManaged(false);
        errorBox.setSpacing(10);
        errorBox.setAlignment(Pos.CENTER);
        errorBox.getChildren().addAll(errorText, retryBtn, switchToModrinthBtn);
        errorBox.setVisible(false);
        errorBox.setManaged(false);

        StackPane listArea = new StackPane(scroll, loadingOverlay, errorBox);
        VBox.setVgrow(listArea, Priority.ALWAYS);

        modDrawer.setOnCollapse(this::hideModDrawer);
        drawerHost.getChildren().add(listArea);
        drawerHost.setPickOnBounds(false);

        getChildren().addAll(toolbarBar, statusRow, drawerHost);
        setSpacing(12);
        setPadding(new Insets(16));

        sortBox.valueProperty().addListener((o, ov, nv) -> doSearch(false));
        sourceBox.valueProperty().addListener((o, ov, nv) -> onSourceChanged());
        // 展开下拉前刷新实例列表：实例可能刚被删除/新建，避免选到不存在的实例
        instanceBox.setOnShowing(e -> syncInstanceChoices());
        instanceBox.valueProperty().addListener((o, ov, nv) -> {
            if (onTargetInstanceChanged != null && ov != null && !ov.equals(nv)) {
                onTargetInstanceChanged.run();
            }
            doSearch(false);
        });

        doSearch(true);
    }

    /** 打开/关闭全局右侧「已安装模组」抽屉 */
    private void toggleModDrawer() {
        if (GlobalOverlay.isShowing(modDrawer)) {
            hideModDrawer();
            return;
        }
        String instance = instanceBox.getValue();
        if (instance == null || instance.isBlank()) {
            statusLabel.setText("请先选择一个实例");
            return;
        }
        Path dir = instanceContentDir(instance);
        modDrawer.setInstanceAsync(dir, instance, kindLabel());
        GlobalOverlay.show(modDrawer, () -> modsBtn.setText("查看" + kindLabel()));
        modsBtn.setText("收起" + kindLabel());
    }

    private void hideModDrawer() {
        GlobalOverlay.hide();
        modsBtn.setText("查看" + kindLabel());
    }

    /** 当前分类对应的中文名（用于按钮与抽屉标题） */
    private String kindLabel() {
        return switch (category) {
            case RESOURCE -> "资源包";
            case SHADER -> "光影";
            case DATAPACK -> "数据包";
            case PACK -> "整合包";
            default -> "模组";
        };
    }

    /** 当前实例里该分类内容所在目录（兼容版本隔离与非隔离） */
    private Path instanceContentDir(String instance) {
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        Path versionDir = gameDir.resolve("versions").resolve(instance);
        Path inVersion = versionDir.resolve(category.dirName);
        if (Files.isDirectory(inVersion)) {
            return inVersion;
        }
        Path inRoot = gameDir.resolve(category.dirName);
        return Files.isDirectory(inRoot) ? inRoot : inVersion;
    }

    /** 三点等宽弹跳动画（Loading 组件）：依次上下跳动，简洁克制 */
    private void animateDots(Circle[] dots) {
        for (int i = 0; i < dots.length; i++) {
            TranslateTransition tt = new TranslateTransition(Duration.millis(600), dots[i]);
            tt.setFromY(0);
            tt.setToY(-6);
            tt.setAutoReverse(true);
            tt.setCycleCount(javafx.animation.Animation.INDEFINITE);
            tt.setDelay(Duration.millis(i * 130));
            tt.play();
        }
    }

    private int totalPages() {
        long p = (totalHits + PAGE_SIZE - 1) / PAGE_SIZE;
        return p <= 0 ? 1 : (int) Math.min(p, Integer.MAX_VALUE);
    }

    /** 发起新搜索（重置到第一页）或直接搜索当前页 */
    /** 结果缓存：source|query|page|sort -> 结果（3 分钟内切回来直接命中） */
    private static final java.util.Map<String, Object[]> RESULT_CACHE =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> eldest) {
                    return size() > 200;
                }
            });
    /** 请求序号：只接受最后一次搜索的响应，防止旧结果覆盖新结果 */
    private int searchSeq;
    private static final long CACHE_TTL_MS = 3 * 60_000L;

    private String cacheKey(String query, int targetPage) {
        String sort = isCurseForgeSelected()
                ? "cf" : (sortBox.getValue() == null ? "" : sortBox.getValue().index());
        String mc = extractMcVersion(instanceBox.getValue());
        return (isCurseForgeSelected() ? "cf" : "mo") + "|" + category.name() + "|"
                + mc + "|" + query + "|" + targetPage + "|" + sort;
    }

    private void doSearch(boolean resetPage) {
        if (resetPage) {
            page = 1;
        }
        if (page < 1) {
            page = 1;
        }
        if (page > totalPages()) {
            page = totalPages();
        }
        final int seq = ++searchSeq;
        String query0 = searchField.getText().trim();
        String hitKey = cacheKey(query0, page);
        Object[] cached = RESULT_CACHE.get(hitKey);
        if (cached != null && System.currentTimeMillis() - (long) cached[2] < CACHE_TTL_MS) {
            @SuppressWarnings("unchecked")
            java.util.List<ResItem> items = (java.util.List<ResItem>) cached[0];
            totalHits = (long) cached[1];
            hideError();
            showLoading(false);
            renderHits(items);
            return;
        }
        showLoading(true);
        hideError();
        String query = searchField.getText().trim();
        String mcVersion = extractMcVersion(instanceBox.getValue());
        int targetPage = page;
        if (isCurseForgeSelected()) {
            doCurseForgeSearch(query, mcVersion, targetPage, seq);
        } else {
            doModrinthSearch(query, mcVersion, targetPage, seq);
        }
    }

    /** 中文查询先译成英文关键词（Modrinth 只认英文） */
    private String toSearchQuery(String query) {
        return com.mclauncher.download.ModSearchTranslator.translate(query);
    }

    /** Modrinth 源搜索 */
    private void doModrinthSearch(String query, String mcVersion, int targetPage, int seq) {
        String q = toSearchQuery(query);
        String index = sortBox.getValue() == null ? "relevance" : sortBox.getValue().index();
        new Thread(() -> {
            try {
                ModrinthApi.SearchResult result = ModrinthApi.search(
                        q, category.projectType(), mcVersion, index, targetPage, PAGE_SIZE);
                java.util.List<ResItem> mapped = mapModrinthHits(result.hits());
                Platform.runLater(() -> {
                    if (seq != searchSeq) {
                        return;   // 已有更新的搜索，丢弃旧响应
                    }
                    totalHits = result.totalHits();
                    page = targetPage;
                    RESULT_CACHE.put(cacheKey(query, targetPage),
                            new Object[]{mapped, totalHits, System.currentTimeMillis()});
                    renderHits(mapped);
                    showLoading(false);
                    statusLabel.setText("");
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    if (seq != searchSeq) {
                        return;
                    }
                    showLoading(false);
                    showError("请求失败：" + ex.getMessage() + "，请检查网络后重试。", false);
                    statusLabel.setText("加载失败");
                });
            }
        }, "modrinth-search").start();
    }

    /** CurseForge 源搜索：客户端内置降级链（代理 → 用户Key(可选) → 公共镜像 → cfwidget），无需用户配置 */
    private void doCurseForgeSearch(String query, String mcVersion, int targetPage, int seq) {
        final String q = toSearchQuery(query);
        new Thread(() -> {
            try {
                if (!java.util.Objects.equals(lastKey,
                        config.getCurseForgeApiKey())) {
                    lastKey = config.getCurseForgeApiKey();
                    curseClient = new CurseForgeClient(lastKey);
                }
                CurseForgeClient.SearchResult result = curseClient.search(
                        q, curseClassId(), mcVersion, null,
                        (targetPage - 1) * PAGE_SIZE, PAGE_SIZE);
                java.util.List<ResItem> mapped = mapCurseHits(result.hits());
                Platform.runLater(() -> {
                    if (seq != searchSeq) {
                        return;   // 已有更新的搜索，丢弃旧响应
                    }
                    totalHits = result.totalHits();
                    page = targetPage;
                    RESULT_CACHE.put(cacheKey(query, targetPage),
                            new Object[]{mapped, totalHits, System.currentTimeMillis()});
                    renderHits(mapped);
                    showLoading(false);
                    statusLabel.setText("");
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    if (seq != searchSeq) {
                        return;
                    }
                    showLoading(false);
                    showError("CurseForge 源暂时不可用，请重试，或切换回 Modrinth 源。", true);
                    statusLabel.setText("CurseForge 加载失败");
                });
            }
        }, "curse-search").start();
    }

    /** 切源：立刻禁用旧列表的下载按钮，清空列表后自动加载新源 */
    private void onSourceChanged() {
        disableAllDownloadButtons();
        list.getChildren().clear();
        statusLabel.setText("");
        // CurseForge 镜像的「热度」排序一次要 10 秒以上，「日期」约 3 秒：
        // 切到 CF 时若仍是热度，自动换成日期，并在状态栏说明（用户仍可手动选回热度）
        if (isCurseForgeSelected() && sortBox.getValue() != null
                && "relevance".equals(sortBox.getValue().index())) {
            for (SortOption opt : SORTS) {
                if ("updated".equals(opt.index())) {
                    sortBox.setValue(opt);
                    break;
                }
            }
            statusLabel.setText("CurseForge 源默认按最近更新排序，热门排序较慢");
        }
        doSearch(true);
    }

    /** 禁用当前列表所有卡片的下载按钮（切源瞬间防止误用旧列表下载） */
    private void disableAllDownloadButtons() {
        for (var child : list.getChildren()) {
            if (child instanceof javafx.scene.layout.HBox box) {
                for (var c : box.getChildren()) {
                    if (c instanceof Button b) {
                        b.setDisable(true);
                    }
                }
            }
        }
    }

    /** CurseForge 分类 ID：Mods=6 / Resource Packs=12 / Shader Packs=6552 / Worlds=17 */
    private String curseClassId() {
        switch (category) {
            case MOD:
                return "6";
            case RESOURCE:
                return "12";
            case SHADER:
                return "6552";
            case DATAPACK:
                return "6945";   // CurseForge: Data Packs 分类
            default:
                return "";
        }
    }

    /** CurseForge 命中 → 通用条目 */
    private List<ResItem> mapCurseHits(List<CurseForgeClient.Hit> hits) {
        List<ResItem> out = new ArrayList<>();
        for (CurseForgeClient.Hit h : hits) {
            out.add(new ResItem(SOURCE_CURSEFORGE, h.id(), h.slug(), h.title(),
                    h.description(), h.iconUrl(), "", h.author(), h.downloads(),
                    h.dateModified(), h.categories()));
        }
        return out;
    }

    /** Modrinth 命中 → 通用条目 */
    private List<ResItem> mapModrinthHits(List<ModrinthApi.Hit> hits) {
        List<ResItem> out = new ArrayList<>();
        for (ModrinthApi.Hit h : hits) {
            out.add(new ResItem(SOURCE_MODRINTH, h.projectId(), h.projectId(), h.title(),
                    h.description(), h.iconUrl(), h.rawIconUrl(), h.author(), 0,
                    "", h.categories()));
        }
        return out;
    }

    /** 当前是否选中 CurseForge 源 */
    private boolean isCurseForgeSelected() {
        String v = sourceBox.getValue();
        return v != null && v.startsWith(SOURCE_CURSEFORGE);
    }

    private void renderHits(List<ResItem> hits) {
        // 再次查询 / 切源 / 翻页：先取消旧列表与所有卡片的进行中动画，复位位移与缩放
        CardAnimator.cancelListAnimations(list);
        list.getChildren().clear();
        if (hits == null || hits.isEmpty()) {
            Label empty = new Label("没有找到相关" + category.title() + "，换个关键词试试。");
            empty.getStyleClass().add("hint");
            list.getChildren().add(empty);
        }
        // 预热前几个结果的简介，点进去时基本已命中缓存
        int warm = 0;
        for (ResItem warmItem : hits) {
            if (warm++ >= 3) {
                break;
            }
            prefetchIntro(warmItem);
        }
        List<Node> cards = new ArrayList<>();
        for (ResItem item : hits) {
            HBox card = buildCard(item);
            String key = item.source() + ":" + item.id();
            card.getProperties().put(KEY_ITEM, key);

            cards.add(card);
            list.getChildren().add(card);
        }
        // 以条目 id 记录「已入场」：滚动补播同一会话不重放
        for (Node c : cards) {
            CardAnimator.markEntered((String) c.getProperties().get(KEY_ITEM));
        }
        // 列表入场：容器先 80ms 淡入，随后按可见序号 35ms 交错、最多累加到 8 张
        // 只揭示当前视口内的卡片；其余在滚动进入视口时逐张浮现
        list.setOpacity(1);
        CardAnimator.playStaggered(cards);
        pageLabel.setText("第 " + page + " / 共 " + totalPages() + " 页");
        boolean hasPrev = page > 1;
        boolean hasNext = page < totalPages();
        firstBtn.setDisable(!hasPrev);
        prevBtn.setDisable(!hasPrev);
        nextBtn.setDisable(!hasNext);
        lastBtn.setDisable(!hasNext);
    }

    /** 滚动防抖：停止 120ms 后检查可视区，对新增（未入场）卡片补播一次入场 */
    private void scheduleScrollSettle() {
        if (CardAnimator.isReducedMotion()) {
            return;
        }
        if (scrollSettleTimer != null) {
            scrollSettleTimer.stop();
        }
        scrollSettleTimer = new Timeline(
                new KeyFrame(Duration.millis(120), e -> playScrollEntranceForVisible()));
        scrollSettleTimer.play();
    }

    /** 仅对可视区内未入场的卡片补播入场（同一条目 id 会话内只播一次） */
    private void playScrollEntranceForVisible() {
        double viewportH = scroll.getViewportBounds().getHeight();
        for (Node child : list.getChildren()) {
            if (child instanceof HBox card) {
                String key = (String) card.getProperties().get(KEY_ITEM);
                if (key == null || CardAnimator.isEntered(key)) {
                    continue;
                }
                double minY = card.getBoundsInParent().getMinY();
                double maxY = card.getBoundsInParent().getMaxY();
                if (maxY >= 0 && minY <= viewportH) {
                    CardAnimator.markEntered(key);
                    CardAnimator.playScrollEntrance(card);
                }
            }
        }
    }

    /** 资源卡片：左侧图标 + 中间名称/标签/简介 + 右侧下载按钮（未选中实例时禁用） */
    private HBox buildCard(ResItem item) {
        HBox card = new HBox(12);
        card.getStyleClass().add("res-card");
        card.setAlignment(Pos.CENTER_LEFT);

        // 左侧 56x56 圆角图标：图片异步加载，缺失/失败时显示灰色方块占位图（绝不空白）
        StackPane iconBox = new StackPane();
        iconBox.getStyleClass().add("res-icon");
        iconBox.setMinSize(56, 56);
        iconBox.setPrefSize(56, 56);
        iconBox.setMaxSize(56, 56);
        ImageView icon = new ImageView();
        icon.setUserData(item.title());
        icon.setFitWidth(56);
        icon.setFitHeight(56);
        icon.setPreserveRatio(true);
        icon.setSmooth(true);
        // 半径 10px 圆角裁剪：setArcWidth/Height 表示椭圆直径，20 -> 半径 10px，
        // 与 .res-icon 的 -fx-background-radius:10 完全一致
        Rectangle iconClip = new Rectangle(56, 56);
        iconClip.setArcWidth(20);
        iconClip.setArcHeight(20);
        icon.setClip(iconClip);
        SVGPath placeholder = new SVGPath();
        placeholder.setContent("M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 15H9l1-1 2.5 3L17 12l4 5V5c0-.55-.45-1-1-1H5c-.55 0-1 .45-1 1v10l4-4 4 4z");
        placeholder.getStyleClass().add("res-icon-placeholder");
        iconBox.getChildren().addAll(placeholder, icon);
        if (item.iconUrl() != null && !item.iconUrl().isBlank()) {
            loadIconAsync(iconBox, icon, placeholder, item.iconUrl(), item.rawIconUrl());
        }

        // 中间：名称 + 标签行 + 简介
        Label name = new Label(item.title());
        name.getStyleClass().add("res-name");
        HBox tags = new HBox(6);
        int shown = Math.min(3, item.categories().size());
        for (int i = 0; i < shown; i++) {
            Label tag = new Label(item.categories().get(i));
            tag.getStyleClass().add("res-tag");
            tags.getChildren().add(tag);
        }
        Label author = new Label(item.author() == null ? "" : item.author());
        author.getStyleClass().add("res-author");
        if (author.getText().isEmpty()) {
            author.setManaged(false);
            author.setVisible(false);
        }
        HBox tagsRow = new HBox(8, tags, author);
        tagsRow.setAlignment(Pos.CENTER_LEFT);
        Label desc = new Label(item.description() == null ? "" : item.description());
        desc.getStyleClass().add("res-desc");
        desc.setMaxWidth(520);
        desc.setWrapText(false);
        VBox info = new VBox(4, name, tagsRow, desc);
        info.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(info, Priority.ALWAYS);

        // 右侧只有一个指示箭头：整张卡可点，点进版本页
        Label arrow = new Label("›");
        arrow.getStyleClass().add("res-card-arrow");
        arrow.setMouseTransparent(true);

        card.getChildren().addAll(iconBox, info, arrow);
        card.setCursor(javafx.scene.Cursor.HAND);
        card.setOnMouseClicked(e -> openCard(item));
        // 悬停即预取中文简介：点进详情页时通常已命中缓存，介绍立即可见
        card.setOnMouseEntered(e -> prefetchIntro(item));
        CardAnimator.attachCardFx(card);
        return card;
    }

    /** 点卡片：Modrinth 进版本页；CurseForge 暂时打开网页项目页（版本接口未适配） */
    private static final java.util.Set<String> INTRO_PREFETCHED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.concurrent.ExecutorService INTRO_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "mcmod-prefetch");
                t.setDaemon(true);
                return t;
            });

    /** 后台预取 MC 百科中文简介（同一标题只取一次） */
    private static void prefetchIntro(ResItem item) {
        String title = item.title();
        if (title == null || title.isBlank() || !INTRO_PREFETCHED.add(title)) {
            return;
        }
        INTRO_POOL.submit(() -> {
            try {
                com.mclauncher.mod.McmodTranslator.chineseIntro(title);
            } catch (Exception ignored) {
            }
        });
    }

    private void openCard(ResItem item) {
        if (openVersions != null) {
            openVersions.open(item.id(), item.title(), category, currentInstance(),
                    item.source());
            return;
        }
        statusLabel.setText("无法打开详情页");
    }

    /** 是否已选中下载实例（决定下载按钮是否可用） */
    private boolean hasSelectedInstance() {
        return instanceBox.getValue() != null && !instanceBox.getValue().isBlank();
    }

    /** 后台线程加载图标：PNG 归一化地址 → 原始 icon_url（WebP），任一成功即替换占位 */
    private void loadIconAsync(StackPane iconBox, ImageView icon, SVGPath placeholder,
                               String url, String rawUrl) {
        new Thread(() -> {
            Image img = IconLoader.load(rawUrl);          // webp 优先：绝大多数图标只有这个地址可用
            if (img == null) {
                img = IconLoader.load(url);               // 兼容确实存在 PNG 的项目
            }
            if (img != null) {
                applyIcon(icon, placeholder, img);
            } else {
                // 完全没有图标的项目：用首字母占位，而不是一块空白
                String title = icon.getUserData() == null ? "" : icon.getUserData().toString();
                Platform.runLater(() -> showInitial(iconBox, title));
            }
        }, "icon-load").start();
    }

    private void showInitial(StackPane iconBox, String title) {
        for (javafx.scene.Node n : iconBox.getChildren()) {
            if (n instanceof SVGPath svg) {
                svg.setVisible(false);
                svg.setManaged(false);
            }
        }
        Label letter = new Label(title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase());
        letter.getStyleClass().add("res-icon-letter");
        if (!iconBox.getChildren().contains(letter)) {
            iconBox.getChildren().add(letter);
        }
    }

    /** JavaFX Image 直接解码（仅支持 PNG/JPEG 等，WebP 会 isError 返回 null） */
    private Image tryLoadJavaFx(String url) {
        try (InputStream in = new URL(url).openStream()) {
            Image img = new Image(in);
            return (img != null && !img.isError()) ? img : null;
        } catch (Exception ex) {
            System.err.println("[ModResourcePage] JavaFX 加载失败: " + url + " -> " + ex);
            return null;
        }
    }

    /** 使用 ImageIO（含 TwelveMonkeys WebP 插件）解码并转为 JavaFX Image */
    private Image decodeViaImageIO(String url) {
        try (InputStream in = new URL(url).openStream()) {
            BufferedImage bf = ImageIO.read(in);
            if (bf == null) {
                System.err.println("[ModResourcePage] ImageIO 无法解码: " + url);
                return null;
            }
            int w = bf.getWidth(), h = bf.getHeight();
            WritableImage wi = new WritableImage(w, h);
            int[] argb = bf.getRGB(0, 0, w, h, null, 0, w);
            wi.getPixelWriter().setPixels(0, 0, w, h,
                    PixelFormat.getIntArgbInstance(), IntBuffer.wrap(argb), w);
            return wi;
        } catch (Exception ex) {
            System.err.println("[ModResourcePage] ImageIO 解码失败: " + url + " -> " + ex);
            return null;
        }
    }

    private void applyIcon(ImageView icon, SVGPath placeholder, Image img) {
        Platform.runLater(() -> {
            icon.setImage(img);
            placeholder.setVisible(false);
            placeholder.setManaged(false);
        });
    }

    /** 点击下载：按源分发（Modrinth 走现有直链流程；CurseForge 走零配置客户端 + Task 进度回调） */
    private void startDownload(ResItem item, Button btn) {
        if (btn.isDisable()) {
            return;
        }
        btn.setDisable(true);
        btn.setText("下载中…");
        // 图标区替换为进度环，进度变化由各源回调驱动（300ms 线性插值追上真实值）
        CardAnimator.showProgressRing(btn);
        if (SOURCE_MODRINTH.equals(item.source())) {
            startModrinthDownload(item, btn);
        } else {
            startCurseDownload(item, btn);
        }
    }

    /** Modrinth 下载：版本直链 → 下载中心任务 → 解压/落盘 */
    private void startModrinthDownload(ResItem item, Button btn) {
        statusLabel.setText("正在获取 " + item.title() + " 下载地址...");
        DownloadCenter.start(item.title(), "Modrinth · 解析下载地址", task -> {
            try {
                // 跟随「下载到实例」的 MC 版本，别把 26.2 的构建塞进 26.3 的实例
                ModrinthApi.DownloadFile df = ModrinthApi.latestReleaseFileFor(item.id(),
                        extractMcVersion(instanceBox.getValue()), instanceLoader());
                if (df == null || df.url() == null || df.url().isBlank()) {
                    throw new java.io.IOException("该项目暂无可用下载文件");
                }
                Path dir = targetDir();
                Files.createDirectories(dir);
                String filename = sanitizeFilename(df.filename());
                Path file = dir.resolve(filename);
                task.setSubtitle("Modrinth · " + filename);
                DownloadCenter.download(df.url(), file, task, ModrinthApi.USER_AGENT);
                if (task.isCancelled()) {
                    return;
                }
                Platform.runLater(() -> finishDownload(file, filename, btn));
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    CardAnimator.resetDownloadFx(btn);
                    btn.setText("下载");
                    statusLabel.setText("下载失败：" + ex.getMessage());
                });
                throw new RuntimeException(ex.getMessage(), ex);
            }
        });
    }

    /** CurseForge 下载：走零配置降级客户端，Task.updateProgress 回传进度，全程后台线程不卡 UI */
    private void startCurseDownload(ResItem item, Button btn) {
        String input = item.slug() != null && !item.slug().isBlank() ? item.slug() : item.id();
        String mcVersion = extractMcVersion(instanceBox.getValue());
        Path dir = targetDir();
        Task<Path> task = new Task<>() {
            @Override
            protected Path call() throws Exception {
                return curseClient.downloadBySlugOrUrl(input, mcVersion, null, dir,
                        (msg, frac) -> updateProgress(frac, 1.0));
            }
        };
        task.progressProperty().addListener((o, ov, nv) -> {
            double p = nv.doubleValue();
            statusLabel.setText("正在下载 " + item.title() + "：" + (int) (p * 100) + "%");
            // 进度环：300ms 线性插值追上真实值（不卡顿、不闪烁）
            CardAnimator.updateDownloadProgress(btn, p);
        });
        task.setOnSucceeded(e -> {
            Path file = task.getValue();
            finishDownload(file, file.getFileName().toString(), btn);
        });
        task.setOnFailed(e -> {
            Platform.runLater(() -> {
                btn.setDisable(false);
                CardAnimator.resetDownloadFx(btn);
                btn.setText("下载");
                statusLabel.setText("下载失败：" + (task.getException() == null
                        ? "未知错误" : task.getException().getMessage()));
            });
        });
        new Thread(task).start();
    }

    /** 下载完成统一处理：zip 解压 / 直接落盘，并恢复按钮 */
    private void finishDownload(Path file, String filename, Button btn) {
        boolean zipped = file.toString().toLowerCase(Locale.ROOT).endsWith(".zip");
        boolean unzipFailed = false;
        if (zipped) {
            try {
                Path dir = targetDir();
                unzipTo(file, dir);
            } catch (Exception ex) {
                unzipFailed = true;
            }
        }
        boolean finalZipped = zipped;
        boolean finalFailed = unzipFailed;
        Path dir = targetDir();
        Platform.runLater(() -> {
            btn.setDisable(false);
            // 完成反馈：移除进度环、文字变绿、1.05 缩放一次再回落
            CardAnimator.finishDownloadFx(btn);
            btn.setText("已下载");
            if (finalZipped && !finalFailed) {
                statusLabel.setText("已下载并解压：" + filename + " → " + dir);
            } else {
                statusLabel.setText("已下载：" + filename + " → " + dir);
            }
        });
    }

    /** 目标目录：真实结构 gameDir 下的分类子目录 */
    /**
     * 下载目标目录：优先写进「下载到实例」里选中的那个实例（versions/<id>/<mods|resourcepacks|…>），
     * 没选实例时才退回全局目录。之前一律写全局目录，装完在实例里根本看不到。
     */
    private Path targetDir() {
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        String target = targetInstance != null && !targetInstance.isBlank()
                ? targetInstance : instanceBox.getValue();
        if (target == null || target.isBlank()) {
            // 下拉未选中时退回"当前实例"，否则会静默写进全局 mods，用户以为没下载
            target = config.getLastVersion();
        }
        if (target != null && !target.isBlank()) {
            Path instanceDir = gameDir.resolve("versions").resolve(target);
            if (java.nio.file.Files.isDirectory(instanceDir)) {
                Path dir = instanceDir.resolve(category.dirName());
                trace("targetDir -> " + dir);
                return dir;
            }
            trace("targetDir: versions/" + target + " 不存在，退回全局");
        }
        Path global = gameDir.resolve(category.dirName());
        trace("targetDir -> " + global + "（target=" + target + "）");
        return global;
    }

    /** 直链下载到本地文件 */
    private void downloadFile(String urlStr, Path target) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(60_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", ModrinthApi.USER_AGENT);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = conn.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** zip 解压到目标目录（含路径穿越防护：跳过 .. 前缀条目） */
    private void unzipTo(Path zip, Path destDir) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name == null || name.startsWith("..")
                        || name.replace('\\', '/').contains("../")) {
                    continue;
                }
                Path out = destDir.resolve(name).normalize();
                if (!out.startsWith(destDir.normalize())) {
                    continue;
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(zis, out, StandardCopyOption.REPLACE_EXISTING);
                }
                zis.closeEntry();
            }
        }
    }

    private static void trace(String line) {
        try {
            Files.writeString(com.mclauncher.CachePaths.root().resolve("net.log"),
                    System.currentTimeMillis() + " MODDIR " + line + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    /** 当前目标实例的加载器（fabric/forge/neoforge/quilt），判断不出来返回 null */
    private String instanceLoader() {
        String id = instanceBox.getValue();
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            Path json = Paths.get(config.getGameDir()).toAbsolutePath()
                    .resolve("versions").resolve(id).resolve(id + ".json");
            String text = Files.readString(json);
            String lower = text.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("net.fabricmc:fabric-loader")) {
                return "fabric";
            }
            if (lower.contains("net.neoforged")) {
                return "neoforge";
            }
            if (lower.contains("net.minecraftforge:forge")) {
                return "forge";
            }
            if (lower.contains("org.quiltmc:quilt-loader")) {
                return "quilt";
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 从实例 ID 提取 Minecraft 主版本号；无法解析返回 null（请求时省略 versions facet） */
    private String extractMcVersion(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return null;
        }
        // 优先用实例 json 的 inheritsFrom（fabric-loader-0.19.2-1.21.8 这类 id 才不会误取 0.19.2）
        try {
            String resolved = com.mclauncher.version.LoaderInstaller.resolveMinecraftVersion(
                    Paths.get(config.getGameDir()), instanceId);
            if (resolved != null && !resolved.isBlank()) {
                return resolved;
            }
        } catch (Exception ignored) {
        }
        Matcher m = MC_VERSION_PATTERN.matcher(instanceId);
        String last = null;
        while (m.find()) {
            last = m.group();
        }
        return last;
    }

    /** 文件名安全化：去除路径分隔与非法字符 */
    private String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) {
            return "download.zip";
        }
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void showLoading(boolean show) {
        loadingOverlay.setVisible(show);
        loadingOverlay.setManaged(show);
        // 加载期间隐藏旧列表，避免残留卡片带出边框
        scroll.setOpacity(show ? 0 : 1);
    }

    private void showError(String message, boolean showSwitch) {
        Label text = (Label) errorBox.getChildren().get(0);
        text.setText(message);
        switchToModrinthBtn.setVisible(showSwitch);
        switchToModrinthBtn.setManaged(showSwitch);
        errorBox.setVisible(true);
        errorBox.setManaged(true);
    }

    private void hideError() {
        errorBox.setVisible(false);
        errorBox.setManaged(false);
    }

    private void goToPage(int target) {
        if (target < 1) {
            return;
        }
        int max = totalPages();
        if (target > max) {
            return;
        }
        page = target;
        doSearch(false);
    }

    /** 供父页（DownloadPage）切换分类时刷新状态 */
    /** 当前生效的实例：以下拉框为准，其次才是外部跳转传入的值 */
    private String currentInstance() {
        String boxed = instanceBox.getValue();
        if (boxed != null && !boxed.isBlank()) {
            return boxed;
        }
        return targetInstance;
    }

    /** 外部跳转时指定目标实例（例如从实例详情点「下载」） */
    public void selectInstance(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return;
        }
        this.targetInstance = instanceId;
        // 去重：外部跳转与下拉自身都可能加入同一个名字，导致出现两个 "26.3"
        instanceBox.getItems().removeIf(v -> v != null && v.trim().equalsIgnoreCase(instanceId.trim()));
        instanceBox.getItems().add(0, instanceId);
        instanceBox.setValue(instanceId);
    }

    public void refreshOnShow() {
        if (list.getChildren().isEmpty() && !loadingOverlay.isVisible() && !errorBox.isVisible()) {
            doSearch(false);
        }
    }
}
