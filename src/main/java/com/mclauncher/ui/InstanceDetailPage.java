package com.mclauncher.ui;

import javafx.scene.shape.Rectangle;

import javafx.scene.image.ImageView;

import javafx.scene.image.Image;

import com.mclauncher.mod.ModMeta;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.ModrinthApi;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.stage.DirectoryChooser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** 实例详情页：左侧功能导航（概览/模组/资源包/存档/日志/设置），右侧对应内容，风格参照 HMCL。 */
public class InstanceDetailPage extends HBox {

    private static final String[] NAMES = {"模组", "资源包", "存档", "光影"};
    private static final String[] ICONS = {
            "M 3 3 H 7 V 7 H 3 Z M 9 3 H 13 V 7 H 9 Z M 3 9 H 7 V 13 H 3 Z M 9 9 H 13 V 13 H 9 Z",
            "M 2 5 L 8 2 L 14 5 L 8 8 Z M 2 5 V 12 L 8 15 L 14 12 V 5",
            "M 2 4 H 6 L 8 6 H 14 V 13 H 2 Z",
            // 光影：太阳 + 光线
            "M 10 6.5 A 3.5 3.5 0 1 1 9.99 6.5 Z M 10 1.5 L 10 3.2 "
                    + "M 10 13.2 L 10 14.9 M 1.5 8 L 3.2 8 M 13.2 8 L 14.9 8 "
                    + "M 4 2 L 5.2 3.2 M 11.2 9.4 L 12.4 10.6",
    };

    /** MainView 注入：进入指定世界的启动器（instanceId, 世界文件夹名） */
    public static volatile java.util.function.BiConsumer<String, String> worldLauncher;

    private record ModItem(Path file, ModMeta.Info meta, javafx.scene.image.Image icon) {
    }

    /** 模组元数据缓存：搜索时按元数据过滤，不再依赖已渲染的节点 */
    private java.util.List<ModItem> modItemsCache = java.util.List.of();
    /** 首屏最多渲染多少行，其余点「显示更多」按需追加 */
    private static final int MOD_RENDER_CAP = 120;
    /** 滚动到底自动加载下一批（与「显示更多」按钮共用） */
    private Runnable modLoadMore;
    private boolean modAutoLoading;

    private final String instanceId;
    private final int initialSection;
    /** 模组多选管理模式 */
    private boolean modSelectMode;
    private final java.util.Set<Path> modSelected = new java.util.HashSet<>();
    /** 资源包/光影批量管理：当前分区与选中集合 */
    private int currentSection = 0;
    private boolean fileManageMode = false;
    private boolean folderManageMode = false;
    private final java.util.Set<Path> folderSelected = new java.util.HashSet<>();
    private final java.util.Set<Path> fileSelected = new java.util.HashSet<>();
    private Runnable modCountUpdater;
    private HBox modBar;
    private Label modSelLabel;
    private Button[] modBarButtons;
    private final Path gameDir;
    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final Runnable onBack;

    private final StackPane content = new StackPane();
    private final List<Button> navItems = new ArrayList<>();
    private NavSlider navSlider;
    private boolean navInitialized;
    private final VBox side = new VBox(12);
    private final Region sideDivider = new Region();

    /** 从实例详情跳转到下载页（分类 + 当前实例） */
    private java.util.function.BiConsumer<ModResourcePage.Category, String> onDownload;

    public InstanceDetailPage(String instanceId, Path gameDir, LauncherConfig config,
                              ConfigManager configManager, Runnable onBack) {
        this(instanceId, gameDir, config, configManager, onBack, 0, null);
    }

    public InstanceDetailPage(String instanceId, Path gameDir, LauncherConfig config,
                              ConfigManager configManager, Runnable onBack,
                              java.util.function.BiConsumer<ModResourcePage.Category, String> onDownload) {
        this(instanceId, gameDir, config, configManager, onBack, 0, onDownload);
    }

    public InstanceDetailPage(String instanceId, Path gameDir, LauncherConfig config,
                              ConfigManager configManager, Runnable onBack, int initialSection) {
        this(instanceId, gameDir, config, configManager, onBack, initialSection, null);
    }

    public InstanceDetailPage(String instanceId, Path gameDir, LauncherConfig config,
                              ConfigManager configManager, Runnable onBack, int initialSection,
                              java.util.function.BiConsumer<ModResourcePage.Category, String> onDownload) {
        this.onDownload = onDownload;
        this.instanceId = instanceId;
        this.gameDir = gameDir;
        this.config = config;
        this.configManager = configManager;
        this.onBack = onBack;
        this.initialSection = Math.max(0, Math.min(4, initialSection));

        getStyleClass().add("page");
        setSpacing(18);
        setPadding(new Insets(20, 26, 18, 22));

        buildSide();
        content.getStyleClass().add("inst-content");
        content.setAlignment(Pos.TOP_LEFT);
        HBox.setHgrow(content, Priority.ALWAYS);
        sideDivider.getStyleClass().add("inst-divider");
        getChildren().addAll(side, sideDivider, content);
        select(initialSection);
    }

    private void buildSide() {
        Button back = new Button("返回");
        back.getStyleClass().add("dl-center-back");
        SVGPath arrow = new SVGPath();
        arrow.setContent("M 9 1 L 3 7 L 9 13");
        arrow.getStyleClass().add("dl-center-back-icon");
        back.setGraphic(arrow);
        back.setOnAction(e -> {
            if (onBack != null) {
                onBack.run();
            }
        });

        Label title = new Label(InstanceLabels.title(gameDir, instanceId));
        title.getStyleClass().add("inst-title");

        VBox nav = new VBox(4);
        nav.getStyleClass().add("inst-side-nav");
        navSlider = NavSlider.vertical(nav, "nav-slider-pill");
        for (int i = 0; i < NAMES.length; i++) {
            final int index = i;
            Button item = new Button(NAMES[i]);
            item.getStyleClass().add("inst-nav-item");
            item.setMaxWidth(Double.MAX_VALUE);
            item.setMinHeight(34);
            SVGPath p = new SVGPath();
            p.setContent(ICONS[i]);
            p.getStyleClass().add("inst-nav-icon");
            StackPane box = new StackPane(p);
            box.setPrefSize(16, 16);
            box.setMinSize(16, 16);
            box.setMaxSize(16, 16);
            item.setGraphic(box);
            item.setOnAction(e -> select(index));
            navItems.add(item);
            nav.getChildren().add(item);
        }

        side.getChildren().addAll(back, title, navSlider.node());
        side.setMinWidth(128);
        side.setPrefWidth(128);
        side.setMaxWidth(128);
        side.setSpacing(14);
    }

    private void select(int index) {
        select(index, true);
    }

    /** @param animate 是否播放分区切换动画（多选等原地刷新时传 false，避免每点一次闪一下） */
    private void select(int index, boolean animate) {
        currentSection = index;
        for (int i = 0; i < navItems.size(); i++) {
            navItems.get(i).getStyleClass().remove("selected");
            if (i == index) {
                navItems.get(i).getStyleClass().add("selected");
            }
        }
        if (navSlider != null && index >= 0 && index < navItems.size()) {
            navSlider.moveTo(navItems.get(index), navInitialized);
            navInitialized = true;
        }
        Node section = switch (index) {
            case 0 -> modsSection();
            case 1 -> files("资源包", List.of(baseDir().resolve("resourcepacks")), ".zip",
                    ModResourcePage.Category.RESOURCE);
            case 2 -> folders("存档", baseDir().resolve("saves"));
            case 3 -> files("光影", List.of(baseDir().resolve("shaderpacks")), ".zip",
                    ModResourcePage.Category.SHADER);
            default -> modsSection();
        };
        content.getChildren().setAll(section);
        if (animate) {
            // 分区切换：内容自下 8px 上弹 + 淡入，和主导航切页同一套节奏
            Animator.slideUp(section, 8, 260, Animator.Easing.EASE_IN_OUT);
        }
    }

    private static String toHex(javafx.scene.paint.Color c) {
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    /** 版本隔离开启时，模组/存档/配置都在实例目录里 */
    private Path baseDir() {
        return config.isVersionIsolation() ? instanceDir() : gameDir;
    }

    private Path instanceDir() {
        return gameDir.resolve("versions").resolve(instanceId);
    }

    /** 目录型资源（地图 = saves 下的世界文件夹）：列出每个子目录与体积 */
    private Node folders(String label, Path dir) {
        VBox box = section(label);
        List<Path> dirs = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(Files::isDirectory).forEach(dirs::add);
            } catch (IOException ignored) {
            }
        }
        dirs.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()));
        // 操作按钮固定在最上面（与资源包/光影一致）
        Button open = actionBtn("打开文件夹", "M 3 5.5 C 3 4.7 3.6 4 4.4 4 L 8 4 L 9.5 5.6 L 15.6 5.6 "
                        + "C 16.4 5.6 17 6.3 17 7.1 L 17 14.2 C 17 15 16.4 15.7 15.6 15.7 "
                        + "L 4.4 15.7 C 3.6 15.7 3 15 3 14.2 Z",
                () -> openFolder(dir));
        Button importSave = actionBtn("导入存档",
                "M 10 3 V 12 M 6 8.5 L 10 12 L 14 8.5 M 3 15 H 17",
                () -> importWorldZip(dir));
        Button create = actionBtn("创建存档",
                "M 10 4 L 10 16 M 4 10 L 16 10", () -> createWorld(dir));
        Button manageFolders = actionBtn(folderManageMode ? "退出管理" : "管理",
                "M 3 5.5 L 4.6 7 M 3 10.5 L 4.6 12 M 3 15.5 L 4.6 17 "
                        + "M 7.5 5.5 L 17 5.5 M 7.5 10.5 L 17 10.5 M 7.5 15.5 L 17 15.5",
                null);
        if (folderManageMode) {
            manageFolders.getStyleClass().add("active");
        }
        manageFolders.setOnAction(e -> {
            folderManageMode = !folderManageMode;
            folderSelected.clear();
            select(currentSection, false);
        });
        Button refreshSaves = actionBtn("刷新", "M 10 4 A 6 6 0 1 1 4 10 M 10 4 V 7.5 M 10 4 H 6.5",
                () -> select(currentSection, false));
        HBox actionRow = new HBox(8, open, importSave, create, manageFolders, refreshSaves);
        actionRow.setAlignment(Pos.CENTER_LEFT);
        box.getChildren().add(actionRow);

        List<Node> folderRows = new ArrayList<>();
        if (dirs.isEmpty()) {
            Label empty = new Label("这里还是空的");
            empty.getStyleClass().add("hint");
            box.getChildren().add(empty);
        } else {
            for (Path d : dirs) {
                HBox row = new HBox(12);
                row.getStyleClass().add("inst-file-row");
                Label name = new Label(d.getFileName().toString());
                name.getStyleClass().add("inst-file-name");

                HBox tags = new HBox(6);
                tags.getStyleClass().add("inst-save-tags");
                tags.getChildren().addAll(
                        chip(formatSize(dirSize(d))),
                        chip("更新于 " + formatModified(d)));
                VBox info = new VBox(3, name, tags);
                info.setAlignment(Pos.CENTER_LEFT);
                HBox.setHgrow(info, Priority.ALWAYS);

                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                if (folderManageMode) {
                    javafx.scene.control.CheckBox pick = new javafx.scene.control.CheckBox();
                    pick.setSelected(folderSelected.contains(d));
                    pick.selectedProperty().addListener((o, a, b) -> {
                        if (b) {
                            folderSelected.add(d);
                        } else {
                            folderSelected.remove(d);
                        }
                    });
                    row.getChildren().add(pick);
                }
                row.getChildren().addAll(fileIcon(d, null), info, sp, saveKebab(d, row));
                box.getChildren().add(row);
                folderRows.add(row);
            }
        }
        if (folderManageMode) {
            Label sel = new Label("已选 " + folderSelected.size() + " 项");
            sel.getStyleClass().add("hint");
            Button all = actionBtn("全选", "M 3 5 L 8 10 L 15 3", null);
            all.setOnAction(e -> {
                folderSelected.addAll(dirs);
                select(currentSection, false);
            });
            Button up = actionBtn("上移", "M 10 14 L 10 4 M 5 9 L 10 4 L 15 9", null);
            up.setDisable(fileSelected.isEmpty());
            up.setOnAction(e -> {
                if (!fileSelected.isEmpty()) {
                    String name = fileSelected.iterator().next().getFileName().toString();
                    com.mclauncher.version.ResourcePackOrder.move(baseDir(), name, -1);
                    select(currentSection, false);
                }
            });
            Button down = actionBtn("下移", "M 10 6 L 10 16 M 5 11 L 10 16 L 15 11", null);
            down.setDisable(fileSelected.isEmpty());
            down.setOnAction(e -> {
                if (!fileSelected.isEmpty()) {
                    String name = fileSelected.iterator().next().getFileName().toString();
                    com.mclauncher.version.ResourcePackOrder.move(baseDir(), name, 1);
                    select(currentSection, false);
                }
            });
            Button delete = actionBtn("删除选中",
                    "M 4 5 L 16 5 M 2.5 5 L 3.5 18 L 16.5 18 L 17.5 5 "
                            + "M 7 5 L 7 2.5 L 13 2.5 L 13 5", null);
            delete.setDisable(folderSelected.isEmpty());
            delete.setOnAction(e -> {
                for (Path d2 : new ArrayList<>(folderSelected)) {
                    try {
                        com.mclauncher.version.LocalTrash.deleteForcefully(d2);
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                }
                folderSelected.clear();
                select(currentSection, false);
            });
            HBox bulk = new HBox(8, sel, all, delete);
            bulk.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(bulk);
        }
        CardAnimator.playStaggered(new java.util.ArrayList<>(folderRows));
        return scroll(box);
    }

    /** 行尾删除按钮：确认后移入回收站（可恢复），并从列表移除该行 */
    private Button deleteButton(Path target, HBox row) {
        Button del = new Button();
        del.getStyleClass().add("inst-file-del");
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent("M 4 5 L 16 5 M 2.5 5 L 3.5 18 L 16.5 18 L 17.5 5 M 7 5 L 7 2.5 L 13 2.5 L 13 5 M 8 8 L 8 15 M 12 8 L 12 15");
        icon.getStyleClass().add("inst-file-del-icon");
        del.setGraphic(icon);
        del.setOnAction(e -> ConfirmDialog.show(this, "删除 " + target.getFileName(),
                "文件会移到回收站（可恢复）。", "删除", true, () -> {
                    boolean ok = com.mclauncher.version.LocalTrash.moveToTrash(
                            Path.of(config.getGameDir()).toAbsolutePath(), target) != null;
                    if (!ok) {
                        try {
                            Files.deleteIfExists(target);
                        } catch (IOException ignored) {
                        }
                    }
                    if (row.getParent() instanceof javafx.scene.layout.VBox parent) {
                        parent.getChildren().remove(row);
                    }
                }));
        return del;
    }

    private void jumpDownload(ModResourcePage.Category category) {
        if (onDownload != null) {
            onDownload.accept(category, instanceId);
        }
    }

    /** 资源包/光影/存档的缩略图：zip 内 pack.png 或目录里的 pack.png，缺失则首字母色块 */
    /** 本次运行内 name → Modrinth 图标地址，避免同一光影重复搜索 */
    private static final java.util.Map<String, String> ICON_URL_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 图标解压/缓存线程池：避免在 UI 线程里读 zip */
    private static final java.util.concurrent.ExecutorService ICON_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "acl-icon");
                t.setDaemon(true);
                return t;
            });

    /** 资源包/光影图标：先显示首字母，图标在后台解出后替换（并落盘缓存） */
    /** 1.21.8 → java_1_21（chunkbase 的平台标识） */
    private static String platformOf(String version) {
        if (version == null || version.isBlank() || version.startsWith("—")) {
            return "java_1_21";
        }
        String[] parts = version.split("[.]");
        if (parts.length < 2) {
            return "java_1_21";
        }
        return "java_" + parts[0] + "_" + parts[1];
    }

    private void openWeb(String url) {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ex) {
            tip("无法打开浏览器：" + ex.getMessage());
        }
    }

    /** 生成可直接进入该世界的启动脚本（.bat） */
    private void generateLaunchScript(Path saveDir) {
        try {
            String world = saveDir.getFileName().toString();
            Path script = saveDir.resolve("进入世界.bat");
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
                tip("找不到启动器运行目录，无法生成脚本");
                return;
            }
            String javaExe = System.getProperty("java.home") + java.io.File.separator
                    + "bin" + java.io.File.separator + "javaw.exe";
            String sep = java.io.File.separator;
            String nl = new String(new char[]{13, 10});
            String q = Character.toString((char) 34);
            StringBuilder sb = new StringBuilder();
            sb.append("@echo off").append(nl);
            sb.append("start ").append(q).append(q).append(" ")
                    .append(q).append(javaExe).append(q).append(" ").append(nl);
            sb.append("-Dacl.quickplay.instance=").append(instanceId).append(" ");
            sb.append("-Dacl.quickplay.world=").append(world).append(" ");
            sb.append("--module-path ").append(q).append(lib).append(sep).append("javafx")
                    .append(q).append(" --add-modules javafx.controls ");
            sb.append("-classpath ").append(q).append(lib).append(sep).append("*")
                    .append(q).append(" com.mclauncher.LauncherApplication").append(nl);
            java.nio.file.Files.writeString(script, sb.toString(),
                    java.nio.charset.StandardCharsets.UTF_8);
            tip("已生成：进入世界.bat");
        } catch (Exception ex) {
            tip("生成脚本失败：" + ex.getMessage());
        }
    }

    /** 存档行尾三条杠菜单 */
    /** 导入存档 zip：解压到 saves/<压缩包名>/ */
    private void importWorldZip(Path savesDir) {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("选择存档压缩包");
        chooser.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("存档 zip", "*.zip"));
        java.io.File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        String base = file.getName().replaceAll("(?i)\\.zip$", "");
        Path target = savesDir.resolve(base);
        try {
            java.nio.file.Files.createDirectories(target);
            try (var zf = new java.util.zip.ZipFile(file)) {
                var entries = zf.entries();
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    Path out = target.resolve(entry.getName()).normalize();
                    if (!out.startsWith(target)) {
                        continue;
                    }
                    if (entry.isDirectory()) {
                        java.nio.file.Files.createDirectories(out);
                    } else {
                        java.nio.file.Files.createDirectories(out.getParent());
                        try (var in = zf.getInputStream(entry)) {
                            java.nio.file.Files.copy(in, out,
                                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        }
                    }
                }
            }
            tip("已导入存档：" + base);
            select(2, false);
        } catch (Exception ex) {
            tip("导入失败：" + ex.getMessage());
        }
    }

    /** 模组更新检查：按文件名猜 slug，查 Modrinth 最新构建是否与已装版本不同 */
    private void checkModUpdates(Path modsDir, List<Path> files) {
        if (files.isEmpty()) {
            tip("还没有模组");
            return;
        }
        String mc = com.mclauncher.ui.ModCartDrawer.extractMcVersion(instanceId);
        String loader = com.mclauncher.ui.ModCartDrawer.loaderOf(config, instanceId);
        new Thread(() -> {
            java.util.List<com.mclauncher.download.ModrinthApi.DownloadFile> updates =
                    new java.util.ArrayList<>();
            java.util.List<String> titles = new java.util.ArrayList<>();
            for (Path jar : files) {
                try {
                    String fileName = jar.getFileName().toString();
                    String name = fileName.endsWith(".jar")
                            ? fileName.substring(0, fileName.length() - 4) : fileName;
                    // 简单猜 slug：取第一段（-/_/空格 之前）
                    String slug = name.split("[-_ ]")[0];
                    if (slug.length() < 3) {
                        continue;
                    }
                    var result = com.mclauncher.download.ModrinthApi.search(
                            slug, "mod", mc, "relevance", 1, 1);
                    if (result.hits().isEmpty()) {
                        continue;
                    }
                    var file = com.mclauncher.download.ModrinthApi.latestReleaseFileFor(
                            result.hits().get(0).projectId(), mc, loader);
                    if (file == null || fileName.equalsIgnoreCase(file.filename())) {
                        continue;
                    }
                    // 只在"新版本号更高"时才提示，避免把旧版本当成更新（降级）
                    String installedVer = versionOf(fileName);
                    String latestVer = versionOf(file.filename());
                    if (installedVer != null && latestVer != null
                            && compareVersions(latestVer, installedVer) <= 0) {
                        continue;
                    }
                    updates.add(file);
                    String label = result.hits().get(0).title() + " → " + file.filename();
                    // 依赖检查：该版本要求的 required 前置是否已在 mods/ 里
                    try {
                        var versions = com.mclauncher.download.ModrinthApi.versions(
                                result.hits().get(0).projectId());
                        java.util.List<String> missingIds = new java.util.ArrayList<>();
                        for (var v : versions) {
                            if (v.fileName() == null || !v.fileName().equals(file.filename())) {
                                continue;
                            }
                            for (var dep : v.dependencies()) {
                                if ("required".equals(dep.type())
                                        && dep.projectId() != null) {
                                    missingIds.add(dep.projectId());
                                }
                            }
                            break;
                        }
                        if (!missingIds.isEmpty()) {
                            var projects = com.mclauncher.download.ModrinthApi.projectsByIds(missingIds);
                            java.util.List<String> missing = new java.util.ArrayList<>();
                            for (var dep : projects.values()) {
                                boolean installed = false;
                                for (Path other : files) {
                                    if (other.getFileName().toString().toLowerCase()
                                            .contains(dep.slug().toLowerCase())) {
                                        installed = true;
                                        break;
                                    }
                                }
                                if (!installed) {
                                    missing.add(dep.title());
                                }
                            }
                            if (!missing.isEmpty()) {
                                label += "（缺前置：" + String.join("、", missing) + "）";
                            }
                        }
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                    titles.add(label);
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                }
            }
            int total = updates.size();
            javafx.application.Platform.runLater(() -> {
                if (total == 0) {
                    ConfirmDialog.info(this, "模组更新检查", "所有模组看起来都是最新版本");
                    return;
                }
                String summary = "发现 " + total + " 个可能可更新的模组：\n"
                        + String.join("\n", titles.subList(0, Math.min(10, total)));
                ConfirmDialog.show(this, "模组更新", summary,
                        "全部更新", false, () -> {
                            com.mclauncher.AuditLog.write("update",
                                    "confirmed, enqueue " + updates.size());
                            for (int i = 0; i < updates.size(); i++) {
                                var file = updates.get(i);
                                String label = titles.get(i);
                                try {
                                    com.mclauncher.AuditLog.write("update",
                                            "start " + label + " -> " + file.filename());
                                    DownloadCenter.start(label, "Modrinth", task -> {
                                        Path target = modsDir.resolve(file.filename());
                                        DownloadCenter.downloadAuto(
                                                ModrinthApi.rewriteCdn(file.url()), file.url(),
                                                target, task, ModrinthApi.USER_AGENT);
                                        // 删除同名的旧版本 jar，避免新旧并存导致"更新后又提示可更新"
                                        try {
                                            String prefix = file.filename()
                                                    .split("[-_+ ]")[0].toLowerCase(java.util.Locale.ROOT);
                                            try (var stream = java.nio.file.Files.list(modsDir)) {
                                                for (Path old : stream.toList()) {
                                                    String n = old.getFileName().toString()
                                                            .toLowerCase(java.util.Locale.ROOT);
                                                    String newVer = versionOf(file.filename());
                                                    String oldVer = versionOf(n);
                                                    boolean older = oldVer == null || newVer == null
                                                            || compareVersions(newVer, oldVer) > 0;
                                                    if (n.startsWith(prefix) && !old.equals(target)
                                                            && n.endsWith(".jar") && older) {
                                                        java.nio.file.Files.deleteIfExists(old);
                                                        com.mclauncher.AuditLog.write("update",
                                                                "removed old " + old.getFileName());
                                                    }
                                                }
                                            }
                                        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                                        }
                                    });
                                } catch (Throwable ex) {
                                    com.mclauncher.AuditLog.write("update", "enqueue failed: " + ex);
                                }
                            }
                            tip("已加入下载中心：" + total + " 个模组更新");
                        });
            });
        }, "mod-update-check").start();
    }



    /** 资源包拖拽排序：松手后写回 options.txt 的 resourcePacks 顺序 */
    private void enableResourceDragSort(HBox row, VBox holder, Path instanceDir) {
        row.setOnDragDetected(e -> {
            var db = row.startDragAndDrop(javafx.scene.input.TransferMode.MOVE);
            var content = new javafx.scene.input.ClipboardContent();
            content.putString("row");
            db.setContent(content);
            db.setDragView(row.snapshot(null, null));
            e.consume();
        });
        row.setOnDragOver(e -> {
            if (e.getGestureSource() != row
                    && e.getDragboard().hasString()) {
                e.acceptTransferModes(javafx.scene.input.TransferMode.MOVE);
            }
            e.consume();
        });
        row.setOnDragDropped(e -> {
            Node source = (Node) e.getGestureSource();
            if (source != row && source.getParent() == holder) {
                int from = holder.getChildren().indexOf(source);
                int to = holder.getChildren().indexOf(row);
                holder.getChildren().remove(from);
                holder.getChildren().add(to, source);
                java.util.List<String> order = new java.util.ArrayList<>();
                for (Node n : holder.getChildren()) {
                    if (n.getUserData() instanceof Path p) {
                        order.add("file/" + p.getFileName());
                    }
                }
                com.mclauncher.version.ResourcePackOrder.write(instanceDir, order);
                com.mclauncher.AuditLog.write("resourcepack", "drag order -> " + order);
            }
            e.setDropCompleted(true);
            e.consume();
        });
    }

    private Button saveKebab(Path saveDir, HBox row) {
        Button kebab = new Button();
        kebab.getStyleClass().add("row-icon-btn");
        javafx.scene.shape.SVGPath bars = new javafx.scene.shape.SVGPath();
        bars.setContent("M 4 6 H 16 M 4 10 H 16 M 4 14 H 16");
        bars.getStyleClass().add("row-icon-glyph");
        kebab.setGraphic(bars);

        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        javafx.scene.control.MenuItem enter = item("进入世界", "M 4 9 L 14 9 M 10 5 L 14 9 L 10 13 M 3 3.5 V 14.5", () -> {
            String world = saveDir.getFileName().toString();
            if (worldLauncher != null) {
                worldLauncher.accept(instanceId, world);
            } else {
                tip("无法启动：启动器上下文未就绪");
            }
        });
        javafx.scene.control.MenuItem backupWorld = item("备份此世界",
                "M 4 5 H 16 V 16 H 4 Z M 7 5 V 3 H 13 V 5", () -> {
                    try {
                        var zip = com.mclauncher.version.WorldBackup.backup(gameDir, instanceId,
                                saveDir.getFileName().toString());
                        tip("已备份：" + zip.getFileName());
                    } catch (Exception ex) {
                        tip("备份失败：" + ex.getMessage());
                    }
                });
        javafx.scene.control.MenuItem script = item("生成启动脚本",
                () -> generateLaunchScript(saveDir));
        javafx.scene.control.MenuItem manage = item("管理此世界", "M 3 15 L 12 6 L 14 8 L 5 17 L 2.5 17.5 Z M 10.5 4.5 L 13.5 7.5", () -> {
            side.setVisible(false);
            side.setManaged(false);
            sideDivider.setVisible(false);
            sideDivider.setManaged(false);
        WorldDetailView.enterWorld = () -> {
            if (worldLauncher != null) {
                worldLauncher.accept(instanceId, saveDir.getFileName().toString());
            }
        };
        WorldDetailView.afterDelete = () -> select(2);
            javafx.scene.Node worldView = WorldDetailView.build(saveDir, () -> {
                side.setVisible(true);
                side.setManaged(true);
                sideDivider.setVisible(true);
                sideDivider.setManaged(true);
                select(2);
            });
        content.getChildren().setAll(worldView);
        Motion.fadeInUp(worldView);
        });
        com.mclauncher.world.WorldInfo info = com.mclauncher.world.WorldInfo.read(saveDir);
        String seedValue = info.seed() == null || info.seed().isBlank()
                || "—".equals(info.seed()) ? "0" : info.seed();
        String platform = platformOf(info.version());
        javafx.scene.control.MenuItem seed = item("种子地图",
                () -> openWeb("https://www.chunkbase.com/apps/seed-map#seed=" + seedValue
                        + "&platform=" + platform + "&dimension=overworld"));
        javafx.scene.control.MenuItem fortress = item("要塞地图",
                () -> openWeb("https://www.chunkbase.com/apps/stronghold-finder#seed=" + seedValue
                        + "&platform=" + platform));
        javafx.scene.control.MenuItem nether = item("下界要塞地图",
                () -> openWeb("https://www.chunkbase.com/apps/nether-fortress-finder#seed="
                        + seedValue + "&platform=" + platform));
        javafx.scene.control.MenuItem endCity = item("末地城地图",
                () -> openWeb("https://www.chunkbase.com/apps/end-city-finder#seed=" + seedValue
                        + "&platform=" + platform));
        javafx.scene.control.MenuItem export = item("导出此世界", "M 9 3 V 12 M 5.5 8.5 L 9 12 L 12.5 8.5 M 3 15 H 15", () -> exportWorld(saveDir));
        javafx.scene.control.MenuItem del = new javafx.scene.control.MenuItem("删除此世界");
        del.setOnAction(e -> ConfirmDialog.show(this, "删除世界 " + saveDir.getFileName(),
                "世界文件夹会移到回收站（可恢复）。", "删除", true, () -> {
                    boolean ok = com.mclauncher.version.LocalTrash.moveToTrash(
                            Path.of(config.getGameDir()).toAbsolutePath(), saveDir) != null;
                    if (ok && row.getParent() instanceof javafx.scene.layout.VBox parent) {
                        parent.getChildren().remove(row);
                    }
                }));
        javafx.scene.control.MenuItem copy = item("复制此世界", "M 6 6 H 14 V 15 H 6 Z M 4 12 H 3 V 3 H 11 V 4", () -> copyWorld(saveDir));
        javafx.scene.control.MenuItem folder = item("世界文件夹", "M 2.5 5 H 7 L 8.5 7 H 15.5 V 14.5 H 2.5 Z", () -> openFolder(saveDir));

        menu.getItems().addAll(enter, script, backupWorld,
                new javafx.scene.control.SeparatorMenuItem(), manage,
                new javafx.scene.control.SeparatorMenuItem(), seed, fortress, nether, endCity,
                new javafx.scene.control.SeparatorMenuItem(), export, del, copy,
                new javafx.scene.control.SeparatorMenuItem(), folder);
        MenuFx.attach(menu);
        kebab.setOnAction(e -> menu.show(kebab, javafx.geometry.Side.BOTTOM, 0, 4));
        return kebab;
    }

    /** 带线条图标的菜单项（与实例菜单同一套 18×18 网格） */
    private javafx.scene.control.MenuItem item(String text, String svg, Runnable action) {
        javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(text);
        if (svg != null) {
            javafx.scene.shape.SVGPath glyph = new javafx.scene.shape.SVGPath();
            glyph.setContent(svg);
            glyph.getStyleClass().add("menu-glyph");
            mi.setGraphic(glyph);
        }
        mi.setOnAction(e -> action.run());
        return mi;
    }

    private static final java.util.Map<String, String> ICON = buildIcons();

    private static java.util.Map<String, String> buildIcons() {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        map.put("进入世界", "M 4 9 L 14 9 M 10 5 L 14 9 L 10 13 M 3 3.5 V 14.5");
        map.put("生成启动脚本", "M 6 2.5 V 15.5 M 6 3.5 H 13 L 11 6 L 13 8.5 H 6");
        map.put("管理此世界", "M 3 15 L 12 6 L 14 8 L 5 17 L 2.5 17.5 Z M 10.5 4.5 L 13.5 7.5");
        map.put("种子地图", "M 9 2 A 7 7 0 1 1 8.99 2 Z M 2 9 H 16 M 9 2 C 12 5 12 13 9 16 M 9 2 C 6 5 6 13 9 16");
        map.put("要塞地图", "M 3 15 V 6 L 9 3 L 15 6 V 15 Z M 6 15 V 10 H 12 V 15");
        map.put("下界要塞地图", "M 4 13 L 9 4 L 14 13 Z M 3 15 H 15");
        map.put("末地城地图", "M 4 15 V 7 L 9 3 L 14 7 V 15 Z M 7 11 H 11 V 15 H 7");
        map.put("导出此世界", "M 9 3 V 12 M 5.5 8.5 L 9 12 L 12.5 8.5 M 3 15 H 15");
        map.put("删除此世界", "M 7 4 V 3.3 C 7 3.1 7.2 2.9 7.4 2.9 H 10.6 C 10.8 2.9 11 3.1 11 3.3 V 4 M 3.2 4.7 H 14.8 M 4.7 4.7 L 5.5 14.6 C 5.55 15.2 6 15.6 6.6 15.6 H 11.4 C 12 15.6 12.45 15.2 12.5 14.6 L 13.3 4.7");
        map.put("复制此世界", "M 6 6 H 14 V 15 H 6 Z M 4 12 H 3 V 3 H 11 V 4");
        map.put("世界文件夹", "M 2.5 5 H 7 L 8.5 7 H 15.5 V 14.5 H 2.5 Z");
        return map;
    }

    private javafx.scene.control.MenuItem item(String text, Runnable action) {
        javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(text);
        String svg = ICON.get(text);
        if (svg != null) {
            javafx.scene.shape.SVGPath glyph = new javafx.scene.shape.SVGPath();
            glyph.setContent(svg);
            glyph.getStyleClass().add("menu-glyph");
            mi.setGraphic(glyph);
        }
        mi.setOnAction(e -> action.run());
        return mi;
    }

    private void tip(String message) {
        Toast.show(this, message);
    }

    /** 从文件名里取版本号：sodium-fabric-0.9.2+mc26.3.jar -> 0.9.2 */
    private static String versionOf(String fileName) {
        if (fileName == null) {
            return null;
        }
        var m = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)+)")
                .matcher(fileName);
        return m.find() ? m.group(1) : null;
    }

    /** 逐段比较版本号；返回 >0 表示 a 更新 */
    private static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int x = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int y = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static int parseIntSafe(String v) {
        try {
            return Integer.parseInt(v.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    private void exportWorld(Path saveDir) {
        try {
            Path out = Path.of(config.getGameDir()).toAbsolutePath()
                    .resolve(".exports").resolve(saveDir.getFileName() + ".zip");
            Files.createDirectories(out.getParent());
            try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(out))) {
                Path base = saveDir.getParent();
                try (var stream = Files.walk(saveDir)) {
                    for (Path f : stream.filter(Files::isRegularFile).toList()) {
                        zip.putNextEntry(new java.util.zip.ZipEntry(
                                base.relativize(f).toString().replace(java.io.File.separatorChar, '/')));
                        Files.copy(f, zip);
                        zip.closeEntry();
                    }
                }
            }
            tip("已导出到：" + out);
        } catch (Exception e) {
            tip("导出失败：" + e.getMessage());
        }
    }

    private void copyWorld(Path saveDir) {
        try {
            Path target = saveDir.resolveSibling(saveDir.getFileName() + "-copy");
            int n = 1;
            while (Files.exists(target)) {
                target = saveDir.resolveSibling(saveDir.getFileName() + "-copy" + (++n));
            }
            try (var stream = Files.walk(saveDir)) {
                for (Path f : stream.toList()) {
                    Path dst = target.resolve(saveDir.relativize(f).toString());
                    if (Files.isDirectory(f)) {
                        Files.createDirectories(dst);
                    } else {
                        Files.copy(f, dst);
                    }
                }
            }
            select(2);
        } catch (Exception e) {
            tip("复制失败：" + e.getMessage());
        }
    }

    /** 新建存档：写一个最小可用的 level.dat，进游戏后由游戏补全其余数据 */
    private void createWorld(Path savesDir) {
        javafx.scene.control.TextField nameField = new javafx.scene.control.TextField();
        nameField.getStyleClass().add("dialog-field");
        javafx.scene.control.TextField seedField = new javafx.scene.control.TextField();
        seedField.getStyleClass().add("dialog-field");
        seedField.setPromptText("留空则随机");
        javafx.scene.control.ComboBox<String> modeBox = new javafx.scene.control.ComboBox<>();
        modeBox.getItems().addAll("生存", "创造", "冒险", "旁观");
        modeBox.setValue("生存");
        javafx.scene.control.CheckBox cheatsBox = new javafx.scene.control.CheckBox("允许作弊");
        cheatsBox.setSelected(false);

        javafx.stage.Stage stage = new javafx.stage.Stage();
        stage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        stage.initStyle(javafx.stage.StageStyle.TRANSPARENT);
        if (getScene() != null) {
            stage.initOwner(getScene().getWindow());
        }

        Label title = new Label("创建存档");
        title.getStyleClass().add("dialog-title");
        Label hint = new Label("世界会在首次进入时由游戏生成");
        hint.getStyleClass().add("dialog-subtitle");

        javafx.scene.layout.StackPane nameBox = FloatField.wrap(nameField, "世界名称", false);
        javafx.scene.layout.StackPane seedBox = FloatField.wrap(seedField, "种子（可选）", false);

        javafx.scene.control.Button cancel = new javafx.scene.control.Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());
        Label error = new Label();
        error.getStyleClass().add("dialog-error");
        javafx.scene.layout.Region sp = new javafx.scene.layout.Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        javafx.scene.control.Button ok = new javafx.scene.control.Button("创建");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> {
            String name = nameField.getText() == null ? "" : nameField.getText().trim();
            if (name.isEmpty()) {
                error.setText("请输入世界名称");
                return;
            }
            if (name.matches(".*[\\/:*?\"<>|].*")) {
                error.setText("名称不能包含这些字符：/ : * ? < > |");
                return;
            }
            Path worldDir = savesDir.resolve(name);
            if (Files.exists(worldDir)) {
                error.setText("同名存档已存在");
                return;
            }
            boolean ok2 = writeLevelDat(worldDir, name,
                    seedField.getText() == null ? "" : seedField.getText().trim(),
                    modeBox.getValue(), cheatsBox.isSelected());
            if (!ok2) {
                error.setText("创建失败，请检查目录权限");
                return;
            }
            stage.close();
            select(2);
        });
        HBox footer = new HBox(8, error, sp, cancel, ok);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, title, hint, nameBox, seedBox,
                new HBox(10, new Label("游戏模式"), modeBox), cheatsBox, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(420);
        card.setMaxWidth(420);

        javafx.scene.layout.StackPane root = new javafx.scene.layout.StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        scene.getStylesheets().add(
                InstanceDetailPage.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
    }

    /** 写最小 level.dat；游戏首次进入会补全其余字段 */
    private boolean writeLevelDat(Path worldDir, String name, String seed,
                                  String mode, boolean cheats) {
        try {
            Files.createDirectories(worldDir);
            long seedValue = seed.isEmpty()
                    ? new java.util.Random().nextLong()
                    : parseSeed(seed);
            int gameType = switch (mode == null ? "生存" : mode) {
                case "创造" -> 1;
                case "冒险" -> 2;
                case "旁观" -> 3;
                default -> 0;
            };
            java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
            data.put("LevelName", name);
            data.put("GameType", gameType);
            data.put("Difficulty", (byte) 2);
            data.put("allowCommands", (byte) (cheats ? 1 : 0));
            data.put("MapFeatures", (byte) 1);
            data.put("RandomSeed", seedValue);
            data.put("LastPlayed", System.currentTimeMillis());
            data.put("initialized", (byte) 0);
            data.put("SpawnX", 0);
            data.put("SpawnY", 64);
            data.put("SpawnZ", 0);
            data.put("Time", 0L);
            data.put("DayTime", 0L);
            data.put("raining", (byte) 0);
            data.put("thundering", (byte) 0);
            java.util.Map<String, Object> root = new java.util.LinkedHashMap<>();
            root.put("Data", data);
            com.mclauncher.world.NbtWriter.writeGzip(worldDir.resolve("level.dat"), root);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 种子：数字直接转，其余按字符串哈希（与原版行为近似） */
    private static long parseSeed(String seed) {
        try {
            return Long.parseLong(seed);
        } catch (NumberFormatException e) {
            return seed.hashCode();
        }
    }

    private StackPane fileIcon(Path path, ModResourcePage.Category category) {
        StackPane box = new StackPane();
        box.getStyleClass().add("inst-file-icon");
        box.setMinSize(36, 36);
        box.setMaxSize(36, 36);
        box.setPrefSize(36, 36);

        Label letter = new Label(path.getFileName().toString().isEmpty() ? "?"
                : path.getFileName().toString().substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        letter.getStyleClass().add("inst-file-icon-letter");
        box.getChildren().add(letter);

        if (category == ModResourcePage.Category.SHADER) {
            Path cache = iconCacheFile(path);
            if (cache != null && Files.isRegularFile(cache)) {
                showIcon(box, cache);
                return box;
            }
            showSunGlyph(box);
            if (cache != null && !recentlyFailed(cache)) {
                ICON_POOL.submit(() -> {
                    // 与模组一致：先读本地包内自带的图片；包里没有才联网取项目图标
                    boolean ok = extractIcon(path) != null;
                    if (!ok) {
                        ok = fetchShaderIcon(path.getFileName().toString(), cache);
                    }
                    if (ok && Files.isRegularFile(cache)) {
                        javafx.application.Platform.runLater(() -> showIcon(box, cache));
                    } else {
                        markFailed(cache);
                    }
                });
            }
            return box;
        }

        if (category == ModResourcePage.Category.SHADER) {
            Path cache = iconCacheFile(path);
            if (cache != null && Files.isRegularFile(cache)) {
                showIcon(box, cache);
                return box;
            }
            showSunGlyph(box);
            if (cache != null && !recentlyFailed(cache)) {
                ICON_POOL.submit(() -> {
                    // 与模组一致：先读本地包内自带的图片；包里没有才联网取项目图标
                    boolean ok = extractIcon(path) != null;
                    if (!ok) {
                        ok = fetchShaderIcon(path.getFileName().toString(), cache);
                    }
                    if (ok && Files.isRegularFile(cache)) {
                        javafx.application.Platform.runLater(() -> showIcon(box, cache));
                    } else {
                        markFailed(cache);
                    }
                });
            }
            return box;
        }

        Path cached = iconCacheFile(path);
        if (cached != null && Files.isRegularFile(cached)) {
            showIcon(box, cached);
            return box;
        }
        ICON_POOL.submit(() -> {
            Path icon = extractIcon(path);
            if (icon == null) {
                return;
            }
            javafx.application.Platform.runLater(() -> showIcon(box, icon));
        });
        return box;
    }

    /** 把图片塞进图标框（裁圆角替代首字母） */
    private void showIcon(StackPane box, Path imageFile) {
        try {
            javafx.scene.image.Image img = new javafx.scene.image.Image(
                    imageFile.toUri().toString(), 60, 60, true, true);
            if (img.isError()) {
                return;
            }
            javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(img);
            view.setFitWidth(36);
            view.setFitHeight(36);
            view.setPreserveRatio(true);
            javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(36, 36);
            clip.setArcWidth(14);
            clip.setArcHeight(14);
            view.setClip(clip);
            box.getChildren().setAll(view);
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 光影兜底图形（拿不到真实图标时） */
    private void showSunGlyph(StackPane box) {
        javafx.scene.shape.SVGPath sun = new javafx.scene.shape.SVGPath();
        sun.setContent("M 10 7 A 3 3 0 1 1 9.99 7 Z M 10 2.5 L 10 4 "
                + "M 10 12 L 10 13.5 M 2.5 8 L 4 8 M 12 8 L 13.5 8 "
                + "M 4.7 3.7 L 5.8 4.8 M 10.2 10.2 L 11.3 11.3");
        sun.getStyleClass().add("inst-file-icon-glyph");
        box.getChildren().setAll(sun);
    }

    /** 从 Modrinth 按名字找光影项目图标并写入缓存 */
    private boolean fetchShaderIcon(String fileName, Path target) {
        try {
            String base = fileName.replaceFirst("[.][Zz][Ii][Pp]$", "");
            String query = base.replaceAll("[_-].*$", "").trim();
            if (query.isEmpty()) {
                query = base;
            }
            String cachedUrl = ICON_URL_CACHE.get(query);
            if (cachedUrl != null) {
                return downloadIcon(cachedUrl, target);
            }
            String url = "https://api.modrinth.com/v2/search?limit=1&facets="
                    + java.net.URLEncoder.encode("[[\"project_type:shader\"]]", "UTF-8")
                    + "&query=" + java.net.URLEncoder.encode(query, "UTF-8");
            java.net.HttpURLConnection conn =
                    (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(4000);
            conn.setRequestProperty("User-Agent", "ACL/1.0.0");
            if (conn.getResponseCode() != 200) {
                return false;
            }
            String json;
            try (var in = conn.getInputStream()) {
                json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            conn.disconnect();
            var hits = com.google.gson.JsonParser.parseString(json).getAsJsonObject()
                    .getAsJsonArray("hits");
            if (hits == null || hits.isEmpty()) {
                return false;
            }
            String icon = hits.get(0).getAsJsonObject().has("icon_url")
                    ? hits.get(0).getAsJsonObject().get("icon_url").getAsString() : null;
            if (icon == null || icon.isBlank()) {
                return false;
            }
            ICON_URL_CACHE.put(query, icon);
            if (downloadIcon(icon, target)) {
                return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** 下载图标（webp → PNG）并写入缓存 */
    private boolean downloadIcon(String icon, Path target) {
        try {
            java.net.HttpURLConnection img =
                    (java.net.HttpURLConnection) java.net.URI.create(icon).toURL().openConnection();
            img.setConnectTimeout(2500);
            img.setReadTimeout(5000);
            if (img.getResponseCode() != 200) {
                return false;
            }
            // Modrinth 的 icon_url 是 .webp，JavaFX 解不了：先用 ImageIO(WebP) 解码再存成 PNG
            byte[] bytes;
            try (var in = img.getInputStream()) {
                bytes = in.readAllBytes();
            }
            img.disconnect();
            java.awt.image.BufferedImage buffered = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(bytes));
            if (buffered == null) {
                return false;
            }
            if (!javax.imageio.ImageIO.write(buffered, "png", target.toFile())) {
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 失败标记文件：7 天内不再尝试联网，避免每次进分区都等超时 */
    private boolean recentlyFailed(Path cache) {
        try {
            Path flag = cache.resolveSibling(cache.getFileName() + ".none");
            if (!Files.isRegularFile(flag)) {
                return false;
            }
            long age = System.currentTimeMillis() - Files.getLastModifiedTime(flag).toMillis();
            if (age > 7L * 24 * 3600 * 1000) {
                Files.deleteIfExists(flag);
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void markFailed(Path cache) {
        try {
            Files.writeString(cache.resolveSibling(cache.getFileName() + ".none"), "1");
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 图标缓存文件：按「文件名 + 大小 + 修改时间」命名，文件变了自然失效 */
    private Path iconCacheFile(Path path) {
        try {
            long size = Files.size(path);
            long mtime = Files.getLastModifiedTime(path).toMillis();
            String key = Integer.toHexString(
                    (path.getFileName().toString() + size + mtime).hashCode());
            Path dir = com.mclauncher.CachePaths.sub("icons");
            Files.createDirectories(dir);
            return dir.resolve(key + ".png");
        } catch (Exception e) {
            return null;
        }
    }

    /** 从目录或 zip 里取出第一张可用图标并写入缓存；失败返回 null */
    private Path extractIcon(Path path) {
        Path cached = iconCacheFile(path);
        if (cached == null) {
            return null;
        }
        try {
            if (Files.isDirectory(path)) {
                for (String name : new String[]{"icon.png", "pack.png"}) {
                    Path png = path.resolve(name);
                    if (Files.isRegularFile(png)) {
                        Files.copy(png, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        return cached;
                    }
                }
                return null;
            }
            if (!path.toString().toLowerCase().endsWith(".zip")) {
                return null;
            }
            try (var zip = new java.util.zip.ZipFile(path.toFile())) {
                // 资源包用 pack.png；光影常见 pack.png / icon.png / shaders/pack.png
                for (String name : new String[]{"pack.png", "icon.png", "logo.png",
                        "preview.png", "screenshot.png",
                        "shaders/pack.png", "shaders/icon.png",
                        "shaders/preview.png", "shaders/screenshot.png"}) {
                    var entry = zip.getEntry(name);
                    if (entry == null) {
                        continue;
                    }
                    try (var in = zip.getInputStream(entry)) {
                        Files.copy(in, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    return cached;
                }
                // 最后兜底：zip 根目录下的第一张 png（很多光影把预览图放在根目录）
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    var e = entries.nextElement();
                    String name = e.getName().toLowerCase(java.util.Locale.ROOT);
                    if (!name.endsWith(".png") || name.contains("/")
                            || e.getSize() > 400_000) {
                        continue;
                    }
                    try (var in = zip.getInputStream(e)) {
                        Files.copy(in, cached, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    return cached;
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        return null;
    }

    private Node files(String label, List<Path> dirs, String suffix,
                       ModResourcePage.Category category) {
        VBox box = section(label);
        List<Path> files = new ArrayList<>();
        for (Path dir : dirs) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(Files::isRegularFile)
                        .filter(p -> suffix == null || p.getFileName().toString().endsWith(suffix))
                        .forEach(files::add);
            } catch (IOException ignored) {
            }
        }
        files.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()));
        // 操作按钮放列表上方：资源包多时不用滚到底才能点「下载」
        Path first = dirs.isEmpty() ? instanceDir() : dirs.get(0);
        Button open = actionBtn("打开文件夹", "M 3 5.5 C 3 4.7 3.6 4 4.4 4 L 8 4 L 9.5 5.6 L 15.6 5.6 "
                        + "C 16.4 5.6 17 6.3 17 7.1 L 17 14.2 C 17 15 16.4 15.7 15.6 15.7 "
                        + "L 4.4 15.7 C 3.6 15.7 3 15 3 14.2 Z",
                () -> openFolder(first));
        Button download = actionBtn("下载", "M 10 3.5 L 10 12 M 6 8.5 L 10 12.5 L 14 8.5 M 4 15.5 L 16 15.5",
                () -> jumpDownload(category));
        Button manageFiles = actionBtn(fileManageMode ? "退出管理" : "管理",
                "M 3 5.5 L 4.6 7 M 3 10.5 L 4.6 12 M 3 15.5 L 4.6 17 "
                        + "M 7.5 5.5 L 17 5.5 M 7.5 10.5 L 17 10.5 M 7.5 15.5 L 17 15.5",
                null);
        if (fileManageMode) {
            manageFiles.getStyleClass().add("active");
        }
        manageFiles.setOnAction(e -> {
            fileManageMode = !fileManageMode;
            fileSelected.clear();
            select(currentSection, false);
        });
        Button refreshFiles = actionBtn("刷新", "M 10 4 A 6 6 0 1 1 4 10 M 10 4 V 7.5 M 10 4 H 6.5",
                () -> select(currentSection, false));
        HBox fileActions = new HBox(8, open, download, manageFiles, refreshFiles);
        fileActions.setAlignment(Pos.CENTER_LEFT);
        box.getChildren().add(fileActions);

        List<Node> fileRows = new ArrayList<>();
        VBox rowHolder = new VBox(8);
        rowHolder.setFillWidth(true);
        java.util.List<Node> modRows = new java.util.ArrayList<>();
        if (files.isEmpty()) {
            Label empty = new Label("这里还是空的");
            empty.getStyleClass().add("hint");
            box.getChildren().add(empty);
        } else {
            for (Path f : files) {
                HBox row = new HBox(12);
                row.getStyleClass().add("inst-file-row");
                Label name = new Label(f.getFileName().toString());
                name.getStyleClass().add("inst-file-name");
                Label size = new Label(formatSize(fileSize(f)));
                size.getStyleClass().add("hint");
                size.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                if (fileManageMode) {
                    javafx.scene.control.CheckBox pick = new javafx.scene.control.CheckBox();
                    pick.setSelected(fileSelected.contains(f));
                    pick.selectedProperty().addListener((o, a, b) -> {
                        if (b) {
                            fileSelected.add(f);
                        } else {
                            fileSelected.remove(f);
                        }
                    });
                    row.getChildren().add(pick);
                }
                row.getChildren().addAll(fileIcon(f, category), name, sp, size, deleteButton(f, row));
                row.setUserData(f);
                if (category == ModResourcePage.Category.RESOURCE) {
                    enableResourceDragSort(row, rowHolder, baseDir());
                }
                rowHolder.getChildren().add(row);
                fileRows.add(row);
            }
            box.getChildren().add(rowHolder);
        }
        // 资源包/光影：右上角搜索（按文件名过滤）
        javafx.scene.control.TextField search = new javafx.scene.control.TextField();
        search.setPromptText("搜索" + category.title() + "…");
        search.getStyleClass().add("detail-search");
        search.setPrefWidth(170);
        search.setMaxWidth(170);
        search.textProperty().addListener((o, a, b) -> {
            String q = b == null ? "" : b.trim().toLowerCase();
            for (Node n : fileRows) {
                boolean show = matches(rowText(n), q);
                n.setVisible(show);
                n.setManaged(show);
            }
        });
        javafx.scene.layout.Region searchSpacer = new javafx.scene.layout.Region();
        HBox.setHgrow(searchSpacer, Priority.ALWAYS);
        fileActions.getChildren().addAll(searchSpacer, search);

        if (fileManageMode) {
            Label sel = new Label("已选 " + fileSelected.size() + " 项");
            sel.getStyleClass().add("hint");
            Button all = actionBtn("全选", "M 3 5 L 8 10 L 15 3", null);
            all.setOnAction(e -> {
                for (Path f : files) {
                    fileSelected.add(f);
                }
                select(currentSection, false);
            });
            Button up = actionBtn("上移", "M 10 14 L 10 4 M 5 9 L 10 4 L 15 9", null);
            up.setDisable(fileSelected.isEmpty());
            up.setOnAction(e -> {
                if (!fileSelected.isEmpty()) {
                    String name = fileSelected.iterator().next().getFileName().toString();
                    com.mclauncher.version.ResourcePackOrder.move(baseDir(), name, -1);
                    select(currentSection, false);
                }
            });
            Button down = actionBtn("下移", "M 10 6 L 10 16 M 5 11 L 10 16 L 15 11", null);
            down.setDisable(fileSelected.isEmpty());
            down.setOnAction(e -> {
                if (!fileSelected.isEmpty()) {
                    String name = fileSelected.iterator().next().getFileName().toString();
                    com.mclauncher.version.ResourcePackOrder.move(baseDir(), name, 1);
                    select(currentSection, false);
                }
            });
            Button delete = actionBtn("删除选中",
                    "M 4 5 L 16 5 M 2.5 5 L 3.5 18 L 16.5 18 L 17.5 5 "
                            + "M 7 5 L 7 2.5 L 13 2.5 L 13 5", null);
            delete.setDisable(fileSelected.isEmpty());
            delete.setOnAction(e -> {
                int n = 0;
                for (Path f : new ArrayList<>(fileSelected)) {
                    try {
                        com.mclauncher.version.LocalTrash.deleteForcefully(f);
                        n++;
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                }
                com.mclauncher.AuditLog.write("files", "batch delete " + n);
                fileSelected.clear();
                select(currentSection, false);
            });
            HBox bulk = category == ModResourcePage.Category.RESOURCE
                    ? new HBox(8, sel, all, up, down, delete)
                    : new HBox(8, sel, all, delete);
            bulk.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(bulk);
        }
        CardAnimator.playStaggered(new java.util.ArrayList<>(fileRows));
        return scroll(box);
    }


    /** 列表搜索框：按行内文字过滤，行集合变化时重新应用 */
    private javafx.scene.control.TextField searchField(String hint, VBox rows) {
        javafx.scene.control.TextField field = new javafx.scene.control.TextField();
        field.setPromptText(hint);
        field.getStyleClass().add("detail-search");
        field.setPrefWidth(170);
        field.setMaxWidth(170);
        Runnable apply = () -> {
            String q = field.getText() == null ? "" : field.getText().trim().toLowerCase();
            for (Node n : rows.getChildren()) {
                Object extra = n.getProperties().get("searchText");
                String haystack = rowText(n) + " "
                        + (extra instanceof String str ? str.toLowerCase() : "");
                boolean show = matches(haystack, q);
                n.setVisible(show);
                n.setManaged(show);
            }
        };
        field.textProperty().addListener((o, a, b) -> apply.run());
        rows.getChildren().addListener(
                (javafx.collections.ListChangeListener<Node>) c -> apply.run());
        return field;
    }

    /** 关键词匹配：原样匹配 + 中文经词典转英文后匹配（如「优化」→ optimization） */
    private static boolean matches(String rowText, String query) {
        String q = query.trim().toLowerCase();
        if (q.isEmpty()) {
            return true;
        }
        if (rowText.contains(q)) {
            return true;
        }
        if (q.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp)
                == Character.UnicodeScript.HAN)) {
            String translated = com.mclauncher.download.ModSearchTranslator
                    .translate(q).toLowerCase();
            if (!translated.isBlank() && !translated.equals(q)) {
                for (String token : translated.split("\s+")) {
                    if (token.length() >= 3 && rowText.contains(token)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 汇总一行里所有 Label 文字，供搜索匹配 */
    private static String rowText(Node node) {
        StringBuilder sb = new StringBuilder();
        collectText(node, sb);
        return sb.toString().toLowerCase();
    }

    private static void collectText(Node node, StringBuilder sb) {
        if (node instanceof javafx.scene.control.Labeled l && l.getText() != null) {
            sb.append(l.getText()).append(' ');
        }
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectText(child, sb);
            }
        }
    }

    /** 详情页的安静动作按钮：图标 + 文字，无描边 */
    private Button actionBtn(String text, String svg, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("detail-action");
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent(svg);
        icon.getStyleClass().add("detail-action-glyph");
        button.setGraphic(icon);
        button.setGraphicTextGap(6);
        if (action != null) {
            button.setOnAction(e -> action.run());
        }
        return button;
    }

    /** 模组管理：启用/禁用（改后缀 .disabled）、删除、拖入安装，布局参照 HMCL 的模组列表。 */
    private Node modsSection() {
        VBox box = section("模组");
        Path modsDir = instanceDir().resolve("mods");
        try {
            Files.createDirectories(modsDir);
        } catch (IOException ignored) {
        }

        VBox rows = new VBox(8);
        VBox.setVgrow(rows, Priority.ALWAYS);
        List<Node> modRows = new ArrayList<>();
        // 只列当前实例的 mods；全局 mods/ 里的内容属于"非隔离"共用目录，
        // 混在一起会出现"装了 Forge 却看到 Fabric 模组"的错觉
        List<Path> files = listModFiles(List.of(modsDir));
        com.mclauncher.AuditLog.write("mods", "instanceId=" + instanceId + " dir=" + modsDir
                + " exists=" + Files.isDirectory(modsDir) + " count=" + files.size());
        modSelected.removeIf(p -> !Files.exists(p));

        Label count = new Label(files.isEmpty() ? "" : "正在读取模组…");
        count.getStyleClass().add("hint");

        // 元数据（解压 jar 读 fabric.mod.json + 图标）放到后台，避免双击实例时卡顿
        Thread loader = new Thread(() -> {
            List<ModItem> items = new ArrayList<>();
            for (Path f : files) {
                try {
                    ModMeta.Info meta = ModMeta.read(f);
                    javafx.scene.image.Image icon = null;
                    if (meta != null && meta.icon() != null && meta.icon().length > 0) {
                        try {
                            icon = new javafx.scene.image.Image(
                                    new java.io.ByteArrayInputStream(meta.icon()), 40, 40, true, true);
                        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                        }
                    }
                    items.add(new ModItem(f, meta, icon));
                } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    items.add(new ModItem(f, null, null));
                }
            }
            Platform.runLater(() -> {
                rows.getChildren().clear();
                if (items.isEmpty()) {
                    Label emptyTitle = new Label("还没有模组");
                    emptyTitle.getStyleClass().add("inst-empty-title");
                    Label emptyHint = new Label("把 .jar 拖进这个窗口即可安装");
                    emptyHint.getStyleClass().add("hint");
                    VBox empty = new VBox(6, emptyTitle, emptyHint);
                    empty.setAlignment(Pos.CENTER);
                    VBox.setVgrow(empty, Priority.ALWAYS);
                    rows.getChildren().add(empty);
                    count.setText("");
                    return;
                }
                count.setText(files.size() + " 个文件 · " + enabledCount(files) + " 个已启用");
                modCountUpdater = () -> {
                    int on = 0;
                    int total = 0;
                    for (Node n : rows.getChildren()) {
                        if (n.getProperties().containsKey("enabled")) {
                            total++;
                            if (Boolean.TRUE.equals(n.getProperties().get("enabled"))) {
                                on++;
                            }
                        }
                    }
                    count.setText(total + " 个文件 · " + on + " 个已启用");
                };
                // 分帧插入：每帧 10 行，避免一次性创建 80+ 个节点造成掉帧
                modItemsCache = items;
                renderModRows(rows, modRows, items, 0);
            });
        }, "mods-loader");
        loader.setDaemon(true);
        loader.start();

        Button open = actionBtn("打开文件夹",
                "M 3 5.5 C 3 4.7 3.6 4 4.4 4 L 8 4 L 9.5 5.6 L 15.6 5.6 "
                        + "C 16.4 5.6 17 6.3 17 7.1 L 17 14.2 C 17 15 16.4 15.7 15.6 15.7 "
                        + "L 4.4 15.7 C 3.6 15.7 3 15 3 14.2 Z",
                () -> openFolder(modsDir));

        Button downloadMods = actionBtn("下载模组",
                "M 10 3.5 L 10 12 M 6 8.5 L 10 12.5 L 14 8.5 M 4 15.5 L 16 15.5",
                () -> jumpDownload(ModResourcePage.Category.MOD));

        Region actionsSpacer = new Region();
        HBox.setHgrow(actionsSpacer, Priority.ALWAYS);
        Button manage = actionBtn(modSelectMode ? "退出管理" : "管理",
                "M 3 5.5 L 4.6 7 M 3 10.5 L 4.6 12 M 3 15.5 L 4.6 17 "
                        + "M 7.5 5.5 L 17 5.5 M 7.5 10.5 L 17 10.5 M 7.5 15.5 L 17 15.5",
                null);
        if (modSelectMode) {
            manage.getStyleClass().add("active");
        }
        manage.setOnAction(e -> {
            modSelectMode = !modSelectMode;
            modSelected.clear();
            select(0, false);
        });
        Button checkUpdates = actionBtn("检查更新",
                "M 10 3 A 7 7 0 1 1 3 10 M 10 3 V 7 M 10 3 H 6",
                () -> checkModUpdates(modsDir, files));
        Button refreshMods = actionBtn("刷新", "M 10 4 A 6 6 0 1 1 4 10 M 10 4 V 7.5 M 10 4 H 6.5",
                () -> select(0, false));
        HBox actions = new HBox(8, open, downloadMods, checkUpdates, refreshMods, manage,
                actionsSpacer,
                modSearchField(rows, modRows));
        actions.setAlignment(Pos.CENTER_LEFT);

        box.getChildren().addAll(actions, rows);

        if (modSelectMode) {
            Label sel = new Label("已选 " + modSelected.size() + " 项");
            sel.getStyleClass().add("hint");
            Button disable = actionBtn("禁用", "M 4 10 L 16 10", null);
            disable.setDisable(modSelected.isEmpty());
            disable.setOnAction(e -> bulkToggleMods(false));
            Button enable = actionBtn("启用", "M 10 4 L 10 16 M 4 10 L 16 10", null);
            enable.setDisable(modSelected.isEmpty());
            enable.setOnAction(e -> bulkToggleMods(true));
            Button delete = actionBtn("删除",
                    "M 4 5 L 16 5 M 2.5 5 L 3.5 18 L 16.5 18 L 17.5 5 "
                            + "M 7 5 L 7 2.5 L 13 2.5 L 13 5", null);
            delete.setDisable(modSelected.isEmpty());
            delete.setOnAction(e -> bulkDeleteMods());
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            Button done = new Button("完成");
            done.getStyleClass().add("btn-primary");
            done.setOnAction(e -> {
                modSelectMode = false;
                modSelected.clear();
                select(0);
            });
            HBox bar = new HBox(8, sel, disable, enable, delete, sp, done);
            bar.setAlignment(Pos.CENTER_LEFT);
            bar.setPadding(new Insets(6, 0, 0, 0));
            boolean hasSel = !modSelected.isEmpty();
            bar.setVisible(hasSel);
            bar.setManaged(hasSel);
            modBar = bar;
            modSelLabel = sel;
            modBarButtons = new Button[]{disable, enable, delete};
            box.getChildren().add(bar);
        } else {
            modBar = null;
            modSelLabel = null;
            modBarButtons = null;
        }

        installModDrop(box, modsDir);
        ScrollPane sectionScroll = scroll(box);
        sectionScroll.vvalueProperty().addListener((o, a, b) -> {
            if (b != null && b.doubleValue() > 0.92 && modLoadMore != null && !modAutoLoading) {
                modAutoLoading = true;
                javafx.application.Platform.runLater(() -> {
                    Runnable next = modLoadMore;
                    modLoadMore = null;
                    try {
                        if (next != null) {
                            next.run();
                        }
                    } finally {
                        modAutoLoading = false;
                    }
                });
            }
        });
        return sectionScroll;
    }

    /** 选中状态变化：只更新样式与底部按钮，不重建列表（避免闪烁） */
    private void updateModSelectionUi() {
        // 遍历当前分区内的卡片，按选中集合恢复样式与复选框
        refreshSelectionStyles(content);
        if (modBar != null) {
            boolean hasSel = !modSelected.isEmpty();
            modBar.setVisible(hasSel);
            modBar.setManaged(hasSel);
            if (modSelLabel != null) {
                modSelLabel.setText("已选 " + modSelected.size() + " 项");
            }
            if (modBarButtons != null) {
                for (Button b : modBarButtons) {
                    b.setDisable(!hasSel);
                }
            }
        }
    }

    /** 递归刷新卡片选中态（勾选框 + 高亮） */
    private void refreshSelectionStyles(Node node) {
        if (node instanceof HBox row && row.getStyleClass().contains("inst-mod-card")) {
            Object fileObj = row.getUserData();
            boolean selected = fileObj instanceof Path p && modSelected.contains(p);
            row.getStyleClass().remove("inst-mod-card-selected");
            if (selected) {
                row.getStyleClass().add("inst-mod-card-selected");
            }
            for (Node child : row.getChildren()) {
                if (child instanceof CheckBox cb && Boolean.TRUE.equals(cb.getProperties().get("modSelect"))) {
                    cb.setSelected(selected);
                }
            }
        }
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                refreshSelectionStyles(child);
            }
        }
    }

    /** 批量启用/禁用 */
    private void bulkToggleMods(boolean enable) {
        for (Path file : new ArrayList<>(modSelected)) {
            String name = file.getFileName().toString();
            boolean disabled = name.endsWith(".disabled");
            if (enable == !disabled) {
                continue;
            }
            Path target = enable
                    ? file.resolveSibling(name.substring(0, name.length() - ".disabled".length()))
                    : file.resolveSibling(name + ".disabled");
            try {
                Files.move(file, target);
            } catch (IOException ignored) {
            }
        }
        modSelected.clear();
        select(0);
    }

    /** 批量删除（先确认） */
    private void bulkDeleteMods() {
        int n = modSelected.size();
        ConfirmDialog.show(this, "删除 " + n + " 个模组",
                "选中的文件将被物理删除，此操作不可恢复。", "删除", true, () -> {
                    for (Path file : new ArrayList<>(modSelected)) {
                        try {
                            Files.deleteIfExists(file);
                        } catch (IOException ignored) {
                        }
                    }
                    modSelected.clear();
                    select(0);
                });
    }


    /** 每帧插入一小批模组行；全部插入后播放入场动画 */
    /** 分批渲染：首屏最多 MOD_RENDER_CAP 行，其余通过「显示更多」追加 */
    private void renderModRows(VBox rows, List<Node> modRows, List<ModItem> items, int start) {
        modLoadMore = null;
        int end = Math.min(items.size(), start + MOD_RENDER_CAP);
        List<Node> added = new ArrayList<>();
        for (int i = start; i < end; i++) {
            ModItem item = items.get(i);
            try {
                Node row = modRow(item.file(), item.meta(), item.icon());
                rows.getChildren().add(row);
                modRows.add(row);
                added.add(row);
            } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
            }
        }
        // 与资源包/光影列表保持同一套入场动画
        CardAnimator.playStaggered(added);
        int remaining = items.size() - end;
        if (remaining > 0) {
            Button more = new Button("显示更多（还有 " + remaining + " 个）");
            more.getStyleClass().add("history-clear");
            Runnable loadNext = () -> {
                if (rows.getChildren().contains(more)) {
                    rows.getChildren().remove(more);
                    renderModRows(rows, modRows, items, end);
                }
            };
            more.setOnAction(e -> loadNext.run());
            modLoadMore = loadNext;
            rows.getChildren().add(more);
        }
    }

    /** 模组搜索：按缓存元数据过滤后重建列表，未渲染的行也能被搜到 */
    private javafx.scene.control.TextField modSearchField(VBox rows, List<Node> modRows) {
        javafx.scene.control.TextField field = new javafx.scene.control.TextField();
        field.setPromptText("搜索模组…");
        field.getStyleClass().add("detail-search");
        field.setPrefWidth(170);
        field.setMaxWidth(170);
        field.textProperty().addListener((o, a, b) -> {
            String q = b == null ? "" : b.trim().toLowerCase();
            rows.getChildren().clear();
            modRows.clear();
            if (q.isEmpty()) {
                renderModRows(rows, modRows, modItemsCache, 0);
                return;
            }
            List<ModItem> filtered = new ArrayList<>();
            for (ModItem item : modItemsCache) {
                if (matchesQuery(item, q)) {
                    filtered.add(item);
                }
            }
            if (filtered.isEmpty()) {
                Label empty = new Label("没有匹配的模组");
                empty.getStyleClass().add("hint");
                rows.getChildren().add(empty);
                return;
            }
            renderModRows(rows, modRows, filtered, 0);
        });
        return field;
    }

    private static boolean matchesQuery(ModItem item, String q) {
        StringBuilder sb = new StringBuilder(item.file().getFileName().toString());
        ModMeta.Info meta = item.meta();
        if (meta != null) {
            sb.append(' ').append(meta.name()).append(' ').append(meta.version())
                    .append(' ').append(meta.loader()).append(' ').append(meta.description());
        }
        return sb.toString().toLowerCase().contains(q);
    }

    /** 启用/禁用开关：30×18 胶囊轨道 + 白色圆钮，可点击切换 */
    private javafx.scene.layout.StackPane modSwitch(boolean on, java.util.function.Consumer<Boolean> onChange) {
        javafx.scene.shape.Rectangle track = new javafx.scene.shape.Rectangle(30, 18);
        track.setArcWidth(18);
        track.setArcHeight(18);
        track.getStyleClass().add("mod-switch-track");

        javafx.scene.shape.Circle knob = new javafx.scene.shape.Circle(6.5);
        knob.getStyleClass().add("mod-switch-knob");
        knob.setTranslateX(on ? 6 : -6);
        knob.setMouseTransparent(true);

        javafx.scene.layout.StackPane box = new javafx.scene.layout.StackPane(track, knob);
        box.getStyleClass().add("mod-switch");
        box.setMinSize(30, 18);
        box.setPrefSize(30, 18);
        box.setMaxSize(30, 18);
        applySwitch(box, on);
        box.setOnMouseClicked(e -> {
            boolean next = !box.getProperties().containsKey("on")
                    || !Boolean.TRUE.equals(box.getProperties().get("on"));
            applySwitch(box, next);
            onChange.accept(next);
            e.consume();
        });
        return box;
    }

    /** 切换开关外观（底色 + 圆钮位置，120ms 快起轻收） */
    private void applySwitch(javafx.scene.layout.StackPane box, boolean on) {
        box.getProperties().put("on", on);
        box.getStyleClass().remove("mod-switch-on");
        if (on) {
            box.getStyleClass().add("mod-switch-on");
        }
        if (box.getChildren().size() < 2) {
            return;
        }
        javafx.scene.Node knob = box.getChildren().get(1);
        double target = on ? 6 : -6;
        javafx.beans.property.DoubleProperty x =
                new javafx.beans.property.SimpleDoubleProperty(knob.getTranslateX());
        x.addListener((o, a, b) -> knob.setTranslateX(b.doubleValue()));
        new javafx.animation.Timeline(new javafx.animation.KeyFrame(
                javafx.util.Duration.millis(120),
                new javafx.animation.KeyValue(x, target, Motion.EASE_OUT))).play();
    }

    private HBox modRow(Path file) {
        return modRow(file, ModMeta.read(file), null);
    }

    private HBox modRow(Path file, ModMeta.Info meta) {
        return modRow(file, meta, null);
    }

    private HBox modRow(Path file, ModMeta.Info meta, javafx.scene.image.Image preloadedIcon) {
        boolean enabled = !file.getFileName().toString().endsWith(".disabled");

        StackPane icon = new StackPane();
        icon.getStyleClass().add("inst-mod-icon");
        icon.setMinSize(40, 40);
        icon.setPrefSize(40, 40);
        icon.setMaxSize(40, 40);
        Image preloaded = preloadedIcon;
        if (preloaded != null && !preloaded.isError()) {
            ImageView view = new ImageView(preloaded);
            view.setFitWidth(40);
            view.setFitHeight(40);
            view.setPreserveRatio(true);
            Rectangle clip = new Rectangle(40, 40);
            clip.setArcWidth(20);
            clip.setArcHeight(20);
            view.setClip(clip);
            icon.getChildren().add(view);
        } else if (meta != null && meta.icon() != null && meta.icon().length > 0) {
            Image img = new Image(new java.io.ByteArrayInputStream(meta.icon()), 40, 40, true, true);
            if (!img.isError()) {
                ImageView view = new ImageView(img);
                view.setFitWidth(40);
                view.setFitHeight(40);
                view.setPreserveRatio(true);
                Rectangle clip = new Rectangle(40, 40);
                clip.setArcWidth(20);
                clip.setArcHeight(20);
                view.setClip(clip);
                icon.getChildren().add(view);
            }
        }
        if (icon.getChildren().isEmpty()) {
            int hue = Math.abs(file.getFileName().toString().hashCode()) % 360;
            icon.setBackground(new javafx.scene.layout.Background(
                    new javafx.scene.layout.BackgroundFill(
                            javafx.scene.paint.Color.hsb(hue, 0.16, 0.97),
                            new javafx.scene.layout.CornerRadii(10), Insets.EMPTY)));
            Label letter = new Label(meta.name().isEmpty() ? "?" : meta.name().substring(0, 1));
            letter.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: "
                    + toHex(javafx.scene.paint.Color.hsb(hue, 0.42, 0.62)) + ";");
            icon.getChildren().add(letter);
        }

        Label title = new Label(meta.name());
        title.getStyleClass().addAll("inst-file-name", enabled ? "" : "inst-file-name-disabled");

        HBox tags = new HBox(6);
        if (!meta.loader().isBlank()) {
            tags.getChildren().add(chip(meta.loader()));
        }
        if (!meta.version().isBlank()) {
            tags.getChildren().add(chip(meta.version()));
        }
        if (!enabled) {
            tags.getChildren().add(chip("已禁用"));
        }

        Label desc = new Label(meta.description());
        desc.getStyleClass().add("hint");
        desc.setMaxWidth(560);
        desc.setWrapText(false);
        if (meta.description().isBlank()) {
            desc.setVisible(false);
            desc.setManaged(false);
        }

        VBox info = new VBox(3, title, tags, desc);
        info.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(info, Priority.ALWAYS);

        Label size = new Label(formatSize(fileSize(file)));
        size.getStyleClass().add("hint");
        size.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);

        CheckBox select = new CheckBox();
        select.getProperties().put("modSelect", Boolean.TRUE);
        select.setSelected(modSelected.contains(file));
        select.setOnAction(e -> {
            if (select.isSelected()) {
                modSelected.add(file);
            } else {
                modSelected.remove(file);
            }
            updateModSelectionUi();
        });

        final HBox[] rowRef = new HBox[1];
        javafx.scene.layout.StackPane toggle = modSwitch(enabled, on -> {
            Path moved = toggleMod((Path) rowRef[0].getProperties()
                    .getOrDefault("modPath", file), on);
            rowRef[0].getProperties().put("modPath", moved);
            rowRef[0].getProperties().put("enabled", on);
            title.getStyleClass().remove("inst-file-name-disabled");
            if (!on) {
                title.getStyleClass().add("inst-file-name-disabled");
            }
            boolean hasChip = tags.getChildren().stream()
                    .anyMatch(n -> n instanceof Label l && "已禁用".equals(l.getText()));
            if (on && hasChip) {
                tags.getChildren().removeIf(n -> n instanceof Label l && "已禁用".equals(l.getText()));
            } else if (!on && !hasChip) {
                tags.getChildren().add(chip("已禁用"));
            }
            if (modCountUpdater != null) {
                modCountUpdater.run();
            }
        });

        Button delete = new Button();
        delete.getStyleClass().add("row-icon-btn");
        SVGPath x = new SVGPath();
        x.setContent("M 4 5 L 16 5 M 2.5 5 L 3.5 18 L 16.5 18 L 17.5 5 "
                + "M 7 5 L 7 2.5 L 13 2.5 L 13 5 M 8 8 L 8 15 M 12 8 L 12 15");
        x.getStyleClass().add("row-icon-glyph");
        delete.setGraphic(x);
        delete.setOnAction(e -> deleteMod((Path) (rowRef[0] != null
                ? rowRef[0].getProperties().getOrDefault("modPath", file) : file)));

        HBox row;
        if (modSelectMode) {
            row = new HBox(12, select, icon, info, size);
        } else {
            row = new HBox(12, icon, info, size, toggle, delete);
        }
        row.getStyleClass().add("inst-mod-card");
        row.setUserData(file);
        row.getProperties().put("searchText", (file.getFileName().toString() + " "
                + (meta == null ? "" : meta.name() + " " + meta.version() + " "
                + meta.loader() + " " + meta.description())).toLowerCase());
        row.getProperties().put("modPath", file);
        row.getProperties().put("enabled", enabled);
        rowRef[0] = row;
        if (modSelected.contains(file)) {
            row.getStyleClass().add("inst-mod-card-selected");
        }
        row.setAlignment(Pos.CENTER_LEFT);
        if (modSelectMode) {
            row.setCursor(javafx.scene.Cursor.HAND);
            row.setOnMouseClicked(e -> {
                if (modSelected.contains(file)) {
                    modSelected.remove(file);
                } else {
                    modSelected.add(file);
                }
                updateModSelectionUi();
            });
        }
        return row;
    }

    private Label chip(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("res-tag");
        return l;
    }

    /** 启用/禁用：只改文件名后缀，返回移动后的路径；调用方就地更新这一行，不重建列表 */
    private Path toggleMod(Path file, boolean enable) {
        String n = file.getFileName().toString();
        String base = n.endsWith(".disabled") ? n.substring(0, n.length() - ".disabled".length()) : n;
        Path target = file.resolveSibling(enable ? base : base + ".disabled");
        try {
            if (target.equals(file)) {
                return file;
            }
            Files.move(file, target);
            return target;
        } catch (IOException e) {
            return file;
        }
    }

    private void deleteMod(Path file) {
        ConfirmDialog.show(this, "删除 " + modDisplayName(file),
                "文件将从 mods 目录移除，无法撤销。", "删除", true, () -> {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException ignored) {
                    }
                    select(0);
                });
    }

    /** 拖入安装：接受 .jar / .zip，复制到 mods 目录（同名覆盖）。 */
    private void installModDrop(Node target, Path modsDir) {
        target.setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) {
                e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        target.setOnDragDropped(e -> {
            boolean ok = false;
            for (File f : e.getDragboard().getFiles()) {
                String n = f.getName().toLowerCase();
                if (!f.isFile() || !(n.endsWith(".jar") || n.endsWith(".zip"))) {
                    continue;
                }
                try {
                    Files.copy(f.toPath(), modsDir.resolve(f.getName()), StandardCopyOption.REPLACE_EXISTING);
                    ok = true;
                } catch (IOException ignored) {
                }
            }
            e.setDropCompleted(ok);
            e.consume();
            select(0);
        });
    }

    private List<Path> listModFiles(List<Path> dirs) {
        List<Path> files = new ArrayList<>();
        for (Path dir : dirs) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(Files::isRegularFile).forEach(files::add);
            } catch (IOException ignored) {
            }
        }
        files.sort(Comparator.comparing(p -> modDisplayName(p).toLowerCase()));
        return files;
    }

    private static String modDisplayName(Path f) {
        String n = f.getFileName().toString();
        return n.endsWith(".disabled") ? n.substring(0, n.length() - ".disabled".length()) : n;
    }

    private static long enabledCount(List<Path> files) {
        return files.stream().filter(f -> !f.getFileName().toString().endsWith(".disabled")).count();
    }

    private Node logs() {
        VBox box = section("日志");
        TextArea area = new TextArea();
        area.getStyleClass().add("inst-log");
        area.setEditable(false);
        area.setWrapText(false);
        Path log = gameDir.resolve("logs").resolve("latest.log");
        if (Files.isRegularFile(log)) {
            try {
                List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
                int from = Math.max(0, lines.size() - 300);
                area.setText(String.join("\n", lines.subList(from, lines.size())));
                area.positionCaret(area.getLength());
            } catch (IOException e) {
                area.setText("读取日志失败：" + e.getMessage());
            }
        } else {
            // 空状态：用占位卡片代替一行生硬的说明文字
            Label title = new Label("还没有日志");
            title.getStyleClass().add("inst-empty-title");
            Label hint = new Label("启动一次游戏后，这里会显示最新的运行日志");
            hint.getStyleClass().add("inst-empty-hint");
            VBox empty = new VBox(6, title, hint);
            empty.setAlignment(Pos.CENTER);
            empty.getStyleClass().add("inst-log-empty");
            VBox.setVgrow(empty, Priority.ALWAYS);
            box.getChildren().add(empty);
            return scroll(box);
        }
        VBox.setVgrow(area, Priority.ALWAYS);
        box.getChildren().add(area);
        return scroll(box);
    }

    private Node settings() {
        VBox box = section("设置");
        box.getChildren().add(infoRow("当前游戏目录", gameDir.toString()));
        Label tip = new Label("自定义文件位置会改变整个启动器的游戏目录（实例、模组、存档都跟着走）。");
        tip.getStyleClass().add("hint");
        tip.setWrapText(true);
        Button choose = new Button("自定义文件位置…");
        choose.getStyleClass().add("btn-secondary");
        Label result = new Label();
        result.getStyleClass().add("hint");
        choose.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("选择游戏目录");
            Path current = Path.of(config.getGameDir());
            if (Files.isDirectory(current)) {
                chooser.setInitialDirectory(current.toFile());
            }
            var dir = chooser.showDialog(getScene() == null ? null : getScene().getWindow());
            if (dir == null) {
                return;
            }
            config.setGameDir(dir.getAbsolutePath());
            configManager.save(config);
            result.setText("已保存：" + dir.getAbsolutePath() + "（重新打开启动器后生效）");
        });
        box.getChildren().addAll(tip, choose, result);
        return scroll(box);
    }


    /** 实例级启动设置：留空/0 表示跟随全局 */
    /** 设置分组：小标题 + 若干行，底部发丝分隔 */
    private static int parseInt(String text) {
        try {
            return text == null || text.isBlank() ? 0 : Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private VBox section(String name) {
        VBox box = new VBox(12);
        box.getStyleClass().add("inst-section");
        box.setMaxWidth(Double.MAX_VALUE);
        Label t = new Label(name);
        t.getStyleClass().add("section-title");
        box.getChildren().add(t);
        return box;
    }

    private HBox infoRow(String key, String value) {
        Label k = new Label(key);
        k.getStyleClass().add("hint");
        k.setMinWidth(84);
        Label v = new Label(value);
        v.getStyleClass().add("inst-info-value");
        HBox row = new HBox(12, k, v);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private ScrollPane scroll(Node node) {
        if (node instanceof VBox box) {
            box.setMaxHeight(Double.MAX_VALUE);
        }
        ScrollPane sp = new ScrollPane(node);
        SmoothScroll.install(sp);
        sp.setFitToWidth(true);
        sp.setFitToHeight(true);
        sp.setMaxWidth(Double.MAX_VALUE);
        sp.setMaxHeight(Double.MAX_VALUE);
        sp.getStyleClass().add("inst-scroll");
        return sp;
    }

    private void openFolder(Path dir) {
        try {
            Files.createDirectories(dir);
            new ProcessBuilder("explorer.exe", dir.toAbsolutePath().toString()).start();
        } catch (IOException ignored) {
        }
    }

    private static long fileSize(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            return 0;
        }
    }

    private static long dirSize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).mapToLong(InstanceDetailPage::fileSize).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    /** 目录最后修改时间（yyyy-MM-dd HH:mm），失败返回"—" */
    private static String formatModified(Path dir) {
        try {
            long t = Files.getLastModifiedTime(dir).toMillis();
            return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                    .format(java.time.LocalDateTime.ofInstant(
                            java.time.Instant.ofEpochMilli(t),
                            java.time.ZoneId.systemDefault()));
        } catch (Exception e) {
            return "—";
        }
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format("%.1f MB", bytes / 1024.0 / 1024);
        }
        return String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024);
    }
}
