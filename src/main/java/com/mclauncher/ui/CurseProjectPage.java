package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.CurseForgeClient;
import com.mclauncher.download.DownloadCenter;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** CurseForge 项目详情：布局与 Modrinth 版本页一致 */
public class CurseProjectPage extends VBox {

    private final LauncherConfig config;
    private final String instanceId;
    private final String projectId;
    private final String initialTitle;
    private final Runnable onBack;
    private final CurseForgeClient client;

    private final Label titleLabel = new Label();
    private final Label subLabel = new Label();
    private final Label statusLabel = new Label();
    private final StackPane modIcon = new StackPane();
    private final FlowPane tagRow = new FlowPane(6, 6);
    private final VBox headText = new VBox(4);
    private final VBox depBox = new VBox(8);
    private final VBox versionList = new VBox(10);
    private final Button downloadBtn = new Button("下载");
    private final CheckBox showBeta = new CheckBox("包含测试版");
    private final CheckBox showSnapshots = new CheckBox("包含快照");
    private final Button addToCart = new Button("加入购物车");

    private final List<HBox> rows = new ArrayList<>();
    private CurseForgeClient.Project project;
    private List<CurseForgeClient.FileEntry> allFiles = List.of();
    private CurseForgeClient.FileEntry selected;
    private HBox selectedRow;

    /** 打开另一个 CurseForge 项目的详情页（前置卡片点击） */
    public interface ProjectOpener {
        void open(String projectId, String title);
    }

    private ProjectOpener projectOpener;

    public void setProjectOpener(ProjectOpener opener) {
        this.projectOpener = opener;
    }

    public CurseProjectPage(String projectId, String title, LauncherConfig config,
                            String instanceId, Runnable onBack) {
        this.projectId = projectId;
        this.initialTitle = title == null ? projectId : title;
        this.config = config;
        this.instanceId = instanceId;
        this.onBack = onBack;
        this.client = new CurseForgeClient(config.getCurseForgeApiKey());
        buildUi();
        // 中文简介与项目信息并行请求，别等页面数据回来才开始
        prefetchChineseIntro(initialTitle);
        // 下载完前置后自动刷新「已安装」状态，卡片立即变灰
        final java.lang.ref.WeakReference<CurseProjectPage> ref =
                new java.lang.ref.WeakReference<>(this);
        com.mclauncher.download.DownloadCenter.onFinished(task -> {
            CurseProjectPage page = ref.get();
            if (page != null) {
                Platform.runLater(page::refreshDependencies);
            }
        });
        load();
    }

    private void buildUi() {
        setSpacing(14);
        setPadding(new Insets(16, 18, 14, 18));

        Node backRow = DetailUi.backButton(onBack);

        titleLabel.setText(initialTitle);
        titleLabel.getStyleClass().add("mod-detail-title");
        subLabel.setText("正在读取 CurseForge 项目…");
        subLabel.getStyleClass().add("hint");
        subLabel.setWrapText(true);
        subLabel.setMaxWidth(560);

        modIcon.getStyleClass().add("mod-detail-icon");
        Label initial = new Label(initialTitle.isEmpty() ? "?"
                : initialTitle.substring(0, 1).toUpperCase());
        initial.getStyleClass().add("mod-detail-initial");
        modIcon.getChildren().add(initial);
        modIcon.setMinSize(52, 52);
        modIcon.setPrefSize(52, 52);
        modIcon.setMaxSize(52, 52);
        tagRow.setAlignment(Pos.CENTER_LEFT);

        headText.getChildren().setAll(titleLabel, tagRow, subLabel);
        headText.setAlignment(Pos.CENTER_LEFT);
        headText.setMaxWidth(470);

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        showBeta.getStyleClass().add("ver-filter");
        showBeta.setOnAction(e -> renderVersions());
        showSnapshots.getStyleClass().add("ver-filter");
        showSnapshots.setOnAction(e -> renderVersions());
        addToCart.getStyleClass().add("btn-secondary");
        addToCart.setOnAction(e -> addCurrentToCart());
        // 与 Modrinth 页一致：链接按钮带右上箭头图标
        Button mcmod = DetailUi.linkButton("MC 百科", (Runnable) null);
        mcmod.setOnAction(e -> openWeb("https://search.mcmod.cn/s?key="
                + java.net.URLEncoder.encode(titleLabel.getText(),
                java.nio.charset.StandardCharsets.UTF_8)));
        Button web = DetailUi.linkButton("CurseForge 页面", (Runnable) null);
        web.setOnAction(e -> openWeb(project == null
                ? "https://www.curseforge.com/minecraft/mc-mods/" + projectId
                : project.websiteUrl()));

        HBox links = new HBox(10);
        links.setAlignment(Pos.CENTER_RIGHT);
        links.getChildren().addAll(mcmod, web);

        HBox rightSide = new HBox(10, addToCart, showSnapshots, showBeta, links);
        rightSide.setAlignment(Pos.CENTER_RIGHT);
        HBox headerBottom = new HBox(10, rightSide);
        headerBottom.setAlignment(Pos.CENTER_RIGHT);

        HBox headerTop = new HBox(12, modIcon, headText, sp);
        headerTop.setAlignment(Pos.CENTER_LEFT);
        VBox header = new VBox(8, headerTop, headerBottom);
        header.setFillWidth(true);

        depBox.getStyleClass().add("dep-banner");
        depBox.setVisible(false);
        depBox.setManaged(false);

        versionList.setFillWidth(true);
        versionList.setPadding(new Insets(0, 0, 76, 0));

        VBox scrollContent = new VBox(10, depBox, versionList);
        scrollContent.setFillWidth(true);
        ScrollPane scroll = new ScrollPane(scrollContent);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().add("inst-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        downloadBtn.getStyleClass().add("mod-download-fab");
        downloadBtn.setVisible(false);
        downloadBtn.setManaged(false);
        downloadBtn.setOnAction(e -> downloadSelected());

        StackPane stack = new StackPane(scroll, downloadBtn);
        stack.setAlignment(downloadBtn, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(downloadBtn, new Insets(0, 16, 16, 0));
        VBox.setVgrow(stack, Priority.ALWAYS);

        getChildren().addAll(backRow, header, stack);
    }

    private void load() {
        String mc = ModCartDrawer.extractMcVersion(instanceContext());
        String loader = ModCartDrawer.loaderOf(config, instanceContext());
        new Thread(() -> {
            try {
                CurseForgeClient.Project p = client.project(projectId);
                // 列出全部文件（不过滤版本/加载器），与 Modrinth 页一样按 MC 版本分组
                List<CurseForgeClient.FileEntry> files = client.files(p.id(), null, null, 50);
                Platform.runLater(() -> {
                    project = p;
                    allFiles = files;
                    titleLabel.setText(p.title());
                    subLabel.setText(p.summary());
                    addChineseIntro(p);
                    tagRow.getChildren().clear();
                    if (p.categories() != null) {
                        for (String c : p.categories()) {
                            tagRow.getChildren().add(DetailUi.chip(categoryLabel(c), null));
                        }
                    }
                    fillTags(files);
                    loadIconAsync(p.iconUrl());
                    renderDependencies();
                    renderVersions();
                    refreshCartButton();
                });
            } catch (Exception e) {
                Platform.runLater(() -> subLabel.setText("CurseForge 读取失败：" + e.getMessage()));
            }
        }, "curse-project").start();
    }

    /** 用标题先查一次；命中后直接插入，避免等到项目详情回来才开始 */
    private void prefetchChineseIntro(String query) {
        if (query == null || query.isBlank()) {
            return;
        }
        new Thread(() -> {
            var zh = com.mclauncher.mod.McmodTranslator.chineseIntro(query);
            zh.ifPresent(text -> Platform.runLater(() -> insertChineseIntro(text)));
        }, "curse-mcmod-early").start();
    }

    private void insertChineseIntro(String text) {
        Label zhLabel = new Label("MC 百科：" + text);
        zhLabel.getStyleClass().add("mod-desc-zh");
        zhLabel.setWrapText(true);
        zhLabel.setMaxWidth(560);
        headText.getChildren().removeIf(n -> n instanceof Label l
                && l.getStyleClass().contains("mod-desc-zh"));
        int idx = headText.getChildren().indexOf(subLabel);
        headText.getChildren().add(idx < 0 ? headText.getChildren().size() : idx + 1, zhLabel);
    }

    /** 英文简介时后台查 MC 百科中文简介，插入到简介下方 */
    private void addChineseIntro(CurseForgeClient.Project p) {
        String desc = p.summary();
        if (desc == null || desc.isBlank() || !looksEnglish(desc)) {
            return;
        }
        new Thread(() -> {
            var zh = com.mclauncher.mod.McmodTranslator.chineseIntro(p.title());
            if (zh.isEmpty()) {
                String shortTitle = p.title().replaceAll("\\(.*?\\)", "").trim();
                if (!shortTitle.isBlank() && !shortTitle.equals(p.title())) {
                    zh = com.mclauncher.mod.McmodTranslator.chineseIntro(shortTitle);
                }
            }
            zh.ifPresent(text -> Platform.runLater(() -> insertChineseIntro(text)));
        }, "curse-mcmod").start();
    }

    private static boolean looksEnglish(String text) {
        int ascii = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < 128) {
                ascii++;
            }
        }
        return ascii * 10 > text.length() * 9;
    }

    private void fillTags(List<CurseForgeClient.FileEntry> files) {
        java.util.Set<String> loaders = new java.util.LinkedHashSet<>();
        for (CurseForgeClient.FileEntry f : files) {
            for (String gv : f.gameVersions()) {
                String lower = gv.toLowerCase();
                if (lower.contains("fabric") || lower.contains("forge")
                        || lower.contains("quilt") || lower.contains("neoforge")) {
                    loaders.add(gv);
                }
            }
        }
        for (String l : loaders) {
            tagRow.getChildren().add(DetailUi.chip(l, "mod-tag-mod-tag-loader"));
        }
    }

    private void loadIconAsync(String url) {
        new Thread(() -> {
            javafx.scene.image.Image img = IconLoader.load(url);
            if (img == null) {
                return;
            }
            Platform.runLater(() -> {
                javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(img);
                view.setFitWidth(52);
                view.setFitHeight(52);
                view.setPreserveRatio(true);
                Rectangle clip = new Rectangle(52, 52);
                clip.setArcWidth(14);
                clip.setArcHeight(14);
                view.setClip(clip);
                modIcon.getChildren().setAll(view);
            });
        }, "curse-icon").start();
    }

    private void renderDependencies() {
        depBox.getChildren().clear();
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        java.util.Set<String> optionalIds = new java.util.LinkedHashSet<>();
        for (CurseForgeClient.FileEntry f : allFiles) {
            ids.addAll(f.requiredDeps());
            optionalIds.addAll(f.optionalDeps());
        }
        optionalIds.removeAll(ids);
        if (ids.isEmpty() && optionalIds.isEmpty()) {
            depBox.setVisible(false);
            depBox.setManaged(false);
            return;
        }
        Label loading = new Label("正在读取前置模组…");
        loading.getStyleClass().add("dep-tip");
        depBox.getChildren().setAll(loading);
        depBox.setVisible(true);
        depBox.setManaged(true);

        new Thread(() -> {
            var installedIds = currentInstalledIds();
            // 并行取项目信息：串行时每个约 1 秒，前置多时会等很久
            java.util.concurrent.ExecutorService pool =
                    java.util.concurrent.Executors.newFixedThreadPool(6, r -> {
                        Thread th = new Thread(r, "curse-deps-load");
                        th.setDaemon(true);
                        return th;
                    });
            java.util.List<String> allIds = new ArrayList<>(ids);
            allIds.addAll(optionalIds);
            java.util.List<CurseForgeClient.Project> fetched = client.projects(allIds);
            java.util.List<CurseForgeClient.Project> required = new ArrayList<>();
            java.util.List<CurseForgeClient.Project> optional = new ArrayList<>();
            for (CurseForgeClient.Project pr : fetched) {
                if (ids.contains(pr.id())) {
                    required.add(pr);
                } else if (optionalIds.contains(pr.id())) {
                    optional.add(pr);
                }
            }
            pool.shutdownNow();

            Platform.runLater(() -> {
                depBox.getChildren().clear();
                int missing = 0;
                for (CurseForgeClient.Project p : required) {
                    if (!isInstalled(p, installedIds)) {
                        missing++;
                    }
                }
                if (!required.isEmpty()) {
                    Label tip = new Label("必要前置" + (missing == 0 ? "（已全部安装）"
                            : "（缺少 " + missing + " 个）")
                            + " · 检测实例 " + instanceContext());
                    tip.getStyleClass().add("dep-tip");
                    depBox.getChildren().add(tip);
                    for (CurseForgeClient.Project p : required) {
                        depBox.getChildren().add(depCard(p, isInstalled(p, installedIds)));
                    }
                    if (missing > 0) {
                        Button install = new Button("全部安装缺失前置");
                        install.getStyleClass().add("btn-primary");
                        install.setStyle("-fx-font-size: 12px; -fx-padding: 6 12 6 12;");
                        install.setOnAction(e -> installMissing(required, installedIds));
                        depBox.getChildren().add(install);
                    }
                }
                if (!optional.isEmpty()) {
                    Label optTip = new Label("可选前置（不装也能运行，装了功能更完整）");
                    optTip.getStyleClass().add("dep-tip-optional");
                    depBox.getChildren().add(optTip);
                    for (CurseForgeClient.Project p : optional) {
                        depBox.getChildren().add(depCard(p, isInstalled(p, installedIds)));
                    }
                }
                CardAnimator.playStaggered(new ArrayList<>(depBox.getChildren()));
            });
        }, "curse-deps").start();
    }

    /** 并行获取，保持原顺序；失败项跳过 */
    private java.util.List<CurseForgeClient.Project> fetchAll(
            java.util.concurrent.ExecutorService pool, java.util.Set<String> ids) {
        java.util.List<java.util.concurrent.Future<CurseForgeClient.Project>> futures =
                new ArrayList<>();
        for (String id : ids) {
            futures.add(pool.submit(() -> {
                try {
                    return client.project(id);
                } catch (Exception e) {
                    return null;
                }
            }));
        }
        java.util.List<CurseForgeClient.Project> out = new ArrayList<>();
        for (var f : futures) {
            try {
                CurseForgeClient.Project p = f.get();
                if (p != null) {
                    out.add(p);
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static boolean isInstalled(CurseForgeClient.Project p,
                                       java.util.Set<String> installedIds) {
        return installedIds.contains(normalize(p.slug()))
                || installedIds.contains(normalize(p.title()));
    }


    private Node depCard(CurseForgeClient.Project p, boolean installed) {
        return DetailUi.depCard(p.title(), p.summary(), p.iconUrl(), installed,
                () -> {
                    if (projectOpener != null) {
                        projectOpener.open(p.id(), p.title());
                    }
                });
    }

    private void installMissing(List<CurseForgeClient.Project> deps,
                                java.util.Set<String> installedIds) {
        String mc = ModCartDrawer.extractMcVersion(instanceContext());
        String loader = ModCartDrawer.loaderOf(config, instanceContext());
        Path dir = installDir();
        new Thread(() -> {
            int queued = 0;
            for (CurseForgeClient.Project dep : deps) {
                if (isInstalled(dep, installedIds)) {
                    continue;
                }
                try {
                    List<CurseForgeClient.FileEntry> files =
                            client.files(dep.id(), mc, loader, 5);
                    CurseForgeClient.FileEntry pick = files.stream()
                            .filter(CurseForgeClient.FileEntry::distributable)
                            .findFirst().orElse(null);
                    if (pick == null) {
                        continue;
                    }
                    queued++;
                    DownloadCenter.start(dep.title(), "前置 · " + pick.fileName(), task ->
                            DownloadCenter.downloadAuto(pick.downloadUrl(), pick.downloadUrl(),
                                    dir.resolve(pick.fileName()), task, "ACL/1.0.0"));
                } catch (Exception ignored) {
                }
            }
            int n = queued;
            Platform.runLater(() -> Toast.show(this,
                    n == 0 ? "没有找到可下载的前置" : "已加入下载中心：" + n + " 个前置"));
        }, "curse-install-deps").start();
    }

    private void addCurrentToCart() {
        if (project == null) {
            return;
        }
        String name = project.title() == null ? project.slug() : project.title();
        var cart = com.mclauncher.mod.ModCart.items(com.mclauncher.mod.ModCart.MOD);
        var existing = cart.stream()
                .filter(i -> project.id().equals(i.projectId())).findFirst().orElse(null);
        if (existing != null) {
            cart.remove(existing);
            refreshCartButton();
            return;
        }
        var item = new com.mclauncher.mod.ModCart.Item(
                project.id(), project.slug(), name, project.iconUrl(),
                project.categories() == null ? List.of() : project.categories(),
                "curseforge");
        cart.add(item);
        refreshCartButton();
    }

    private void refreshCartButton() {
        if (project == null) {
            return;
        }
        boolean inCart = com.mclauncher.mod.ModCart.items(com.mclauncher.mod.ModCart.MOD)
                .stream().anyMatch(i -> project.id().equals(i.projectId()));
        javafx.scene.shape.SVGPath glyph = new javafx.scene.shape.SVGPath();
        if (inCart) {
            glyph.setContent("M 3.5 3.5 L 12.5 12.5 M 12.5 3.5 L 3.5 12.5");
            glyph.getStyleClass().add("ver-cart-check-muted");
            addToCart.setText("移除购物车");
        } else {
            glyph.setContent("M 8 3 V 13 M 3 8 H 13");
            glyph.getStyleClass().add("ver-cart-plus");
            addToCart.setText("加入购物车");
        }
        addToCart.setGraphic(glyph);
        addToCart.setDisable(false);
    }

    private void renderVersions() {
        versionList.getChildren().clear();
        rows.clear();
        List<CurseForgeClient.FileEntry> files = allFiles.stream()
                .filter(f -> showBeta.isSelected() || "1".equals(f.releaseType()))
                .filter(f -> showSnapshots.isSelected() || !isSnapshot(f))
                .toList();
        if (files.isEmpty()) {
            Label empty = new Label(allFiles.isEmpty()
                    ? "没有可下载的文件"
                    : "该项目只有测试版，勾选「包含测试版」查看");
            empty.getStyleClass().add("hint");
            versionList.getChildren().add(empty);
            return;
        }
        Map<String, List<CurseForgeClient.FileEntry>> byMc = new LinkedHashMap<>();
        for (CurseForgeClient.FileEntry f : files) {
            byMc.computeIfAbsent(primaryMc(f), k -> new ArrayList<>()).add(f);
        }
        List<String> keys = new ArrayList<>(byMc.keySet());
        keys.sort((a, b) -> com.mclauncher.version.VersionComparator.INSTANCE.compare(b, a));
        subLabel.setText((project == null ? "" : project.summary())
                + " · 共 " + files.size() + " 个文件");
        List<Node> groups = new ArrayList<>();
        for (String mc : keys) {
            List<CurseForgeClient.FileEntry> mcFiles = byMc.get(mc);
            Map<String, List<CurseForgeClient.FileEntry>> byLoader = new LinkedHashMap<>();
            for (CurseForgeClient.FileEntry f : mcFiles) {
                byLoader.computeIfAbsent(loaderOf(f), k -> new ArrayList<>()).add(f);
            }
            List<Node> loaderGroups = new ArrayList<>();
            for (var entry : byLoader.entrySet()) {
                List<Node> fileRows = new ArrayList<>();
                for (CurseForgeClient.FileEntry f : entry.getValue()) {
                    fileRows.add(fileRow(f));
                }
                loaderGroups.add(DetailUi.loaderGroup(entry.getKey(), fileRows));
            }
            groups.add(DetailUi.versionGroup(mc, loaderGroups, null));
        }
        versionList.getChildren().addAll(groups);
        DetailUi.animateList(versionList, groups);
    }

    private HBox fileRow(CurseForgeClient.FileEntry f) {
        boolean release = "1".equals(f.releaseType());
        String date = f.fileDate() == null || f.fileDate().length() < 10
                ? "" : f.fileDate().substring(0, 10);
        String metaText = f.fileName()
                + (date.isEmpty() ? "" : " · " + date)
                + (f.size() > 0 ? " · " + formatSize(f.size()) : "")
                + (f.distributable() ? "" : " · 禁止第三方分发");
        HBox row = DetailUi.fileRow(versionOf(f.fileName()),
                release ? "正式版" : "测试版", release, metaText,
                () -> select(f, null), null);
        // 选中态需要拿到行对象：先记录回调后的行
        final HBox[] holder = new HBox[1];
        row.setOnMouseClicked(e -> select(f, row));
        rows.add(row);
        return row;
    }


    private static boolean isSnapshot(CurseForgeClient.FileEntry f) {
        for (String gv : f.gameVersions()) {
            String l = gv.toLowerCase();
            if (l.matches("[0-9]{2}w[0-9]{2}[a-z]") || l.contains("-pre")
                    || l.contains("-rc") || l.contains("snapshot")) {
                return true;
            }
        }
        return false;
    }

    /** 从文件名里取版本号：jei-26.1.2-neoforge-29.54.0.123.jar → 29.54.0.123 */
    private static String versionOf(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "";
        }
        var m = java.util.regex.Pattern
                .compile("[0-9]+[.][0-9]+([.][0-9]+)+")
                .matcher(fileName);
        String last = null;
        while (m.find()) {
            last = m.group();
        }
        if (last != null) {
            return last;
        }
        String stem = fileName.endsWith(".jar")
                ? fileName.substring(0, fileName.length() - 4) : fileName;
        int dash = stem.lastIndexOf('-');
        return dash >= 0 && dash + 1 < stem.length() ? stem.substring(dash + 1) : stem;
    }

    private static String loaderOf(CurseForgeClient.FileEntry f) {
        for (String gv : f.gameVersions()) {
            String lower = gv.toLowerCase();
            if (lower.contains("fabric")) {
                return "Fabric";
            }
            if (lower.contains("neoforge")) {
                return "NeoForge";
            }
            if (lower.contains("forge")) {
                return "Forge";
            }
            if (lower.contains("quilt")) {
                return "Quilt";
            }
        }
        return "通用";
    }

    private String primaryMc(CurseForgeClient.FileEntry f) {
        String best = null;
        for (String gv : f.gameVersions()) {
            if (!gv.matches("[0-9]+[.][0-9]+([.][0-9]+)?")) {
                continue;
            }
            if (best == null || com.mclauncher.version.VersionComparator.INSTANCE
                    .compare(gv, best) > 0) {
                best = gv;
            }
        }
        return best == null ? "其他" : best;
    }


    /** 加载器子分组：可折叠，与 Modrinth 页的 ver-loader-group 一致 */


    private void select(CurseForgeClient.FileEntry f, HBox row) {
        selected = f;
        if (selectedRow != null) {
            selectedRow.getStyleClass().remove("selected");
        }
        if (row != null) {
            selectedRow = row;
            row.getStyleClass().add("selected");
        }
        downloadBtn.setText("下载");
        downloadBtn.setVisible(true);
        downloadBtn.setManaged(true);
        statusLabel.setText(f.fileName());
    }

    private void downloadSelected() {
        if (selected == null) {
            return;
        }
        if (!selected.distributable()) {
            Toast.show(this, "该文件禁止第三方下载，请到 CurseForge 页面下载");
            if (project != null) {
                openWeb(project.websiteUrl());
            }
            return;
        }
        Path dir = installDir();
        CurseForgeClient.FileEntry chosen = selected;
        DownloadCenter.start(chosen.fileName(), "CurseForge", task ->
                DownloadCenter.downloadAuto(chosen.downloadUrl(), chosen.downloadUrl(),
                        dir.resolve(chosen.fileName()), task, "ACL/1.0.0"));
        Toast.show(this, "已加入下载中心：" + chosen.fileName());
    }

    private java.util.Set<String> installedCache;
    private long installedCacheAt;

    private java.util.Set<String> currentInstalledIds() {
        if (installedCache != null && System.currentTimeMillis() - installedCacheAt < 5000) {
            return installedCache;
        }
        Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
        List<Path> dirs = new ArrayList<>();
        dirs.add(gameDir.resolve("mods"));
        String inst = instanceContext();
        if (inst != null && !inst.isBlank()) {
            dirs.add(gameDir.resolve("versions").resolve(inst).resolve("mods"));
        }
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String raw : com.mclauncher.mod.InstalledMods.ids(dirs.toArray(new Path[0]))) {
            out.add(normalize(raw));
        }
        installedCache = out;
        installedCacheAt = System.currentTimeMillis();
        return out;
    }

    /** 下载完成后刷新前置状态：已安装的卡片应立刻变灰 */
    private void refreshDependencies() {
        installedCache = null;
        renderDependencies();
    }


    private static final java.util.Map<String, String> CATEGORY_ZH = java.util.Map.ofEntries(
            java.util.Map.entry("Map and Information", "地图与信息"),
            java.util.Map.entry("API and Library", "API 与前置"),
            java.util.Map.entry("Optimization", "优化"),
            java.util.Map.entry("Adventure", "冒险"),
            java.util.Map.entry("World Gen", "世界生成"),
            java.util.Map.entry("Technology", "科技"),
            java.util.Map.entry("Magic", "魔法"),
            java.util.Map.entry("Storage", "存储"),
            java.util.Map.entry("Equipment", "装备"),
            java.util.Map.entry("Food", "食物"),
            java.util.Map.entry("Armor", "盔甲"),
            java.util.Map.entry("Tools", "工具"),
            java.util.Map.entry("Combat", "战斗"),
            java.util.Map.entry("Decoration", "装饰"),
            java.util.Map.entry("Server Utility", "服务端工具"),
            java.util.Map.entry("Player Transport", "移动"),
            java.util.Map.entry("Energy", "能源"),
            java.util.Map.entry("Miscellaneous", "杂项"),
            java.util.Map.entry("Shaders", "光影"));

    private static String categoryLabel(String category) {
        if (category == null) {
            return "";
        }
        return CATEGORY_ZH.getOrDefault(category, category);
    }

    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(java.util.Locale.ROOT)
                .replace("-", "").replace("_", "").replace(" ", "");
    }

    private String instanceContext() {
        return instanceId != null && !instanceId.isBlank()
                ? instanceId : config.getLastVersion();
    }

    private Path installDir() {
        Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
        String id = instanceContext();
        if (id != null && !id.isBlank()) {
            Path instanceDir = gameDir.resolve("versions").resolve(id);
            if (Files.isDirectory(instanceDir)) {
                return instanceDir.resolve("mods");
            }
        }
        return gameDir.resolve("mods");
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0) {
            return "未知大小";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / 1048576.0);
    }

    private void openWeb(String url) {
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ignored) {
        }
    }
}
