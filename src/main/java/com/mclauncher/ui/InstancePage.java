package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.version.VersionInfo;
import com.mclauncher.version.VersionManager;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.Node;
import javafx.scene.control.Label;
import java.io.File;
import javafx.stage.FileChooser;
import javafx.scene.shape.Rectangle;
import javafx.scene.image.ImageView;
import javafx.scene.image.Image;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.geometry.Side;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Text;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * 实例管理页（参考 PCL / HMCL 实例管理）：
 * 展示全部本地版本/实例（版本名、类型、大小、更新时间），支持
 * 选择（联动启动页）、新建（复制模板）、删除、复制。
 */
public class InstancePage extends VBox {

    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final VersionManager versionManager;
    /** 实例选择/新建/删除后回调（MainView 注入：写 lastVersion + 刷新启动页单卡） */
    private final Consumer<String> onInstanceChanged;
    /** 打开实例详情页（MainView 注入：push 新页面） */
    private final Consumer<String> onOpenDetail;

    private final VBox list = new VBox();
    private ScrollPane instanceScroll;
    private final Label statusLabel = new Label();
    private String selectedId = "";
    /** 批量管理模式 */
    private boolean managing;
    private final java.util.Set<String> checked = new java.util.LinkedHashSet<>();
    private Button manageBtn;
    private HBox manageActions;
    private Label manageCount;
    /** 当前打开的实例菜单：同一时刻只允许一个 */
    private ContextMenu openMenu;

    /** MainView 注入：直接启动指定实例（测试游戏） */
    public static volatile java.util.function.Consumer<String> launchHook;
    /** 双击判定：按实例 id 记录，避免刷新重建卡片后丢失计时 */
    private String lastClickId = "";
    private long lastClickAt;

    /** 「新建」按钮跳转下载页的回调 */
    private final Runnable onNewInstance;
    /** 打开回收站 */

    public InstancePage(LauncherConfig config, ConfigManager configManager,
                        VersionManager versionManager,
                        Consumer<String> onInstanceChanged,
                        Consumer<String> onOpenDetail,
                        Runnable onNewInstance,
                        Runnable ignoredOpenTrash) {
        StatusAutoHide.install(statusLabel);
        this.onNewInstance = onNewInstance;
        this.config = config;
        this.configManager = configManager;
        this.versionManager = versionManager;
        this.onInstanceChanged = onInstanceChanged;
        this.onOpenDetail = onOpenDetail;

        getStyleClass().add("page");
        buildUi();
    }

    private void buildUi() {
        Text title = new Text("实例管理");
        title.getStyleClass().add("page-title");
        statusLabel.getStyleClass().add("hint");

        list.getStyleClass().add("instance-list");
        ScrollPane scroll = new ScrollPane(list);
        instanceScroll = scroll;
        SmoothScroll.install(scroll);
        scroll.setFitToWidth(true);
        scroll.setVbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().addAll("panel-card");
        StackPane listWrapper = UiUtils.wrapWithShadow(scroll, 16);
        VBox.setVgrow(listWrapper, Priority.ALWAYS);

        Button newBtn = new Button("新建");
        newBtn.getStyleClass().addAll("btn-primary", "tool-primary");
        javafx.scene.shape.SVGPath plus = new javafx.scene.shape.SVGPath();
        plus.setContent("M 10 5 L 10 15 M 5 10 L 15 10");
        plus.getStyleClass().add("tool-primary-glyph");
        newBtn.setGraphic(plus);
        newBtn.setGraphicTextGap(6);
        newBtn.setOnAction(e -> {
            if (onNewInstance != null) {
                onNewInstance.run();
            } else {
                createInstance();
            }
        });

        statusLabel.visibleProperty().bind(statusLabel.textProperty().isNotEmpty());
        statusLabel.managedProperty().bind(statusLabel.visibleProperty());
        manageBtn = new Button("管理");
        manageBtn.getStyleClass().add("tool-btn");
        javafx.scene.shape.SVGPath manageIcon = new javafx.scene.shape.SVGPath();
        manageIcon.setContent("M 3 5.5 L 4.6 7 M 3 10.5 L 4.6 12 M 3 15.5 L 4.6 17 "
                + "M 7.5 5.5 L 17 5.5 M 7.5 10.5 L 17 10.5 M 7.5 15.5 L 17 15.5");
        manageIcon.getStyleClass().add("tool-btn-glyph");
        manageBtn.setGraphic(manageIcon);
        manageBtn.setGraphicTextGap(6);
        manageBtn.setOnAction(e -> {
            if (managing) {
                exitManageMode();
            } else {
                enterManageMode();
            }
        });

        Button selectAll = new Button("全选");
        selectAll.getStyleClass().add("tunnel-action");
        selectAll.setOnAction(e -> {
            checked.clear();
            for (Node n : list.getChildren()) {
                Object id = n.getProperties().get("instanceId");
                if (id != null) {
                    checked.add(id.toString());
                }
            }
            refresh();
        });
        Button deleteChecked = new Button("删除所选");
        deleteChecked.getStyleClass().add("tunnel-action");
        deleteChecked.getStyleClass().add("text-danger");
        deleteChecked.setOnAction(e -> deleteCheckedInstances());
        Button cancelManage = new Button("取消");
        cancelManage.getStyleClass().add("tunnel-action");
        cancelManage.setOnAction(e -> exitManageMode());
        manageCount = new Label();
        manageCount.getStyleClass().add("instance-manage-count");
        manageActions = new HBox(8, selectAll, deleteChecked, cancelManage, manageCount);
        manageActions.setAlignment(Pos.CENTER_LEFT);
        manageActions.setVisible(false);
        manageActions.setManaged(false);

        HBox toolbar = new HBox(8, newBtn, manageBtn, manageActions, statusLabel);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(title, toolbar, listWrapper);
        // 直接拖入 .zip / .mrpack 即可安装（右下角出现下载图标提示）
        com.mclauncher.ui.ModpackDropZone.install(this,
                Paths.get(config.getGameDir()).toAbsolutePath(), f -> refresh());
        setSpacing(12);
        setPadding(new Insets(24));
    }

    /** 导入本地整合包（.mrpack / .zip），解析与解压在下载中心里跑 */
    private void importModpack() {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("选择整合包");
        chooser.getExtensionFilters().addAll(
                new javafx.stage.FileChooser.ExtensionFilter("整合包 (*.mrpack, *.zip)",
                        "*.mrpack", "*.zip"),
                new javafx.stage.FileChooser.ExtensionFilter("所有文件", "*.*"));
        java.io.File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        statusLabel.setText("正在导入整合包：" + file.getName());

        com.mclauncher.download.DownloadCenter.TaskItem task =
                com.mclauncher.download.DownloadCenter.start("导入整合包 " + file.getName(),
                        "准备中…", t -> {
                            var result = com.mclauncher.mod.ModpackImporter.importZip(
                                    file.toPath(), gameDir,
                                    (msg, pct) -> {
                                        t.setSubtitle(msg);
                                        if (pct >= 0) {
                                            t.setProgress(pct);
                                        }
                                    });
                            t.setSubtitle("已导入：" + result.instanceId());
                        });
        task.stateProperty().addListener((obs, o, now) -> {
            if (now == com.mclauncher.download.DownloadCenter.State.DONE) {
                javafx.application.Platform.runLater(() -> {
                    statusLabel.setText("整合包已导入，可在列表中查看");
                    refresh();
                });
            } else if (now == com.mclauncher.download.DownloadCenter.State.FAILED) {
                javafx.application.Platform.runLater(() ->
                        statusLabel.setText("导入失败：" + task.subtitleProperty().get()));
            }
        });
    }

    /** 刷新实例列表（导航切换时由 MainView 调用） */
    public void refresh() {
        // 列表构建（读目录、算体积、读图标）全部放后台，切换导航不再卡 UI
        selectedId = config.getLastVersion() == null ? "" : config.getLastVersion();
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        if (refreshing) {
            refreshQueued = true;
            return;
        }
        refreshing = true;
        Thread worker = new Thread(() -> {
            java.util.List<HBox> cards = new java.util.ArrayList<>();
            try {
                List<VersionInfo> versions = versionManager.scanLocal(gameDir);
                for (VersionInfo v : versions) {
                    cards.add(buildInstanceCard(gameDir, v));
                }
            } catch (Exception ignored) {
            }
            javafx.application.Platform.runLater(() -> {
                try {
                list.getChildren().clear();
                if (cards.isEmpty()) {
                    list.getChildren().add(new Label("本地暂无实例，请到「下载」页安装版本。"));
                } else {
                    // 插入前先隐藏，避免"先看到卡片、随后才开始动画"
                    if (!CardAnimator.isReducedMotion()) {
                        for (javafx.scene.Node card : cards) {
                            card.setOpacity(0);
                            card.setTranslateY(0);
                        }
                    }
                    list.getChildren().addAll(cards);
                }
                if (instanceScroll != null) {
                    instanceScroll.setVvalue(0);
                }
                // 错峰淡入：按列表顺序每张间隔 50ms，不做位移
                javafx.animation.PauseTransition delay =
                        new javafx.animation.PauseTransition(javafx.util.Duration.millis(40));
                delay.setOnFinished(e -> staggeredFade(
                        new java.util.ArrayList<>(list.getChildren())));
                delay.play();
                statusLabel.setText("");
                } finally {
                    refreshing = false;
                }
                if (refreshQueued) {
                    refreshQueued = false;
                    refresh();
                }
            });
        }, "instance-refresh");
        worker.setDaemon(true);
        worker.start();
    }

    /** 防止刷新期间重复触发（导航快速往返） */
    private volatile boolean refreshing;
    private volatile boolean refreshQueued;


    /** 读取实例 json 的 inheritsFrom（没有返回 null） */
    private static String inheritedParentOf(Path versionDir, String id) {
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

    /** 该原版底包是否只被正在删除的实例使用 */
    private static boolean onlyUsedByInstance(Path gameDir, String parentId, String deletingId) {
        Path versions = gameDir.resolve("versions");
        if (!Files.isDirectory(versions)) {
            return false;
        }
        try (var stream = Files.list(versions)) {
            for (Path dir : stream.toList()) {
                String id = dir.getFileName().toString();
                if (id.equals(parentId) || id.equals(deletingId)) {
                    continue;
                }
                String parent = inheritedParentOf(dir, id);
                if (parentId.equals(parent)) {
                    return false;
                }
            }
        } catch (Exception ignored) {
        }
        return true;
    }

    /** 删除实例后，把只因它存在的原版底包一并移入回收站 */
    /** 记录 实例 → 加载器 → 原版 的继承链 */
    private java.util.List<String> collectChain(Path versionDir, String id) {
        java.util.List<String> chain = new java.util.ArrayList<>();
        Path dir = versionDir;
        String cur = id;
        for (int depth = 0; depth < 8; depth++) {
            String parent = inheritedParentOf(dir, cur);
            if (parent == null) {
                break;
            }
            chain.add(parent);
            dir = Path.of(dir.getParent() == null ? "" : dir.getParent().toString())
                    .resolve(parent);
            cur = parent;
        }
        return chain;
    }

    /** 按链清理无人引用的父版本 */
    private void trashOrphanChain(Path gameDir, java.util.List<String> chain) {
        for (String parent : chain) {
            if (!onlyUsedByInstance(gameDir, parent, "")) {
                continue;
            }
            Path parentDir = gameDir.resolve("versions").resolve(parent);
            if (java.nio.file.Files.isDirectory(parentDir)) {
                com.mclauncher.version.LocalTrash.moveToTrash(gameDir, parentDir);
                com.mclauncher.AuditLog.write("instance", "orphan trashed: " + parent);
            }
        }
    }

    private void trashOrphanParent(Path gameDir, Path versionDir, String id) {
        // 沿继承链一路清理：实例 → 加载器 → 原版底包
        Path dir = versionDir;
        String cur = id;
        for (int depth = 0; depth < 8; depth++) {
            String parent = inheritedParentOf(dir, cur);
            if (parent == null) {
                return;
            }
            Path parentDir = gameDir.resolve("versions").resolve(parent);
            if (!onlyUsedByInstance(gameDir, parent, cur)) {
                return;
            }
            com.mclauncher.version.LocalTrash.moveToTrash(gameDir, parentDir);
            com.mclauncher.AuditLog.write("instance",
                    "orphan parent trashed: " + parent + " (from " + cur + ")");
            dir = parentDir;
            cur = parent;
        }
    }

    /** 卡片副标题：加载器+版本 · 游戏版本 · 大小 */
    private String instanceMeta(Path gameDir, VersionInfo v) {
        String id = v.getId();
        String lower = id.toLowerCase(java.util.Locale.ROOT);
        String mc = id;
        String jsonLoader = null;
        String jsonLoaderVersion = null;
        try {
            Path json = gameDir.resolve("versions").resolve(id).resolve(id + ".json");
            if (java.nio.file.Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        java.nio.file.Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    mc = root.get("inheritsFrom").getAsString();
                }
                // 从 libraries 判断加载器（自定义实例名时 id 里看不出加载器）
                if (root.has("libraries")) {
                    for (var el : root.getAsJsonArray("libraries")) {
                        if (!el.isJsonObject() || !el.getAsJsonObject().has("name")) {
                            continue;
                        }
                        String ln = el.getAsJsonObject().get("name").getAsString();
                        String[][] marks = {
                                {"net.neoforged:neoforge:", "NeoForge"},
                                {"net.minecraftforge:forge:", "Forge"},
                                {"net.fabricmc:fabric-loader:", "Fabric"},
                                {"org.quiltmc:quilt-loader:", "Quilt"}};
                        for (String[] m : marks) {
                            if (ln.startsWith(m[0])) {
                                jsonLoader = m[1];
                                jsonLoaderVersion = ln.substring(m[0].length());
                                break;
                            }
                        }
                        if (jsonLoader != null) {
                            break;
                        }
                    }
                }
                if (jsonLoader == null && root.has("mainClass")) {
                    String mc2 = root.get("mainClass").getAsString().toLowerCase(java.util.Locale.ROOT);
                    if (mc2.contains("neoforge")) {
                        jsonLoader = "NeoForge";
                    } else if (mc2.contains("minecraftforge")) {
                        jsonLoader = "Forge";
                    } else if (mc2.contains("fabric")) {
                        jsonLoader = "Fabric";
                    } else if (mc2.contains("quilt")) {
                        jsonLoader = "Quilt";
                    }
                }
            }
        } catch (Exception ignored) {
        }
        String loader = jsonLoader;
        String loaderVersion = jsonLoaderVersion;
        String[] prefixes = {"neoforge-", "forge-", "fabric-loader-", "quilt-loader-"};
        String[] names = {"NeoForge", "Forge", "Fabric", "Quilt"};
        for (int i = 0; i < prefixes.length; i++) {
            if (lower.startsWith(prefixes[i])) {
                loader = names[i];
                loaderVersion = id.substring(prefixes[i].length());
                if ("fabric-loader-".equals(prefixes[i]) || "quilt-loader-".equals(prefixes[i])) {
                    int cut = loaderVersion.indexOf('-');
                    if (cut > 0) {
                        loaderVersion = loaderVersion.substring(0, cut);
                    }
                }
                break;
            }
        }
        if (loader == null) {
            String[][] contains = {{"-neoforge-", "NeoForge"}, {"-forge-", "Forge"},
                    {"-fabric-", "Fabric"}, {"-quilt-", "Quilt"}};
            for (String[] c : contains) {
                int at = lower.indexOf(c[0]);
                if (at > 0) {
                    loader = c[1];
                    loaderVersion = id.substring(at + c[0].length());
                    if (mc.equals(id)) {
                        mc = id.substring(0, at);
                    }
                    break;
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        if (loader != null) {
            sb.append(loader).append(' ').append(mc);
        } else {
            sb.append("Minecraft ").append(id);
        }
        sb.append(" · ").append(formatSize(totalSize(gameDir, id)));
        return sb.toString();
    }

    private HBox buildInstanceCard(Path gameDir, VersionInfo v) {
        HBox card = new HBox(10);
        card.getStyleClass().add("instance-card");
        card.getProperties().put("instanceId", v.getId());
        if (v.getId().equals(selectedId)) {
            card.getStyleClass().add("selected");
        }

        Path versionDir = gameDir.resolve("versions").resolve(v.getId());
        InstanceIcons.ensureIcon(versionDir, Path.of(config.getGameDir()).toAbsolutePath(), v.getId());
        StackPane icon = InstanceIcons.create(versionDir, v.getId(), 38);

        VBox info = new VBox(4);
        Label name = new Label(InstanceLabels.title(gameDir, v.getId()));
        name.getStyleClass().add("instance-name");
        Label meta = new Label(instanceMeta(gameDir, v));
        meta.getStyleClass().add("instance-type");
        info.getChildren().addAll(name, meta);
        HBox.setHgrow(info, Priority.ALWAYS);

        // 末尾三条横杠：悬停即展开功能菜单（对齐 HMCL 的实例条目交互，不占卡片空间）
        Button kebab = new Button();
        kebab.getStyleClass().add("instance-kebab");
        SVGPath bars = new SVGPath();
        bars.setContent("M 2 4 H 14 M 2 8 H 14 M 2 12 H 14");
        bars.getStyleClass().add("instance-kebab-icon");
        kebab.setGraphic(bars);
        kebab.setFocusTraversable(false);

        MenuItem openItem = menuItem("实例详情",
                "M 10 3.5 A 6.5 6.5 0 1 1 9.99 3.5 Z M 10 9 L 10 13.5 M 10 6.4 L 10 6.6");
        openItem.setOnAction(e -> {
            if (onOpenDetail != null) {
                onOpenDetail.accept(v.getId());
            }
        });
        MenuItem testItem = menuItem("测试游戏",
                "M 3 9 L 14 9 M 10 5 L 14 9 L 10 13 M 2 3 V 15");
        testItem.setOnAction(e -> {
            if (launchHook != null) {
                launchHook.accept(v.getId());
            }
        });
        MenuItem scriptItem = menuItem("生成启动脚本",
                "M 6 2.5 V 15.5 M 6 3.5 H 13 L 11 6 L 13 8.5 H 6");
        scriptItem.setOnAction(e -> generateLaunchScript(versionDir, v.getId()));
        MenuItem exportItem = menuItem("导出整合包",
                "M 9 3 V 12 M 5.5 8.5 L 9 12 L 12.5 8.5 M 3 15 H 15");
        exportItem.setOnAction(e -> exportInstance(versionDir, v.getId()));
        MenuItem iconItem = menuItem(Files.isRegularFile(versionDir.resolve(ICON_FILE))
                        ? "恢复默认图标…" : "更换图标…",
                "M 3 5 H 17 V 15 H 3 Z M 6 12 L 9 9 L 12 12 L 14 10 L 16 12");
        iconItem.setOnAction(e -> pickInstanceIcon(versionDir));
        MenuItem selectItem = menuItem("选择",
                "M 4 4 H 16 V 16 H 4 Z M 7 10 L 9.2 12.2 L 13 8");
        selectItem.setOnAction(e -> {
            // 先让菜单收起，再缓一下进入批量模式，避免“菜单瞬间消失 + 界面突变”
            javafx.animation.PauseTransition delay =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(220));
            delay.setOnFinished(ev -> enterManageMode());
            delay.play();
        });
        MenuItem renameItem = menuItem("重命名",
                "M 3 12 L 12 3 L 17 8 L 8 17 H 3 Z M 11 4 L 16 9");
        renameItem.setOnAction(e -> renameInstance(v.getId()));
        MenuItem copyItem = menuItem("复制",
                "M 7 4 H 16 V 13 M 4 7 H 13 V 16 H 4 Z");
        copyItem.setOnAction(e -> copyInstance(v.getId()));
        MenuItem integrityItem = menuItem("校验与修复…",
                "M 10 3 L 17 6 V 11 C 17 14.5 13.8 16.8 10 17.5 C 6.2 16.8 3 14.5 3 11 V 6 Z M 7 10.2 L 9.3 12.5 L 13.2 8");
        integrityItem.setOnAction(e -> IntegrityDialog.show(
                getScene() == null ? null : getScene().getWindow(),
                Paths.get(config.getGameDir()).toAbsolutePath(), v.getId()));
        MenuItem manualDownloadsItem = menuItem("手动下载清单…",
                "M 4 10 V 16 H 16 V 10 M 8 10 V 4 H 13 L 16 7 V 10");
        manualDownloadsItem.setOnAction(e -> {
            try {
                ManualDownloadsDialog.show(
                        getScene() == null ? null : getScene().getWindow(),
                        Paths.get(config.getGameDir()).toAbsolutePath()
                                .resolve("versions").resolve(v.getId()));
            } catch (Throwable ex) {
                com.mclauncher.AuditLog.write("ui", "manual downloads dialog failed: " + ex);
                Toast.show(getScene() == null ? null : getScene().getRoot(),
                        "打开失败：" + ex.getMessage());
            }
        });
        MenuItem backupItem = menuItem("备份与还原…",
                "M 4 3 H 16 V 17 H 4 Z M 7 3 V 8 H 13 V 3 M 6 13 H 14");
        backupItem.setOnAction(e -> InstanceBackupDialog.show(
                getScene() == null ? null : getScene().getWindow(),
                Paths.get(config.getGameDir()).toAbsolutePath(), v.getId(), config,
                configManager, this::refresh));
        MenuItem deleteItem = menuItem("删除",
                "M 4 5 H 16 M 6 5 V 16 H 14 V 5 M 8 5 V 3 H 12 V 5");
        deleteItem.getStyleClass().add("menu-danger");
        if (deleteItem.getGraphic() != null) {
            deleteItem.getGraphic().getStyleClass().add("menu-glyph-danger");
        }
        deleteItem.setOnAction(e -> deleteInstance(v.getId()));
        ContextMenu menu = new ContextMenu(openItem, testItem, scriptItem, iconItem,
                new javafx.scene.control.SeparatorMenuItem(), selectItem, renameItem, copyItem,
                backupItem, manualDownloadsItem, integrityItem, exportItem,
                deleteItem);
        MenuFx.attach(menu);
        HoverIntent.attach(menu);
        menu.getStyleClass().add("instance-menu");
        // 悬停展开、移开收起；点一下也能开（触屏/无悬停环境）。
        // 离开按钮进入菜单时有 220ms 宽限期，不会一移开就闪没。
        // 从按钮移到菜单需要穿过 6px 空隙：宽限期给足 700ms，进入菜单后立即取消
        javafx.animation.PauseTransition hideDelay =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(700));
        hideDelay.setOnFinished(e -> menu.hide());
        // 用 JavaFX 自身的 hover 状态判断，避免 AWT 坐标在高 DPI 下与 JavaFX 屏幕坐标不一致
        final boolean[] menuHover = {false};

        Runnable open = () -> {
            hideDelay.stop();
            if (openMenu != null && openMenu.isShowing() && openMenu != menu) {
                openMenu.hide();
            }
            openMenu = menu;
            if (!menu.isShowing()) {
                menu.show(kebab, Side.BOTTOM, 0, 0);
                // 菜单内容挂上悬停处理：进入即取消收起，离开再开始计时
                javafx.application.Platform.runLater(() -> {
                    if (menu.getSkin() == null || menu.getSkin().getNode() == null) {
                        return;
                    }
                    Node content = menu.getSkin().getNode();
                    content.setOnMouseEntered(ev -> {
                        menuHover[0] = true;
                        hideDelay.stop();
                    });
                    content.setOnMouseExited(ev -> {
                        menuHover[0] = false;
                        if (kebab.isHover()) {
                            hideDelay.stop();
                        } else {
                            hideDelay.playFromStart();
                        }
                    });
                });
            }
        };

        // 已有菜单打开时，切到另一个卡片需要"停留 350ms"，避免鼠标划过去就换掉正在点的菜单
        javafx.animation.PauseTransition switchDelay =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(350));
        switchDelay.setOnFinished(ev -> open.run());
        kebab.setOnMouseEntered(e -> {
            if (openMenu != null && openMenu.isShowing() && openMenu != menu) {
                // 正在操作已打开的菜单（指针在菜单内或预测锥内）时不抢焦点
                if (pointerInMenu(openMenu)) {
                    return;
                }
                switchDelay.playFromStart();
            } else {
                open.run();
            }
        });
        kebab.setOnMouseExited(e -> {
            // 鼠标在按钮或菜单上时不要开始收起计时
            if (menuHover[0] || kebab.isHover()) {
                hideDelay.stop();
                return;
            }
            Object intent = menu.getUserData();
            double ms = intent instanceof HoverIntent hi && hi.keepOpen() ? 500 : 420;
            hideDelay.setDuration(javafx.util.Duration.millis(ms));
            hideDelay.playFromStart();
        });

        // 轮询兜底：只要指针还在菜单窗口内，就保持打开；离开后才开始计时收起
        javafx.animation.Timeline menuGuard = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(120), ev -> {
                    if (!menu.isShowing()) {
                        return;
                    }
                    if (menuHover[0] || kebab.isHover()) {
                        hideDelay.stop();
                    } else if (!hideDelay.getStatus()
                            .equals(javafx.animation.Animation.Status.RUNNING)) {
                        hideDelay.setDuration(javafx.util.Duration.millis(350));
                        hideDelay.playFromStart();
                    }
                }));
        menuGuard.setCycleCount(javafx.animation.Animation.INDEFINITE);
        menu.setOnShown(ev -> menuGuard.play());
        menu.setOnHidden(ev -> menuGuard.stop());
        kebab.setOnAction(e -> open.run());

        menu.setOnHidden(e -> {
            hideDelay.stop();
            if (openMenu == menu) {
                openMenu = null;
            }
        });

        if (managing) {
            javafx.scene.layout.StackPane badge = checkBadge(checked.contains(v.getId()));
            badge.setOnMouseClicked(e -> {
                boolean on = !checked.contains(v.getId());
                if (on) {
                    checked.add(v.getId());
                } else {
                    checked.remove(v.getId());
                }
                paintBadge(badge, on);
                updateManageCount();
                e.consume();
            });
            card.getChildren().addAll(badge, icon, info);
            if (v.getId().equals(selectedId)) {
                card.getStyleClass().remove("selected");
            }
            card.getStyleClass().add("managing");
            card.setOnMouseClicked(e -> {
                boolean on = !checked.contains(v.getId());
                if (on) {
                    checked.add(v.getId());
                } else {
                    checked.remove(v.getId());
                }
                paintBadge(badge, on);
                updateManageCount();
            });
            updateManageCount();
            return card;
        }

        card.getChildren().addAll(icon, info, kebab);
        card.setOnMouseClicked(e -> {
            long now = System.currentTimeMillis();
            boolean second = v.getId().equals(lastClickId) && now - lastClickAt < 600;
            lastClickId = v.getId();
            lastClickAt = second ? 0 : now;   // 触发后清零，避免三连击重复打开
            if (second) {
                if (onOpenDetail != null) {
                    onOpenDetail.accept(v.getId());
                }
            } else {
                selectInstance(v.getId());
            }
        });
        return card;
    }

    /** 实例图标文件名：放在 versions/<id>/icon.png，和 HMCL 一致 */
    static final String ICON_FILE = "icon.png";

    /** 选择一张本地图片作为实例图标；已有图标时该操作等于“恢复默认” */
    private void pickInstanceIcon(Path versionDir) {
        Path iconFile = versionDir.resolve(ICON_FILE);
        if (Files.isRegularFile(iconFile)) {
            try {
                Files.delete(iconFile);
                statusLabel.setText("已恢复默认图标");
            } catch (IOException e) {
                statusLabel.setText("恢复失败：" + e.getMessage());
            }
            refresh();
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("选择实例图标");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("图片 (*.png, *.jpg)", "*.png", "*.jpg", "*.jpeg"));
        File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            Files.copy(file.toPath(), iconFile, StandardCopyOption.REPLACE_EXISTING);
            statusLabel.setText("图标已更新");
        } catch (IOException e) {
            statusLabel.setText("图标设置失败：" + e.getMessage());
        }
        refresh();
    }

    /** 选择实例：回调联动启动页，并刷新选中态 */
    private void selectInstance(String id) {
        selectedId = id;
        if (onInstanceChanged != null) {
            onInstanceChanged.accept(id);
        }
        applySelectionStyles();
    }

    /** 原地更新卡片选中态：不重建节点、不重播入场动画 */
    private void applySelectionStyles() {
        for (javafx.scene.Node node : list.getChildren()) {
            Object value = node.getProperties().get("instanceId");
            if (value == null) {
                continue;
            }
            boolean selected = value.toString().equals(selectedId);
            if (selected && !node.getStyleClass().contains("selected")) {
                node.getStyleClass().add("selected");
            } else if (!selected) {
                node.getStyleClass().remove("selected");
            }
        }
    }

    /** 新建实例：复制当前选中（或第一个）版本为新 ID */
    private void createInstance() {
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        List<VersionInfo> versions = versionManager.scanLocal(gameDir);
        if (versions.isEmpty()) {
            ConfirmDialog.info(this, "暂无模板", "本地没有可复制的版本，请先到「下载」页安装版本。");
            return;
        }
        String candidate = selectedId.isBlank() ? versions.get(0).getId() : selectedId;
        boolean validTemplate = versions.stream()
                .anyMatch(v -> v.getId().equals(candidate));
        String template = validTemplate ? candidate : versions.get(0).getId();
        String finalTemplate = template;
        TextInputDialog dialog = new TextInputDialog(finalTemplate + "-new");
        dialog.setTitle("新建实例");
        dialog.setHeaderText("基于模板复制新建实例");
        dialog.setContentText("模板：" + finalTemplate + "\\n新实例 ID：");
        dialog.showAndWait().ifPresent(newId -> {
            String id = newId.trim();
            if (id.isEmpty() || id.equals(finalTemplate)) {
                statusLabel.setText("新建取消：ID 无效");
                return;
            }
            if (copyDir(gameDir, finalTemplate, id)) {
                if (onInstanceChanged != null) {
                    onInstanceChanged.accept(id);
                }
                statusLabel.setText("已新建实例：" + id + "（复制自 " + finalTemplate + "）");
                refresh();
            } else {
                statusLabel.setText("新建失败：目标已存在或复制失败");
            }
        });
    }

    /** 复制实例：输入新 ID 后复制目录 */
    /** 重命名实例：移动目录 + 修正 json，并同步启动页的当前版本 */
    private void renameInstance(String id) {
        TextPromptDialog.show(getScene() == null ? null : getScene().getWindow(),
                "重命名实例", "当前：" + id, id, newId -> {
            String target = newId == null ? "" : newId.trim();
            if (target.isEmpty() || target.equals(id) || target.contains("/")
                    || target.contains("\\")) {
                statusLabel.setText("重命名取消：名称无效");
                return;
            }
            try {
                boolean ok = com.mclauncher.version.InstanceOps.rename(
                        Paths.get(config.getGameDir()).toAbsolutePath(), id, target);
                if (!ok) {
                    statusLabel.setText("重命名失败：目标已存在");
                    return;
                }
                if (id.equals(config.getLastVersion())) {
                    config.setLastVersion(target);
                    configManager.save(config);
                }
                statusLabel.setText("已重命名：" + id + " → " + target);
                if (onInstanceChanged != null) {
                    onInstanceChanged.accept(config.getLastVersion());
                }
                refresh();
            } catch (Exception ex) {
                statusLabel.setText("重命名失败：" + ex.getMessage());
            }
        });
    }

    private void copyInstance(String id) {
        TextPromptDialog.show(getScene() == null ? null : getScene().getWindow(),
                "复制实例", "原实例：" + id, id + "-copy", newId -> {
            String target = newId.trim();
            if (target.isEmpty() || target.equals(id)) {
                statusLabel.setText("复制取消：ID 无效");
                return;
            }
            boolean ok;
            try {
                ok = com.mclauncher.version.InstanceOps.copy(
                        Paths.get(config.getGameDir()).toAbsolutePath(), id, target);
            } catch (Exception ex) {
                ok = false;
            }
            if (ok) {
                statusLabel.setText("已复制实例：" + id + " → " + target);
                refresh();
            } else {
                statusLabel.setText("复制失败：目标已存在或复制出错");
            }
        });
    }

    /** 进入批量管理模式 */
    private void enterManageMode() {
        managing = true;
        checked.clear();
        if (manageBtn != null) {
            manageBtn.setText("完成");
            if (!manageBtn.getStyleClass().contains("active")) {
                manageBtn.getStyleClass().add("active");
            }
        }
        if (manageActions != null) {
            manageActions.setVisible(true);
            manageActions.setManaged(true);
            manageActions.setOpacity(0);
            manageActions.setTranslateY(-6);
            javafx.animation.Timeline tl = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(260),
                            new javafx.animation.KeyValue(manageActions.opacityProperty(), 1,
                                    Motion.EASE_OUT),
                            new javafx.animation.KeyValue(manageActions.translateYProperty(), 0,
                                    Motion.EASE_OUT)));
            tl.play();
        }
        refresh();
        // 卡片上的勾选标记错峰浮现，给一点“进入选择”的过渡
        if (!list.getChildren().isEmpty()) {
            staggeredFade(new java.util.ArrayList<>(list.getChildren()));
        }
    }

    /** 卡片错峰淡入：每张间隔 50ms，只改透明度，不做位移 */
    private void staggeredFade(java.util.List<javafx.scene.Node> cards) {
        if (cards == null || cards.isEmpty()) {
            return;
        }
        if (CardAnimator.isReducedMotion()) {
            for (javafx.scene.Node n : cards) {
                n.setOpacity(1);
            }
            return;
        }
        int i = 0;
        for (javafx.scene.Node n : cards) {
            n.setOpacity(0);
            javafx.animation.FadeTransition f = new javafx.animation.FadeTransition(
                    javafx.util.Duration.millis(160), n);
            f.setFromValue(0);
            f.setToValue(1);
            f.setDelay(javafx.util.Duration.millis(i * 50));
            f.play();
            i++;
        }
    }

    /** 离开实例页时调用：自动收起批量管理，避免切回来仍停在管理模式 */
    public void exitBatchManageIfNeeded() {
        if (managing) {
            exitManageMode();
        }
    }

    /** 退出批量管理模式（不删除任何东西） */
    private void exitManageMode() {
        managing = false;
        checked.clear();
        if (manageBtn != null) {
            manageBtn.setText("管理");
            manageBtn.getStyleClass().remove("active");
        }
        if (manageActions != null) {
            manageActions.setVisible(false);
            manageActions.setManaged(false);
        }
        refresh();
    }

    /** 勾选标记：18px 圆角方块，选中时琥珀填充 + 白色对勾 */
    private javafx.scene.layout.StackPane checkBadge(boolean on) {
        javafx.scene.shape.Rectangle box = new javafx.scene.shape.Rectangle(18, 18);
        box.setArcWidth(11);
        box.setArcHeight(11);
        box.getStyleClass().add("check-box-shape");

        javafx.scene.shape.SVGPath check = new javafx.scene.shape.SVGPath();
        check.setContent("M 4.6 9.3 L 7.5 12.2 L 13.4 6.1");
        check.getStyleClass().add("check-box-tick");
        check.setVisible(on);

        javafx.scene.layout.StackPane badge = new javafx.scene.layout.StackPane(box, check);
        badge.getStyleClass().add("check-badge");
        paintBadge(badge, on);
        return badge;
    }

    /** 切换标记外观 */
    private void paintBadge(javafx.scene.layout.StackPane badge, boolean on) {
        badge.getStyleClass().remove("check-badge-on");
        if (on) {
            badge.getStyleClass().add("check-badge-on");
        }
        for (Node child : badge.getChildren()) {
            if (child instanceof javafx.scene.shape.SVGPath tick) {
                tick.setVisible(on);
            }
        }
    }

    /** 更新批量管理计数 */
    private void updateManageCount() {
        if (manageCount == null) {
            return;
        }
        String text = checked.isEmpty() ? "未选择实例" : "已选择 " + checked.size() + " 个";
        if (javafx.application.Platform.isFxApplicationThread()) {
            manageCount.setText(text);
        } else {
            javafx.application.Platform.runLater(() -> manageCount.setText(text));
        }
    }

    /** 批量删除：一次确认后逐个移入 .trash */
    private void deleteCheckedInstances() {
        if (checked.isEmpty()) {
            statusLabel.setText("请先勾选要删除的实例");
            return;
        }
        java.util.List<String> ids = new java.util.ArrayList<>(checked);
        ConfirmDialog.show(this, "删除 " + ids.size() + " 个实例",
                String.join("、", ids) + "，目录会移到 .trash（可恢复）。",
                "删除", true, () -> {
                    Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
                    int ok = 0;
                    Path lastTrashed = null;
                    for (String id : ids) {
                        Path versionDir = gameDir.resolve("versions").resolve(id);
                        Path trashed = com.mclauncher.version.LocalTrash.moveToTrash(gameDir, versionDir);
                        if (trashed != null || versionManager.deleteLocal(gameDir, id)) {
                            if (trashed != null) {
                                lastTrashed = trashed;
                            }
                            trashOrphanParent(gameDir, versionDir, id);
                            ok++;
                            if (id.equals(config.getLastVersion())) {
                                config.setLastVersion("");
                                configManager.save(config);
                            }
                        }
                    }
                    if (lastTrashed != null) {
                        com.mclauncher.version.VersionCleaner.sweepUnusedBases(gameDir);
                    } else {
                        com.mclauncher.version.VersionCleaner.sweepUnusedBases(gameDir);
                    }
                    if (onInstanceChanged != null) {
                        onInstanceChanged.accept(config.getLastVersion());
                    }
                    exitManageMode();
                    statusLabel.setText("已删除 " + ok + " / " + ids.size() + " 个实例");
                });
    }

    /** 生成该实例的启动脚本（.bat） */
    private void generateLaunchScript(Path versionDir, String id) {
        try {
            Path script = versionDir.resolve("启动游戏.bat");
            String cp = System.getProperty("java.class.path", "");
            String lib = "";
            for (String part : cp.split(java.io.File.pathSeparator)) {
                int i = part.indexOf(java.io.File.separator + "lib" + java.io.File.separator);
                if (i > 0) {
                    lib = part.substring(0, i) + java.io.File.separator + "lib";
                    break;
                }
            }
            if (lib.isBlank()) {
                return;
            }
            String javaExe = System.getProperty("java.home") + java.io.File.separator
                    + "bin" + java.io.File.separator + "javaw.exe";
            String sep = java.io.File.separator;
            StringBuilder sb = new StringBuilder();
            sb.append("@echo off").append((char) 13).append((char) 10);
            sb.append("start ").append((char) 34).append((char) 34).append(" ")
                    .append((char) 34).append(javaExe).append((char) 34).append(" ")
                    .append("-Dacl.autolaunch.instance=").append(id).append(" ")
                    .append("--module-path ").append((char) 34).append(lib).append(sep)
                    .append("javafx").append((char) 34)
                    .append(" --add-modules javafx.controls ")
                    .append("-classpath ").append((char) 34).append(lib).append(sep)
                    .append("*").append((char) 34)
                    .append(" com.mclauncher.LauncherApplication")
                    .append((char) 13).append((char) 10);
            java.nio.file.Files.writeString(script, sb.toString());
        } catch (Exception ignored) {
        }
    }

    /** 导出整合包：打开向导（类型 → 基本信息 → 勾选文件 → 保存） */
    private void exportInstance(Path versionDir, String id) {
        javafx.stage.Window owner = getScene() == null ? null : getScene().getWindow();
        ModpackExportWizard.open(owner, versionDir, id);
    }

    /** 指针是否落在已打开菜单的窗口范围内 */
    /** 指针是否仍停在某个节点上（用于 hover 菜单的保持判定） */
    private static boolean pointerOverNode(javafx.scene.Node node) {
        try {
            if (node == null || node.getScene() == null) {
                return false;
            }
            var b = node.localToScreen(node.getBoundsInLocal());
            var p = java.awt.MouseInfo.getPointerInfo();
            if (b == null || p == null) {
                return false;
            }
            var pt = p.getLocation();
            return pt.x >= b.getMinX() && pt.x <= b.getMaxX()
                    && pt.y >= b.getMinY() && pt.y <= b.getMaxY();
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean pointerInMenu(ContextMenu menu) {
        try {
            var scene = menu.getScene();
            if (scene == null || !(scene.getWindow() instanceof javafx.stage.Window w)) {
                return false;
            }
            var p = java.awt.MouseInfo.getPointerInfo();
            if (p == null) {
                return false;
            }
            var pt = p.getLocation();
            return pt.x >= w.getX() && pt.x <= w.getX() + w.getWidth()
                    && pt.y >= w.getY() && pt.y <= w.getY() + w.getHeight();
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 带线条图标的菜单项，和启动页三条杠菜单保持同一套图形 */
    private MenuItem menuItem(String text, String svg) {
        MenuItem item = new MenuItem(text);
        String lucide = LucideIcons.forLabel(text);
        if (lucide != null) {
            item.setGraphic(LucideIcons.node(lucide, 15));
        } else {
            javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
            icon.setContent(svg);
            icon.getStyleClass().add("menu-glyph");
            item.setGraphic(icon);
        }
        return item;
    }

    /** 删除实例：确认 → 删除 versions/{id}/ → 清理 lastVersion → 联动启动页 */
    private void deleteInstance(String id) {
        Path gameDir = Paths.get(config.getGameDir()).toAbsolutePath();
        Path versionDir = gameDir.resolve("versions").resolve(id);
        // 有其它实例 inheritsFrom 指向它时给出明确提醒：删了这些实例会启动失败
        StringBuilder dependents = new StringBuilder();
        try (var stream = java.nio.file.Files.list(gameDir.resolve("versions"))) {
            for (Path dir : stream.toList()) {
                if (!java.nio.file.Files.isDirectory(dir) || dir.getFileName().toString().equals(id)) {
                    continue;
                }
                try (var inner = java.nio.file.Files.list(dir)) {
                    for (Path json : inner.filter(f -> f.toString().endsWith(".json")).toList()) {
                        String text = java.nio.file.Files.readString(json);
                        if (text.contains("\"inheritsFrom\": \"" + id + "\"")) {
                            dependents.append(dir.getFileName()).append("  ");
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        String message = dependents.length() == 0
                ? "实例目录会移到 .trash（可恢复），不会立即物理删除。"
                : "有实例依赖这个版本：" + dependents.toString().trim()
                        + "，删除后它们将无法启动。";
        ConfirmDialog.show(this, "删除实例 " + id, message,
                "删除", true, () -> {
            // 必须在删除前记录继承链，删完目录就读不到 json 了
            java.util.List<String> chain = collectChain(versionDir, id);
            Path trashed = com.mclauncher.version.LocalTrash.moveToTrash(gameDir, versionDir);
            if (trashed != null || versionManager.deleteLocal(gameDir, id)) {
                trashOrphanChain(gameDir, chain);
                if (id.equals(config.getLastVersion())) {
                    config.setLastVersion("");
                    configManager.save(config);
                }
                com.mclauncher.version.VersionCleaner.sweepUnusedBases(gameDir);
                if (onInstanceChanged != null) {
                    onInstanceChanged.accept(config.getLastVersion());
                }
                statusLabel.setText("已删除实例：" + id);
                refresh();
            } else {
                statusLabel.setText("删除失败：目录不存在或无法删除");
            }
        });
    }

    /** 递归复制 versions/{sourceId} → versions/{targetId}；目标已存在返回 false */
    private boolean copyDir(Path gameDir, String sourceId, String targetId) {
        Path src = gameDir.resolve("versions").resolve(sourceId);
        Path dst = gameDir.resolve("versions").resolve(targetId);
        if (!Files.isDirectory(src) || Files.exists(dst)) {
            return false;
        }
        try (Stream<Path> stream = Files.walk(src)) {
            for (Path p : stream.toList()) {
                Path rel = src.relativize(p);
                Path target = dst.resolve(rel);
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** 实例体积：自身目录 + 被继承的原版目录（Forge 实例只有几十 KB，jar 在父版本里） */
    private long totalSize(Path gameDir, String id) {
        long total = dirSize(gameDir.resolve("versions").resolve(id));
        try {
            Path json = gameDir.resolve("versions").resolve(id).resolve(id + ".json");
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    String parent = root.get("inheritsFrom").getAsString();
                    total += dirSize(gameDir.resolve("versions").resolve(parent));
                }
            }
        } catch (Exception ignored) {
        }
        return total;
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
