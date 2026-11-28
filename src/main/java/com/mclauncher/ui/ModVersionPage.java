package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.ModrinthApi;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * 模组版本选择页（参照 HMCL 的“先选版本再下载”）：
 * 上方是项目信息与前置模组提示，中间是全部版本列表，右下角是下载按钮。
 * 点击前置模组会再推入同一页面，形成“依赖链”。
 */
public class ModVersionPage extends VBox {

    private final String projectId;
    private final String initialTitle;
    private final LauncherConfig config;
    private final ModResourcePage.Category category;
    private final Runnable onBack;
    private final DepOpener openProject;
    /** 打开本页时所处的实例（决定“已安装”判定与下载落点） */
    private final String instanceId;

    /** 打开另一个项目（前置模组）的版本页 */
    public interface DepOpener {
        void open(String projectId, String title, ModResourcePage.Category category,
                  String instanceId);
    }

    private final Label titleLabel = new Label();
    private final StackPane modIcon = new StackPane();
    private final javafx.scene.layout.FlowPane tagRow =
            new javafx.scene.layout.FlowPane(6, 6);
    private final HBox links = new HBox(10);
    /** 默认只列正式版；勾选后包含测试版 */
    /** 是否显示快照/预发布版对应的游戏版本分组（默认关闭） */
    private final javafx.scene.control.CheckBox showSnapshots =
            new javafx.scene.control.CheckBox("包含快照");
    private final javafx.scene.control.CheckBox showTest =
            new javafx.scene.control.CheckBox("包含测试版");
    private List<ModrinthApi.ModVersion> allVersions = new ArrayList<>();
    private ModrinthApi.Project projectInfo;
    private ScrollPane versionScroll;
    private final Label subLabel = new Label();
    private final Label statusLabel = new Label();
    private final VBox depBox = new VBox(8);
    private final VBox versionList = new VBox(8);
    private final Button downloadBtn = new Button("下载");
    /** 加入购物车按钮（状态随购物车变化） */
    private Button addToCartBtn;
    private Runnable refreshCartButton;

    private ModrinthApi.ModVersion selected;
    private final List<HBox> rows = new ArrayList<>();

    public ModVersionPage(String projectId, String initialTitle, LauncherConfig config,
                          ModResourcePage.Category category, String instanceId,
                          Runnable onBack, DepOpener openProject) {
        this.instanceId = instanceId;
        this.category = category;
        this.projectId = projectId;
        this.initialTitle = initialTitle == null ? projectId : initialTitle;
        this.config = config;
        this.onBack = onBack;
        this.openProject = openProject;

        getStyleClass().add("page");
        setPadding(new Insets(16, 18, 14, 18));
        setSpacing(14);
        buildUi();
        load();
    }

    private void buildUi() {
        // 返回：只保留符号，单独一行放在模组信息上方，不再混进信息栏
        Node backRow = DetailUi.backButton(onBack);

        titleLabel.setText(initialTitle);
        titleLabel.getStyleClass().add("mod-detail-title");
        subLabel.setText("正在加载版本…");
        subLabel.getStyleClass().add("hint");
        subLabel.setWrapText(true);
        subLabel.setMaxWidth(560);

        modIcon.getStyleClass().add("mod-detail-icon");
        // 图标加载完成前先用首字母顶住，避免出现一块空白
        Label initial = new Label(initialTitle.isEmpty() ? "?" : initialTitle.substring(0, 1).toUpperCase());
        initial.getStyleClass().add("mod-detail-initial");
        modIcon.getChildren().add(initial);
        modIcon.setMinSize(52, 52);
        modIcon.setPrefSize(52, 52);
        modIcon.setMaxSize(52, 52);

        tagRow.setAlignment(Pos.CENTER_LEFT);
        links.setAlignment(Pos.CENTER_RIGHT);
        links.setMinWidth(Region.USE_PREF_SIZE);   // 链接不被标题挤到省略号
        VBox headText = new VBox(4, titleLabel, tagRow, subLabel);
        headText.setAlignment(Pos.CENTER_LEFT);
        headText.setMaxWidth(470);

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        statusLabel.getStyleClass().add("hint");

        showTest.getStyleClass().add("ver-filter");
        showTest.setMinWidth(Region.USE_PREF_SIZE);   // 别被链接挤成“包含…”
        showTest.setOnAction(e -> renderVersions(allVersions));
        showSnapshots.getStyleClass().add("ver-filter");
        showSnapshots.setMinWidth(Region.USE_PREF_SIZE);
        showSnapshots.setOnAction(e -> renderVersions(allVersions));
        // 加入购物车：放在「包含快照」左侧；加入后变成对勾并禁用
        Button addToCart = new Button("加入购物车");
        addToCart.getStyleClass().add("btn-secondary");
        Runnable refreshCartState = () -> {
            ModrinthApi.Project project = projectInfo;
            boolean inCart = project != null && com.mclauncher.mod.ModCart.items(cartKind()).stream()
                    .anyMatch(i -> i.projectId().equals(project.id()));
            javafx.scene.shape.SVGPath glyph = new javafx.scene.shape.SVGPath();
            if (inCart) {
                glyph.setContent("M 3.5 3.5 L 12.5 12.5 M 12.5 3.5 L 3.5 12.5");
                glyph.getStyleClass().add("ver-cart-check-muted");
                addToCart.setText("移除购物车");
                addToCart.setDisable(false);
            } else {
                glyph.setContent("M 8 3 V 13 M 3 8 H 13");
                glyph.getStyleClass().add("ver-cart-plus");
                addToCart.setText("加入购物车");
                addToCart.setDisable(false);
            }
            addToCart.setGraphic(glyph);
        };
        this.addToCartBtn = addToCart;
        this.refreshCartButton = refreshCartState;
        refreshCartState.run();
        addToCart.setOnAction(e -> {
            ModrinthApi.Project project = projectInfo;
            if (project == null) {
                return;
            }
            var cart = com.mclauncher.mod.ModCart.items(cartKind());
            var existing = cart.stream()
                    .filter(i -> project.id().equals(i.projectId())).findFirst().orElse(null);
            if (existing != null) {
                cart.remove(existing);
            } else {
                cart.add(new com.mclauncher.mod.ModCart.Item(
                        project.id(), project.slug() == null ? project.id() : project.slug(),
                        project.title(), project.iconUrl(),
                        project.categories() == null ? List.of() : project.categories()));
            }
            refreshCartState.run();
        });
        HBox rightSide = new HBox(10, addToCart, showSnapshots, showTest, links);
        rightSide.setAlignment(Pos.CENTER_RIGHT);

        HBox headerTop = new HBox(12, modIcon, headText, sp);
        headerTop.setAlignment(Pos.CENTER_LEFT);
        headerTop.setMinWidth(0);
        HBox headerBottom = new HBox(10, rightSide);
        headerBottom.setAlignment(Pos.CENTER_RIGHT);
        VBox header = new VBox(8, headerTop, headerBottom);
        header.setFillWidth(true);
        header.setMinWidth(0);

        depBox.getStyleClass().add("dep-banner");
        depBox.setVisible(false);
        depBox.setManaged(false);

        versionList.setFillWidth(true);
        versionList.setSpacing(10);
        // 底部留出悬浮下载按钮的高度，避免最后一行被按钮压住
        versionList.setPadding(new Insets(0, 0, 76, 0));
        // 前置卡片与版本列表放进同一个滚动容器：往下翻时前置区随之滚走，不再固定占位
        VBox scrollContent = new VBox(10, depBox, versionList);
        scrollContent.setFillWidth(true);
        depBox.setPadding(new Insets(0, 0, 4, 0));
        ScrollPane scroll = new ScrollPane(scrollContent);
        versionScroll = scroll;
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().add("inst-scroll");

        downloadBtn.getStyleClass().add("mod-download-fab");
        downloadBtn.setDisable(true);
        // 未选中版本时下载按钮完全隐藏（不是灰着占位）
        downloadBtn.setVisible(false);
        downloadBtn.setManaged(false);
        SVGPath dl = new SVGPath();
        dl.setContent("M 8 2 L 8 13 M 3 8 L 8 14 L 13 8 M 2 17 L 14 17");
        dl.getStyleClass().add("mod-download-fab-icon");
        downloadBtn.setGraphic(dl);
        downloadBtn.setOnAction(e -> downloadSelected());

        StackPane stack = new StackPane(scroll, downloadBtn);
        stack.setAlignment(downloadBtn, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(downloadBtn, new Insets(0, 16, 16, 0));
        SmoothScroll.install(scroll);
        VBox.setVgrow(stack, Priority.ALWAYS);

        getChildren().addAll(backRow, header, stack);
        setSpacing(10);
    }

    {
        // 下载完成后自动刷新依赖状态："已安装"不会一直停留在旧状态
        final java.lang.ref.WeakReference<ModVersionPage> ref =
                new java.lang.ref.WeakReference<>(this);
        com.mclauncher.download.DownloadCenter.onFinished(task -> {
            ModVersionPage page = ref.get();
            if (page == null) {
                return;
            }
            javafx.application.Platform.runLater(page::refreshDependencies);
        });
    }

    /** 重新拉取当前版本的前置安装状态（多次下载完成合并成一次刷新） */
    private javafx.animation.PauseTransition depRefreshDelay;

    private void refreshDependencies() {
        if (depRefreshDelay == null) {
            depRefreshDelay = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(250));
            depRefreshDelay.setOnFinished(e -> {
                lastDepVersionId = null;
                installedIdsCache = null;
                if (selected != null) {
                    showDependencies(selected);
                } else if (!allVersions.isEmpty()) {
                    showDependencies(allVersions.get(0));
                }
            });
        }
        depRefreshDelay.playFromStart();
    }

    private void load() {
        new Thread(() -> {
            try {
                // 项目信息与版本列表互不依赖：并行请求，耗时从 a+b 降到 max(a,b)
                var projectFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return ModrinthApi.project(projectId);
                    } catch (Exception e) {
                        return null;
                    }
                });
                var versionsFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return ModrinthApi.versions(projectId);
                    } catch (Exception e) {
                        return java.util.Collections.<ModrinthApi.ModVersion>emptyList();
                    }
                });
                ModrinthApi.Project project = projectFuture.join();
                List<ModrinthApi.ModVersion> versions = versionsFuture.join();
                Platform.runLater(() -> {
                    applyProject(project);
                    allVersions = new ArrayList<>(versions);
                    renderVersions(allVersions);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    subLabel.setText("加载失败：" + ex.getMessage());
                    statusLabel.setText("请返回重试");
                });
            }
        }, "mod-versions").start();
    }

    /** 加载器名单：用于从 game_versions 里剔除掉，只留游戏版本号 */
    private static final java.util.Set<String> LOADERS = java.util.Set.of(
            "fabric", "forge", "neoforge", "quilt", "liteloader", "rift", "modloader");

    private void renderVersions(List<ModrinthApi.ModVersion> all) {
        allVersions = all;
        versionList.getChildren().clear();
        rows.clear();

        // 默认只保留 release；若整个项目一个正式版都没有，则退回显示全部并提示，
        // 避免出现“明明有版本却一片空白”
        List<ModrinthApi.ModVersion> versions = all;
        if (!showTest.isSelected()) {
            List<ModrinthApi.ModVersion> releases = all.stream()
                    .filter(v -> "release".equals(v.versionType()))
                    .toList();
            if (!releases.isEmpty()) {
                versions = releases;
            } else if (!all.isEmpty()) {
                statusLabel.setText("该项目暂无正式版，已显示全部版本");
            }
        }

        if (versions.isEmpty()) {
            Label empty = new Label("这个项目没有可下载的版本");
            empty.getStyleClass().add("hint");
            versionList.getChildren().add(empty);
            return;
        }
        subLabel.setText(subLabel.getText() + " · 共 " + versions.size() + " 个版本");

        // 先按游戏版本分组（新版本在上），每组默认折叠。
        // 一个文件常常同时声明多个兼容版本（如 1.21.6 / 1.21.7 / 1.21.8），
        // 必须分别进各自的分组，否则靠后的版本会“消失”。
        Map<String, List<ModrinthApi.ModVersion>> byGame = new LinkedHashMap<>();
        for (ModrinthApi.ModVersion v : versions) {
            List<String> keys = gameVersionKeys(v);
            for (String key : keys) {
                if (!showSnapshots.isSelected() && isSnapshotGameVersion(key)) {
                    continue;   // 默认不展示 20w46a、1.21.6-pre1 这类快照/预发布分组
                }
                byGame.computeIfAbsent(key, k -> new ArrayList<>()).add(v);
            }
        }
        if (byGame.isEmpty()) {
            Label empty = new Label(showSnapshots.isSelected()
                    ? "这个项目没有可下载的版本"
                    : "该项目只有快照/预发布版，勾选「包含快照」查看");
            empty.getStyleClass().add("hint");
            versionList.getChildren().add(empty);
            return;
        }
        List<String> keys = new ArrayList<>(byGame.keySet());
        keys.sort((a, b) -> com.mclauncher.version.VersionComparator.INSTANCE.compare(b, a));
        List<Node> groups = new ArrayList<>();
        for (String gv : keys) {
            Node group = buildGroup(gv, byGame.get(gv));
            groups.add(group);
            versionList.getChildren().add(group);
        }

        // 未选择具体版本时，也把最新版本的前置列表展示出来（必要在上，可选在下）
        try {
            showDependencies(versions.get(0));
        } catch (Exception ignored) {
        }
        versionList.setOpacity(1);
        CardAnimator.playStaggered(groups);
    }


    /** 20w46a / 1.21.6-pre1 / 1.21.6-rc1 / 1.21.6-SNAPSHOT 等非正式版游戏版本 */
    private static boolean isSnapshotGameVersion(String gv) {
        if (gv == null || gv.isBlank()) {
            return false;
        }
        String v = gv.trim().toLowerCase(java.util.Locale.ROOT);
        if (v.matches("[0-9]{2}w[0-9]{2}[a-z]")) {
            return true;   // 20w46a
        }
        return v.contains("-pre") || v.contains("-rc") || v.contains("snapshot")
                || v.contains("-alpha") || v.contains("-beta");
    }

    /**
     * 分组入场：轻微上移 + 微放大（0.98→1）+ 淡入，30ms 交错，最多 10 组。
     * 只做一次、只动画前 10 组，其余直接可见——保证"有动效但不拖”。
     */
    private void playGroupEntrance(List<Node> groups) {
        if (CardAnimator.isReducedMotion()) {
            for (Node g : groups) {
                g.setOpacity(1);
                g.setTranslateY(0);
                g.setScaleX(1);
                g.setScaleY(1);
            }
            return;
        }
        int index = 0;
        for (Node g : groups) {
            if (index >= 10) {
                g.setOpacity(1);
                g.setTranslateY(0);
                g.setScaleX(1);
                g.setScaleY(1);
                continue;
            }
            g.setOpacity(0);
            g.setTranslateY(10);
            g.setScaleX(0.985);
            g.setScaleY(0.985);
            javafx.util.Duration d = javafx.util.Duration.millis(210);
            javafx.animation.Interpolator ease =
                    javafx.animation.Interpolator.SPLINE(0.25, 0.1, 0.25, 1.0);
            javafx.animation.ParallelTransition pt = new javafx.animation.ParallelTransition(
                    new javafx.animation.FadeTransition(d, g),
                    new javafx.animation.TranslateTransition(d, g),
                    new javafx.animation.ScaleTransition(d, g));
            ((javafx.animation.FadeTransition) pt.getChildren().get(0)).setToValue(1);
            ((javafx.animation.TranslateTransition) pt.getChildren().get(1)).setToY(0);
            ((javafx.animation.ScaleTransition) pt.getChildren().get(2)).setToX(1);
            ((javafx.animation.ScaleTransition) pt.getChildren().get(2)).setToY(1);
            for (javafx.animation.Animation a : pt.getChildren()) {
                ((javafx.animation.Transition) a).setInterpolator(ease);
            }
            pt.setDelay(javafx.util.Duration.millis(index * 30L));
            pt.play();
            index++;
        }
    }

    /** 简单判断是否为英文简介（ASCII 占比高且含拉丁字母） */
    private static boolean looksEnglish(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        int ascii = 0;
        int latin = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < 128) {
                ascii++;
            }
            if (ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z') {
                latin++;
            }
        }
        return ascii * 10 > text.length() * 9 && latin > 8;
    }

    /** 头部项目信息：图标、名称、标签（分类 + 加载器）、简介、外部链接 */
    private void applyProject(ModrinthApi.Project project) {
        this.projectInfo = project;
        if (refreshCartButton != null) {
            refreshCartButton.run();
        }
        titleLabel.setText(project.title());
        subLabel.setText(project.description());
        // 英文简介：尝试用 MC 百科补一条中文简介（后台请求，不阻塞页面）
        if (looksEnglish(project.description())) {
            final String query = project.title();
            new Thread(() -> {
                var zh = com.mclauncher.mod.McmodTranslator.chineseIntro(query);
                zh.ifPresent(text -> javafx.application.Platform.runLater(() -> {
                    if (projectInfo != project) {
                        return;
                    }
                    Label zhLabel = new Label("MC 百科：" + text);
                    zhLabel.getStyleClass().add("mod-desc-zh");
                    zhLabel.setWrapText(true);
                    zhLabel.setMaxWidth(560);
                    javafx.scene.layout.VBox parent =
                            (javafx.scene.layout.VBox) subLabel.getParent();
                    int idx = parent.getChildren().indexOf(subLabel);
                    if (idx >= 0 && parent.getChildren().size() <= idx + 1
                            || (idx >= 0 && !(parent.getChildren().get(idx + 1) instanceof Label l
                                    && l.getStyleClass().contains("mod-desc-zh")))) {
                        parent.getChildren().add(idx + 1, zhLabel);
                    }
                }));
            }, "mcmod-translate").start();
        }

        // 图标联网加载放到后台：之前在 FX 线程同步读图会卡住整页 0.5~1s，
        // 表现为“点进来先卡一下”，同时把入场动画的起点也拖没了
        final String iconUrl = project.iconUrl();
        final String fallbackUrl = "https://cdn.modrinth.com/data/" + project.id() + "/icon.png";
        new Thread(() -> {
            javafx.scene.image.Image loaded = IconLoader.load(iconUrl);
            if (loaded == null) {
                loaded = IconLoader.load(fallbackUrl);
            }
            if (loaded == null) {
                return;
            }
            final javafx.scene.image.Image img = loaded;
            javafx.application.Platform.runLater(() -> {
                modIcon.getChildren().clear();   // 没有图标时保留首字母占位
                javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(img);
                view.setFitWidth(52);
                view.setFitHeight(52);
                view.setPreserveRatio(true);
                javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(52, 52);
                clip.setArcWidth(16);
                clip.setArcHeight(16);
                view.setClip(clip);
                modIcon.getChildren().add(view);
            });
        }, "mod-icon").start();

        tagRow.getChildren().clear();
        for (String c : project.categories()) {
            tagRow.getChildren().add(DetailUi.chip(categoryLabel(c), null));
        }
        for (String l : project.loaders()) {
            tagRow.getChildren().add(DetailUi.chip(loaderName(l), "mod-tag-mod-tag-loader"));
        }

        links.getChildren().clear();
        links.getChildren().addAll(
                DetailUi.linkButton("MC 百科", "https://search.mcmod.cn/s?key="
                        + java.net.URLEncoder.encode(project.title(), java.nio.charset.StandardCharsets.UTF_8)),
                DetailUi.linkButton("Modrinth", "https://modrinth.com/mod/" + project.slug()));
    }



    /** 常用分类的中文显示；未知分类原样返回 */
    private static String categoryLabel(String c) {
        return switch (c.toLowerCase()) {
            case "optimization" -> "优化";
            case "decoration" -> "装饰";
            case "adventure" -> "冒险";
            case "utility" -> "实用";
            case "storage" -> "存储";
            case "library" -> "前置库";
            case "worldgen" -> "世界生成";
            case "equipment" -> "装备";
            case "magic" -> "魔法";
            case "technology" -> "科技";
            case "mobs" -> "生物";
            case "food" -> "食物";
            case "api" -> "API";
            default -> c;
        };
    }

    /** 该文件声明支持的全部游戏版本（去掉加载器 / Client / Server 标签） */
    private static List<String> gameVersionKeys(ModrinthApi.ModVersion v) {
        List<String> keys = new ArrayList<>();
        for (String g : v.gameVersions()) {
            String lower = g.toLowerCase();
            if (LOADERS.contains(lower) || "client".equals(lower) || "server".equals(lower)) {
                continue;
            }
            if (!keys.contains(g)) {
                keys.add(g);
            }
        }
        if (keys.isEmpty()) {
            keys.add("其他");
        }
        return keys;
    }

    private static String loaderName(String id) {
        return switch (id.toLowerCase()) {
            case "fabric" -> "Fabric";
            case "forge" -> "Forge";
            case "neoforge" -> "NeoForge";
            case "quilt" -> "Quilt";
            case "liteloader" -> "LiteLoader";
            default -> id;
        };
    }

    /** 一个可折叠的游戏版本组；展开后按加载器分类，正式版排在测试版前面 */
    private Node buildGroup(String gameVersion, List<ModrinthApi.ModVersion> versions) {
        Map<String, List<ModrinthApi.ModVersion>> byLoader = new LinkedHashMap<>();
        for (ModrinthApi.ModVersion v : versions) {
            String loader = v.loaders().isEmpty() ? "通用" : loaderName(v.loaders().get(0));
            byLoader.computeIfAbsent(loader, k -> new ArrayList<>()).add(v);
        }
        List<Node> loaderGroups = new ArrayList<>();
        for (Map.Entry<String, List<ModrinthApi.ModVersion>> entry : byLoader.entrySet()) {
            loaderGroups.add(buildLoaderGroup(entry.getKey(), entry.getValue()));
        }
        return DetailUi.versionGroup(gameVersion, loaderGroups, null);
    }

    private Node buildLoaderGroup(String loader, List<ModrinthApi.ModVersion> versions) {
        List<ModrinthApi.ModVersion> list = new ArrayList<>(versions);
        list.sort((a, b) -> {
            int ra = "release".equals(a.versionType()) ? 0 : 1;
            int rb = "release".equals(b.versionType()) ? 0 : 1;
            if (ra != rb) {
                return ra - rb;
            }
            return com.mclauncher.version.VersionComparator.INSTANCE.compare(
                    b.versionNumber(), a.versionNumber());
        });
        List<Node> fileRows = new ArrayList<>();
        for (ModrinthApi.ModVersion v : list) {
            HBox row = buildRow(v);
            rows.add(row);
            fileRows.add(row);
        }
        return DetailUi.loaderGroup(loader, fileRows);
    }


    private HBox buildRow(ModrinthApi.ModVersion v) {
        boolean release = "release".equals(v.versionType());
        String date = v.datePublished() != null && v.datePublished().length() >= 10
                ? v.datePublished().substring(0, 10) : "";
        String meta = date.isEmpty() ? formatSize(v.fileSize())
                : date + " · " + formatSize(v.fileSize());
        final HBox[] ref = new HBox[1];
        HBox row = DetailUi.fileRow(v.versionNumber(), release ? "正式版" : "测试版",
                release, meta, null, r -> ref[0] = r);
        row.setOnMouseClicked(e -> select(v, row));
        return row;
    }


    private List<String> chips(ModrinthApi.ModVersion v) {
        List<String> out = new ArrayList<>();
        if (!v.loaders().isEmpty()) {
            out.add(String.join(" / ", v.loaders()));
        }
        if (!v.gameVersions().isEmpty()) {
            out.add(String.join(", ", v.gameVersions().subList(0,
                    Math.min(3, v.gameVersions().size()))));
        }
        if (v.versionType() != null && !v.versionType().isBlank()) {
            out.add(v.versionType());
        }
        return out;
    }

    private void select(ModrinthApi.ModVersion v, HBox row) {
        // 再点一次已选中的版本 = 取消选择（下载按钮随之隐藏）
        if (selected != null && selected.id().equals(v.id())) {
            selected = null;
            row.getStyleClass().remove("selected");
            downloadBtn.setDisable(true);
            downloadBtn.setVisible(false);
            downloadBtn.setManaged(false);
            statusLabel.setText("");
            depBox.getChildren().clear();
            depBox.setVisible(false);
            depBox.setManaged(false);
            depSeq++;   // 丢弃还在路上的前置加载结果
            return;
        }
        selected = v;
        for (HBox r : rows) {
            r.getStyleClass().remove("selected");
        }
        row.getStyleClass().add("selected");
        downloadBtn.setDisable(false);
        downloadBtn.setVisible(true);
        downloadBtn.setManaged(true);
        statusLabel.setText(v.fileName() == null ? "" : v.fileName());
        showDependencies(v);
    }

    /** 选中态变化时自增，用于丢弃过期的前置加载结果 */
    private int depSeq;

    private ModrinthApi.Project loadProjectSafe(ModrinthApi.Dep dep) {
        try {
            return ModrinthApi.project(dep.projectId());
        } catch (Exception e) {
            return new ModrinthApi.Project(dep.projectId(), dep.projectId(),
                    dep.projectId(), "无法读取项目信息，点击仍可进入版本页", null,
                    List.of(), List.of());
        }
    }

    /**
     * 前置模组：只展示 required。
     * 先并行读取全部前置的项目信息，读完再一次性生成卡片（顺序与依赖数组一致），
     * 因此不会出现“AANobbMI / 正在读取…”这种半成品卡片。
     */
    private String lastDepVersionId;
    private java.util.Set<String> installedIdsCache;
    private long installedIdsCacheAt;

    private void showDependencies(ModrinthApi.ModVersion v) {
        if (v.id() != null && v.id().equals(lastDepVersionId)
                && depBox.isVisible()) {
            return;   // 同一版本已展示过，避免重复请求
        }
        lastDepVersionId = v.id();
        int seq = ++depSeq;
        depBox.getChildren().clear();
        depBox.setVisible(false);
        depBox.setManaged(false);

        List<ModrinthApi.Dep> required = v.dependencies().stream()
                .filter(d -> "required".equals(d.type()) && d.projectId() != null
                        && !d.projectId().isBlank())
                .toList();
        List<ModrinthApi.Dep> optional = v.dependencies().stream()
                .filter(d -> "optional".equals(d.type()) && d.projectId() != null
                        && !d.projectId().isBlank())
                .toList();
        if (required.isEmpty() && optional.isEmpty()) {
            return;
        }
        // 先给一个占位，别让界面空着等网络
        Label loading = new Label("正在读取前置模组…");
        loading.getStyleClass().add("dep-tip");
        depBox.getChildren().setAll(loading);
        depBox.setVisible(true);
        depBox.setManaged(true);

        new Thread(() -> {
            // 一次批量请求取回全部前置项目信息（逐个项目请求会让前置区转好几秒）
            List<ModrinthApi.Project> reqProjects = new ArrayList<>();
            List<ModrinthApi.Project> optProjects = new ArrayList<>();
            java.util.List<String> allIds = new ArrayList<>();
            for (ModrinthApi.Dep d : required) {
                allIds.add(d.projectId());
            }
            for (ModrinthApi.Dep d : optional) {
                allIds.add(d.projectId());
            }
            java.util.Map<String, ModrinthApi.Project> map = java.util.Map.of();
            try {
                map = ModrinthApi.projectsByIds(allIds);
            } catch (Exception ignored) {
            }
            for (ModrinthApi.Dep dep : required) {
                ModrinthApi.Project p = map.get(dep.projectId());
                reqProjects.add(p != null ? p : loadProjectSafe(dep));
            }
            for (ModrinthApi.Dep dep : optional) {
                ModrinthApi.Project p = map.get(dep.projectId());
                optProjects.add(p != null ? p : loadProjectSafe(dep));
            }
            Platform.runLater(() -> {
                if (seq != depSeq) {
                    return; // 已切换版本，丢弃过期结果
                }
                // 移除"正在读取…"占位，再放真实卡片
                depBox.getChildren().clear();
                // 必要前置：无论是否已安装都展示，已安装的加标记
                if (!reqProjects.isEmpty()) {
                    int installed = 0;
                    for (ModrinthApi.Project project : reqProjects) {
                        if (isDependencyInstalled(project)) {
                            installed++;
                        }
                    }
                    String inst = instanceId != null && !instanceId.isBlank()
                            ? instanceId : config.getLastVersion();
                    Label tip = new Label((installed >= reqProjects.size()
                            ? "必要前置（已全部安装）"
                            : "必要前置（缺少 " + (reqProjects.size() - installed) + " 个）")
                            + (inst == null || inst.isBlank() ? "" : " · 检测实例 " + inst));
                    tip.getStyleClass().add("dep-tip");
                    depBox.getChildren().add(tip);
                    java.util.List<ModrinthApi.Project> missingReq =
                            new java.util.ArrayList<>();
                    for (ModrinthApi.Project project : reqProjects) {
                        boolean ok = isDependencyInstalled(project);
                        if (!ok) {
                            missingReq.add(project);
                        }
                        depBox.getChildren().add(buildDepCard(project, false, ok));
                    }
                    if (!missingReq.isEmpty()) {
                        Button installAll = new Button("全部安装缺失前置");
                        installAll.getStyleClass().add("btn-primary");
                        installAll.setStyle("-fx-font-size: 12px; -fx-padding: 6 12 6 12;");
                        installAll.setOnAction(e -> installMissingDeps(missingReq));
                        depBox.getChildren().add(installAll);
                    }
                }
                if (!optProjects.isEmpty()) {
                    Label optionalTip = new Label("可选前置（不装也能运行，装了功能更完整）");
                    optionalTip.getStyleClass().add("dep-tip-optional");
                    depBox.getChildren().add(optionalTip);
                    for (ModrinthApi.Project project : optProjects) {
                        depBox.getChildren().add(
                                buildDepCard(project, true, isDependencyInstalled(project)));
                    }
                }
                depBox.setVisible(true);
                depBox.setManaged(true);
            });
        }, "dep-load").start();
    }

    /** 下载落点：优先当前实例的 versions/<id>/<folder>，没有实例才退回全局 */
    private Path installDir(String folder) {
        Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
        String instance = instanceId != null && !instanceId.isBlank()
                ? instanceId : config.getLastVersion();
        if (instance != null && !instance.isBlank()) {
            Path instanceDir = gameDir.resolve("versions").resolve(instance);
            if (Files.isDirectory(instanceDir)) {
                return instanceDir.resolve(folder);
            }
        }
        // 没有实例时不再默默写到全局目录：只有明确选择"不隔离"才允许
        if ("global".equalsIgnoreCase(config.getIsolationPolicy())) {
            return gameDir.resolve(folder);
        }
        throw new IllegalStateException("请先在启动页选择一个实例，再下载");
    }

    /** 前置是否已装在本地 mods 目录：按 slug / 标题匹配文件名（忽略大小写与连字符） */
    /** 把缺失的必要前置一次性加入下载中心 */
    private void installMissingDeps(java.util.List<ModrinthApi.Project> projects) {
        String target = instanceId != null && !instanceId.isBlank()
                ? instanceId : config.getLastVersion();
        String mc = com.mclauncher.ui.ModCartDrawer.extractMcVersion(target);
        String loader = com.mclauncher.ui.ModCartDrawer.loaderOf(config, target);
        Path targetDir = installDir("mods");
        new Thread(() -> {
            int queued = 0;
            for (ModrinthApi.Project project : projects) {
                try {
                    var file = ModrinthApi.latestReleaseFileFor(project.id(), mc, loader);
                    if (file == null) {
                        continue;
                    }
                    queued++;
                    com.mclauncher.download.DownloadCenter.start(
                            project.title(), "前置 · " + file.filename(), task -> {
                                Path dest = targetDir.resolve(file.filename());
                                com.mclauncher.download.DownloadCenter.downloadAuto(
                                        ModrinthApi.rewriteCdn(file.url()), file.url(),
                                        dest, task, "ACL/1.0.0");
                            });
                } catch (Exception ignored) {
                }
            }
            int total = queued;
            javafx.application.Platform.runLater(() -> {
                if (total > 0) {
                    com.mclauncher.ui.Toast.show(this, "已加入下载中心：" + total + " 个前置");
                } else {
                    com.mclauncher.ui.Toast.show(this, "没有找到可下载的前置版本");
                }
            });
        }, "dep-install").start();
    }

    private boolean isDependencyInstalled(ModrinthApi.Project project) {
        Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
        String version = instanceId != null && !instanceId.isBlank()
                ? instanceId : config.getLastVersion();
        java.util.List<Path> dirs = new java.util.ArrayList<>();
        dirs.add(gameDir.resolve("mods"));
        if (version != null && !version.isBlank()) {
            dirs.add(gameDir.resolve("versions").resolve(version).resolve("mods"));
        }
        // 读 jar 内真实 mod id（带 5 秒缓存，避免每个前置都重新解压扫描一遍）
        if (installedIdsCache == null
                || System.currentTimeMillis() - installedIdsCacheAt > 5000) {
            java.util.Set<String> scan = new java.util.HashSet<>();
            for (String raw : com.mclauncher.mod.InstalledMods.ids(dirs.toArray(new Path[0]))) {
                scan.add(normalize(raw));
            }
            installedIdsCache = scan;
            installedIdsCacheAt = System.currentTimeMillis();
        }
        java.util.Set<String> ids = installedIdsCache;
        com.mclauncher.AuditLog.write("depcheck", "instance=" + version
                + " mods=" + ids.size() + " project=" + project.slug());
        String id = normalize(project.id());
        String slug = normalize(project.slug());
        String title = normalize(project.title());
        for (String candidate : new String[]{id, slug, title}) {
            if (candidate.isEmpty()) {
                continue;
            }
            // 只做精确匹配：双向包含会把 "reeses-sodium-options" 误判成已装（内含 sodium）
            if (ids.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(java.util.Locale.ROOT)
                .replace("-", "").replace("_", "").replace(" ", "");
    }

    /** 前置模组卡片：图标 + 名称 + 简介，整张卡可点，点了进它的版本页 */
    private Node buildDepCard(ModrinthApi.Project project, boolean optional,
                              boolean installed) {
        StackPane iconBox = new StackPane();
        iconBox.getStyleClass().add("dep-card-icon");
        iconBox.setMinSize(40, 40);
        iconBox.setPrefSize(40, 40);
        iconBox.setMaxSize(40, 40);

        Label initial = new Label(project.title().isEmpty() ? "?" : project.title().substring(0, 1));
        initial.getStyleClass().add("dep-card-initial");
        iconBox.getChildren().add(initial);

        // 图标异步加载：失败时先显示首字母，加载成功后补上，避免网络抖动就永久变成字母
        final javafx.scene.layout.StackPane box = iconBox;
        new Thread(() -> {
            javafx.scene.image.Image icon = IconLoader.load(project.iconUrl());
            if (icon == null) {
                icon = IconLoader.load(
                        "https://cdn.modrinth.com/data/" + project.id() + "/icon.png");
            }
            if (icon == null) {
                return;
            }
            final javafx.scene.image.Image loaded = icon;
            javafx.application.Platform.runLater(() -> {
                if (box.getChildren().size() > 1) {
                    return;   // 已经补过图
                }
                javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(loaded);
                view.setFitWidth(40);
                view.setFitHeight(40);
                view.setPreserveRatio(true);
                javafx.scene.shape.Rectangle clip =
                        new javafx.scene.shape.Rectangle(40, 40);
                clip.setArcWidth(12);
                clip.setArcHeight(12);
                view.setClip(clip);
                // 用图片整体替换首字母占位，避免字母叠在图标上
                box.getChildren().setAll(view);
            });
        }, "dep-icon").start();

        Label title = new Label(project.title());
        title.getStyleClass().add("dep-card-title");
        javafx.scene.Node titleNode = title;
        if (installed) {
            Label badge = new Label("已安装");
            badge.getStyleClass().add("dep-card-installed");
            javafx.scene.layout.HBox titleRow = new javafx.scene.layout.HBox(6, title, badge);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            titleNode = titleRow;
        }
        Label desc = new Label(project.description());
        desc.getStyleClass().add("dep-card-desc");
        desc.setWrapText(true);
        desc.setMaxHeight(34);
        VBox text = new VBox(3, titleNode, desc);
        HBox.setHgrow(text, Priority.ALWAYS);

        Label arrow = new Label("›");
        arrow.getStyleClass().add("dep-card-arrow");

        HBox card = new HBox(12, iconBox, text, arrow);
        card.setAlignment(Pos.CENTER_LEFT);
        if (optional) {
            card.getStyleClass().add("dep-card-optional");
        }
        card.getStyleClass().add("dep-card");
        if (installed) {
            card.getStyleClass().add("dep-installed");
        }
        card.setOnMouseClicked(e -> {
            if (openProject != null) {
                openProject.open(project.id(), project.title(), category, instanceId);
            }
        });
        return card;
    }

    private void downloadSelected() {
        if (selected == null || selected.fileUrl() == null) {
            return;
        }
        if (category == ModResourcePage.Category.DATAPACK) {
            downloadDatapack();
            return;
        }
        String folder = category == null ? "mods" : category.dirName;
        // 真正点击「下载」的是这个页面；必须写进当前实例的目录，否则用户以为没下载
        Path dir;
        try {
            dir = installDir(folder);
        } catch (IllegalStateException ex) {
            statusLabel.setText(ex.getMessage());
            return;
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
        }
        Path target = dir.resolve(selected.fileName());
        String label = titleLabel.getText() + " " + selected.versionNumber();
        downloadBtn.setDisable(true);
        String cover = projectInfo == null ? null : projectInfo.iconUrl();
        DownloadCenter.start(label, "Modrinth · " + selected.fileName(), cover, task -> {
            DownloadCenter.downloadAuto(ModrinthApi.rewriteCdn(selected.fileUrl()),
                    selected.fileUrl(), target, task, ModrinthApi.USER_AGENT);
            // 整合包下载完后直接导入成实例（会自动装对应加载器）
            if (category == ModResourcePage.Category.PACK) {
                task.setSubtitle("正在安装整合包…");
                try {
                    var result = com.mclauncher.mod.ModpackImporter.importZip(
                            target, Path.of(config.getGameDir()),
                            (msg, pct) -> {
                                task.setSubtitle(msg);
                                if (pct >= 0) {
                                    task.setProgress(pct);
                                }
                            });
                    task.setSubtitle("已创建实例：" + result.instanceId());
                    InstanceIconFetcher.applyIconUrl(cover, result.instanceDir());
                } catch (Exception ex) {
                    throw new java.io.IOException("整合包安装失败：" + ex.getMessage(), ex);
                }
            }
        });
        statusLabel.setText(category == ModResourcePage.Category.PACK
                ? "已加入下载：下载完成后会自动创建实例"
                : "已加入下载：" + selected.fileName());
    }

    /** 数据包：先选目标存档，再下载到临时文件并按 HMCL 规则安装进该存档 */
    private void downloadDatapack() {
        Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
        // 存档可能在游戏根目录，也可能在版本隔离目录 versions/<id>/saves
        java.util.Map<String, Path> worldDirs = new java.util.LinkedHashMap<>();
        Path rootSaves = gameDir.resolve("saves");
        if (Files.isDirectory(rootSaves)) {
            try (var stream = Files.list(rootSaves)) {
                stream.filter(Files::isDirectory).sorted()
                        .forEach(p -> worldDirs.put(p.getFileName().toString(), p));
            } catch (Exception ignored) {
            }
        }
        Path versionsDir = gameDir.resolve("versions");
        if (Files.isDirectory(versionsDir)) {
            try (var stream = Files.list(versionsDir)) {
                for (Path versionDir : stream.filter(Files::isDirectory).toList()) {
                    Path saves = versionDir.resolve("saves");
                    if (!Files.isDirectory(saves)) {
                        continue;
                    }
                    try (var inner = Files.list(saves)) {
                        for (Path world : inner.filter(Files::isDirectory).toList()) {
                            worldDirs.put(versionDir.getFileName() + " / "
                                    + world.getFileName(), world);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (worldDirs.isEmpty()) {
            statusLabel.setText("还没有存档，先在游戏里创建一个世界再装数据包");
            return;
        }
        java.util.List<String> worlds = new java.util.ArrayList<>(worldDirs.keySet());
        String world = pickWorld(worlds);
        if (world == null) {
            return;
        }
        Path worldDir = worldDirs.get(world);
        Path tempDir = gameDir.resolve(".cache");
        try {
            Files.createDirectories(tempDir);
        } catch (Exception ignored) {
        }
        Path tempFile = tempDir.resolve(selected.fileName());
        String label = titleLabel.getText() + " " + selected.versionNumber();
        String cover = projectInfo == null ? null : projectInfo.iconUrl();
        downloadBtn.setDisable(true);
        DownloadCenter.start(label, "Modrinth · " + selected.fileName(), cover, task -> {
            DownloadCenter.downloadAuto(ModrinthApi.rewriteCdn(selected.fileUrl()),
                    selected.fileUrl(), tempFile, task, ModrinthApi.USER_AGENT);
            task.setSubtitle("正在安装到存档 " + world + " …");
            try {
                com.mclauncher.mod.DatapackInstaller.install(tempFile, worldDir);
                Files.deleteIfExists(tempFile);
            } catch (Exception ex) {
                throw new java.io.IOException("数据包安装失败：" + ex.getMessage(), ex);
            }
        });
        statusLabel.setText("已加入下载：将装入存档「" + world + "」");
    }

    /** 目标存档选择：应用风格弹窗（不用系统 ChoiceDialog） */
    private String pickWorld(java.util.List<String> worlds) {
        javafx.stage.Stage stage = new javafx.stage.Stage();
        stage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        stage.initStyle(javafx.stage.StageStyle.TRANSPARENT);
        if (getScene() != null) {
            stage.initOwner(getScene().getWindow());
        }

        Label title = new Label("选择目标存档");
        title.getStyleClass().add("dialog-title");
        Label hint = new Label("数据包只对选中的存档生效");
        hint.getStyleClass().add("dialog-subtitle");

        VBox list = new VBox(6);
        String[] chosen = {worlds.isEmpty() ? null : worlds.get(0)};
        final HBox[] selectedRow = new HBox[1];
        for (String name : worlds) {
            javafx.scene.shape.Circle dot = new javafx.scene.shape.Circle(6);
            dot.getStyleClass().add("world-pick-dot");
            Label label = new Label(name);
            label.getStyleClass().add("world-pick-name");
            javafx.scene.layout.Region sp = new javafx.scene.layout.Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            Label check = new Label("✓");
            check.getStyleClass().add("world-pick-check");
            check.setVisible(false);
            HBox row = new HBox(10, dot, label, sp, check);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("world-pick-row");
            row.setOnMouseClicked(e -> {
                if (selectedRow[0] != null) {
                    selectedRow[0].getStyleClass().remove("selected");
                    for (javafx.scene.Node n : selectedRow[0].getChildren()) {
                        if (n instanceof Label l && l.getText().equals("✓")) {
                            l.setVisible(false);
                        }
                    }
                }
                selectedRow[0] = row;
                row.getStyleClass().add("selected");
                check.setVisible(true);
                chosen[0] = name;
            });
            list.getChildren().add(row);
            if (selectedRow[0] == null) {
                selectedRow[0] = row;
                row.getStyleClass().add("selected");
                check.setVisible(true);
            }
        }
        javafx.scene.control.ScrollPane scroll =
                new javafx.scene.control.ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(Math.min(220, worlds.size() * 40 + 8));
        scroll.getStyleClass().add("inst-scroll");

        javafx.scene.control.Button cancel = new javafx.scene.control.Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> {
            chosen[0] = null;
            stage.close();
        });
        javafx.scene.control.Button ok = new javafx.scene.control.Button("确定");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> stage.close());
        javafx.scene.layout.Region sp = new javafx.scene.layout.Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        HBox footer = new HBox(8, sp, cancel, ok);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(12, title, hint, scroll, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new javafx.geometry.Insets(22, 24, 18, 24));
        card.setPrefWidth(420);
        card.setMaxWidth(420);

        javafx.scene.layout.StackPane root = new javafx.scene.layout.StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new javafx.geometry.Insets(16));
        ThemeManager.applyTo(root);
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        scene.getStylesheets().add(
                ModVersionPage.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
        return chosen[0];
    }

    private String cartKind() {
        return category == null ? com.mclauncher.mod.ModCart.MOD : category.projectType();
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0) {
            return "";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.0f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / 1024.0 / 1024);
    }
}
