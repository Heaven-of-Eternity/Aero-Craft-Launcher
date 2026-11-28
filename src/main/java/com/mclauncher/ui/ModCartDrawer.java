package com.mclauncher.ui;

import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.ModrinthApi;
import com.mclauncher.mod.ModCart;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 模组购物车抽屉：挂在全局浮层（窗口内），右侧 1/4 宽，
 * 其余页面由 GlobalOverlay 的遮罩压暗，点遮罩关闭。
 */
public final class ModCartDrawer {

    /** 当前打开的购物车类型（抽屉内的静态构建方法需要读取） */
    private static volatile String currentKind = ModCart.MOD;

    private ModCartDrawer() {
    }

    public static void show(Window owner, LauncherConfig config, String instanceId, String kind) {
        final String cartKind = kind == null ? ModCart.MOD : kind;
        currentKind = cartKind;
        VBox drawer = new VBox(12);
        drawer.getStyleClass().add("cart-drawer");
        drawer.setPadding(new Insets(16, 16, 16, 18));

        Label title = new Label(ModCart.labelOf(currentKind) + "购物车");
        title.getStyleClass().add("dialog-title");
        Label instanceLabel = new Label(InstanceLabels.title(
                Path.of(config.getGameDir()), instanceId == null ? "" : instanceId));
        instanceLabel.getStyleClass().add("hmcl-row-desc");
        Button close = new Button("×");
        close.getStyleClass().add("btn-secondary");
        Region headGap = new Region();
        HBox.setHgrow(headGap, Priority.ALWAYS);
        close.setOnAction(e -> GlobalOverlay.hide());
        HBox header = new HBox(10, title, instanceLabel, headGap, close);
        header.setAlignment(Pos.CENTER_LEFT);

        TextField search = new TextField();
        search.setPromptText("搜索模组，回车加入购物车");
        search.getStyleClass().add("mt-input");
        HBox.setHgrow(search, Priority.ALWAYS);
        Button searchBtn = new Button("搜索");
        searchBtn.getStyleClass().add("btn-secondary");
        HBox searchRow = new HBox(8, search, searchBtn);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        VBox results = new VBox(4);
        VBox cartBox = new VBox(8);
        ScrollPane cartScroll = new ScrollPane(cartBox);
        cartScroll.setFitToWidth(true);
        cartScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox.setVgrow(cartScroll, Priority.ALWAYS);

        Label empty = new Label("购物车是空的，搜索后点击结果加入");
        empty.getStyleClass().add("hmcl-row-desc");

        Button download = new Button("下载");
        download.getStyleClass().add("btn-primary");
        download.setMaxWidth(Double.MAX_VALUE);
        Label tip = new Label();
        tip.getStyleClass().add("hmcl-row-desc");
        VBox footer = new VBox(0, download);

        final Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = () -> {
            cartBox.getChildren().clear();
            List<ModCart.Item> items = List.copyOf(ModCart.items(currentKind));
            if (items.isEmpty()) {
                cartBox.getChildren().add(empty);
                download.setDisable(true);
                tip.setText("");
                return;
            }
            download.setDisable(false);
            for (int i = 0; i < items.size(); i++) {
                cartBox.getChildren().add(cartCard(items.get(i),
                        () -> refreshRef[0].run(), 70L * i));
            }
        };

        Runnable doSearch = () -> {
            String q = search.getText() == null ? "" : search.getText().trim();
            if (q.isEmpty()) {
                return;
            }
            String mc = extractMcVersion(instanceId);
            results.setDisable(true);
            new Thread(() -> {
                try {
                    ModrinthApi.SearchResult r = ModrinthApi.search(
                            q, "mod", mc, "relevance", 1, 6);
                    Platform.runLater(() -> {
                        results.getChildren().clear();
                        results.setDisable(false);
                        for (ModrinthApi.Hit hit : r.hits()) {
                            results.getChildren().add(resultRow(hit, () -> refreshRef[0].run()));
                        }
                        if (r.hits().isEmpty()) {
                            Label none = new Label("没有找到匹配的模组");
                            none.getStyleClass().add("hmcl-row-desc");
                            results.getChildren().add(none);
                        }
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        results.setDisable(false);
                        Label err = new Label("搜索失败：" + ex.getMessage());
                        err.getStyleClass().add("hmcl-row-desc");
                        results.getChildren().setAll(err);
                    });
                }
            }, "cart-search").start();
        };
        searchBtn.setOnAction(e -> doSearch.run());
        search.setOnAction(e -> doSearch.run());
        download.setOnAction(e -> downloadInto(config, instanceId, tip));

        // 抽屉只保留：标题 + 购物车列表 + 下载按钮（搜索栏与底部提示按需求移除）
        drawer.getChildren().addAll(header, cartScroll, footer);
        refreshRef[0].run();
        GlobalOverlay.show(drawer, null);
    }

    /** 搜索结果行：点击加入购物车 */
    private static HBox resultRow(ModrinthApi.Hit hit, Runnable refreshCart) {
        Label name = new Label(hit.title());
        name.getStyleClass().add("dl-name");
        Label tags = new Label(String.join(" · ", hit.categories() == null
                ? List.of() : hit.categories()));
        tags.getStyleClass().add("dl-type");
        VBox text = new VBox(2, name, tags);
        HBox.setHgrow(text, Priority.ALWAYS);
        Label plus = new Label("+");
        plus.getStyleClass().add("dl-type");
        HBox row = new HBox(10, text, plus);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("cart-result-row");
        row.setOnMouseClicked(e -> {
            if (ModCart.add(currentKind, new ModCart.Item(hit.projectId(), hit.projectId(), hit.title(),
                    hit.iconUrl(), hit.categories() == null ? List.of() : hit.categories()))) {
                refreshCart.run();
            }
        });
        return row;
    }

    /** 购物车卡片：图标 + 名称 + 标签 + 移除；从右滑入并带回弹 */
    private static HBox cartCard(ModCart.Item item, Runnable refreshCart, long delayMs) {
        StackPane icon = new StackPane();
        icon.setMinSize(34, 34);
        icon.setPrefSize(34, 34);
        icon.setMaxSize(34, 34);
        icon.setStyle("-fx-background-color: -mc-primary-tint; -fx-background-radius: 9;");
        Label letter = new Label(item.title() == null || item.title().isEmpty()
                ? "?" : item.title().substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        letter.getStyleClass().add("dl-name");
        icon.getChildren().add(letter);
        if (item.iconUrl() != null && !item.iconUrl().isBlank()) {
            new Thread(() -> {
                var img = IconLoader.load(item.iconUrl());
                if (img != null && !img.isError()) {
                    Platform.runLater(() -> {
                        ImageView view = new ImageView(img);
                        view.setFitWidth(34);
                        view.setFitHeight(34);
                        view.setPreserveRatio(true);
                        javafx.scene.shape.Rectangle clip =
                                new javafx.scene.shape.Rectangle(34, 34);
                        clip.setArcWidth(18);
                        clip.setArcHeight(18);
                        view.setClip(clip);
                        icon.getChildren().setAll(view);
                    });
                }
            }, "cart-icon").start();
        }

        Label name = new Label(item.title());
        name.getStyleClass().add("dl-name");
        Label tags = new Label(String.join(" · ", item.tags() == null ? List.of() : item.tags()));
        tags.getStyleClass().add("dl-type");
        String source = item.sourceOrModrinth();
        Label sourceBadge = new Label("curseforge".equals(source) ? "CurseForge" : "Modrinth");
        sourceBadge.getStyleClass().addAll("cart-source",
                "curseforge".equals(source) ? "cart-source-curse" : "cart-source-modrinth");
        HBox tagRow = new HBox(6, sourceBadge, tags);
        tagRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox text = new VBox(2, name, tagRow);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button remove = new Button("×");
        remove.getStyleClass().add("btn-secondary");
        remove.setOnAction(e -> {
            ModCart.remove(currentKind, item);
            refreshCart.run();
        });

        HBox card = new HBox(10, icon, text, remove);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("cart-card");
        card.setTranslateX(70);
        card.setOpacity(0);
        javafx.animation.TranslateTransition slide =
                new javafx.animation.TranslateTransition(javafx.util.Duration.millis(260), card);
        slide.setToX(0);
        slide.setDelay(javafx.util.Duration.millis(delayMs));
        slide.setInterpolator(new javafx.animation.Interpolator() {
            @Override
            protected double curve(double t) {
                double c = 1.7;
                double u = t - 1;
                return 1 + (c + 1) * u * u * u + c * u * u;
            }
        });
        javafx.animation.FadeTransition fade =
                new javafx.animation.FadeTransition(javafx.util.Duration.millis(220), card);
        fade.setDelay(javafx.util.Duration.millis(delayMs));
        fade.setToValue(1);
        slide.play();
        fade.play();
        return card;
    }

    /** 把购物车里的模组按实例版本逐个下载到 versions/<instance>/mods */
    private static void downloadInto(LauncherConfig config, String instanceId, Label tip) {
        List<ModCart.Item> items = List.copyOf(ModCart.items(currentKind));
        if (items.isEmpty()) {
            return;
        }
        Path gameDir = Path.of(config.getGameDir()).toAbsolutePath();
        // 一律写进实例自己的 mods 目录，不再下载到全局 mods
        if (instanceId == null || instanceId.isBlank()
                || !Files.isDirectory(gameDir.resolve("versions").resolve(instanceId))) {
            tip.setText("请先选择一个存在的目标实例");
            return;
        }
        String mc = extractMcVersion(instanceId);
        // 资源包/光影包与加载器无关，按 Modrinth 规则不能带 loaders 过滤
        String loader = com.mclauncher.mod.ModCart.MOD.equals(currentKind)
                ? loaderOf(config, instanceId) : null;
        Path modsDir = gameDir.resolve("versions").resolve(instanceId)
                .resolve(com.mclauncher.mod.ModCart.folderOf(currentKind));
        try {
            Files.createDirectories(modsDir);
        } catch (Exception ignored) {
        }
        int total = items.size();
        java.util.concurrent.atomic.AtomicInteger ok =
                new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger skip =
                new java.util.concurrent.atomic.AtomicInteger();
        tip.setText("开始下载 " + total + " 个模组…");
        for (ModCart.Item item : items) {
            boolean curse = "curseforge".equals(item.sourceOrModrinth());
            DownloadCenter.start(item.title(), curse ? "CurseForge" : "Modrinth", task -> {
                try {
                    if (curse) {
                        downloadCurseItem(item, mc, loader, modsDir, task, ok, skip, total);
                        return;
                    }
                    boolean needLoader = com.mclauncher.mod.ModCart.MOD.equals(currentKind);
                    if (mvIsBlank(mc) || (needLoader && loader == null)) {
                        task.setSubtitle("无法识别实例" + (needLoader ? "加载器/版本" : "版本")
                                + "，已跳过");
                        skip.incrementAndGet();
                        return;
                    }
                    ModrinthApi.DownloadFile file = ModrinthApi.latestReleaseFileFor(
                            item.slug() == null ? item.projectId() : item.slug(), mc, loader);
                    if (file == null && !com.mclauncher.mod.ModCart.MOD.equals(currentKind)) {
                        // 资源包/光影包通常跨版本可用：没有精确匹配时取最新版本
                        file = ModrinthApi.latestReleaseFile(item.slug() == null
                                ? item.projectId() : item.slug());
                    }
                    if (file == null) {
                        task.setSubtitle("没有适配 " + (loader == null ? "" : loader) + " " + mc + " 的版本");
                        skip.incrementAndGet();
                        return;
                    }
                    Path target = modsDir.resolve(file.filename());
                    DownloadCenter.downloadAuto(ModrinthApi.rewriteCdn(file.url()),
                            file.url(), target, task, ModrinthApi.USER_AGENT);
                    ok.incrementAndGet();
                    Platform.runLater(() -> tip.setText("已完成 " + ok.get() + " / " + total
                            + (skip.get() > 0 ? "，跳过 " + skip.get() : "")));
                } catch (Exception ex) {
                    skip.incrementAndGet();
                    com.mclauncher.AuditLog.write("cart",
                            "download failed " + item.title() + " : " + ex);
                }
            });
        }
    }

    /** 购物车里的 CurseForge 项目：按当前实例 MC/加载器取第一个可分发文件 */
    private static void downloadCurseItem(ModCart.Item item, String mc, String loader,
                                          Path dir, DownloadCenter.TaskItem task,
                                          java.util.concurrent.atomic.AtomicInteger ok,
                                          java.util.concurrent.atomic.AtomicInteger skip,
                                          int total) {
        try {
            var client = new com.mclauncher.download.CurseForgeClient(null);
            var files = client.files(item.projectId(), mc, loader, 10);
            var pick = files.stream()
                    .filter(com.mclauncher.download.CurseForgeClient.FileEntry::distributable)
                    .findFirst().orElse(null);
            if (pick == null) {
                task.setSubtitle("没有可下载的文件（可能禁止第三方分发）");
                skip.incrementAndGet();
                return;
            }
            DownloadCenter.downloadAuto(pick.downloadUrl(), pick.downloadUrl(),
                    dir.resolve(pick.fileName()), task, "ACL/1.0.0");
            ok.incrementAndGet();
            javafx.application.Platform.runLater(() -> task.setSubtitle("已完成"));
        } catch (Exception e) {
            skip.incrementAndGet();
            com.mclauncher.AuditLog.write("cart", "curse download failed " + item.title() + ": " + e);
        }
    }

    private static boolean mvIsBlank(String mc) {
        return mc == null || mc.isBlank();
    }

    /** 实例 id -> 原版版本号（读 inheritsFrom；读不到按命名规则推断） */
    static String extractMcVersion(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return "";
        }
        Path gameDir = Path.of(System.getProperty("acl.home", ""));
        try {
            Path json = gameDir.resolve("versions").resolve(instanceId)
                    .resolve(instanceId + ".json");
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                if (root.has("inheritsFrom")) {
                    return root.get("inheritsFrom").getAsString();
                }
            }
        } catch (Exception ignored) {
        }
        String lower = instanceId.toLowerCase(java.util.Locale.ROOT);
        // fabric-loader-0.20.1-26.3 / quilt-loader-0.30.2-1.21.11：版本号在最后一段
        if (lower.startsWith("fabric-loader-") || lower.startsWith("quilt-loader-")) {
            int dash = instanceId.lastIndexOf('-');
            if (dash > 0) {
                String tail = instanceId.substring(dash + 1);
                if (tail.matches("\\d+\\.\\d+(?:\\.\\d+)?")) {
                    return tail;
                }
            }
        }
        // 其它命名：优先挑"磁盘上真实存在的原版目录"，否则取最后一个版本号
        var m = java.util.regex.Pattern.compile("(\\d+\\.\\d+(?:\\.\\d+)?)")
                .matcher(instanceId);
        String last = "";
        while (m.find()) {
            String candidate = m.group(1);
            if (Files.isDirectory(gameDir.resolve("versions").resolve(candidate))) {
                return candidate;
            }
            last = candidate;
        }
        return last;
    }

    static String loaderOf(LauncherConfig config, String instanceId) {
        String id = instanceId == null ? "" : instanceId.toLowerCase(java.util.Locale.ROOT);
        try {
            Path json = Path.of(config.getGameDir()).toAbsolutePath()
                    .resolve("versions").resolve(instanceId).resolve(instanceId + ".json");
            if (Files.isRegularFile(json)) {
                var root = com.google.gson.JsonParser.parseString(
                        Files.readString(json)).getAsJsonObject();
                String main = root.has("mainClass") ? root.get("mainClass").getAsString() : "";
                if (main.contains("quilt")) {
                    return "quilt";
                }
                if (main.contains("fabric") || main.contains("knot")) {
                    return "fabric";
                }
                StringBuilder libs = new StringBuilder();
                if (root.has("libraries")) {
                    for (var el : root.getAsJsonArray("libraries")) {
                        if (el.isJsonObject() && el.getAsJsonObject().has("name")) {
                            libs.append(el.getAsJsonObject().get("name").getAsString())
                                    .append(' ');
                        }
                    }
                }
                String all = (main + " " + libs).toLowerCase(java.util.Locale.ROOT);
                if (all.contains("quilt-loader")) {
                    return "quilt";
                }
                if (all.contains("neoforge")) {
                    return "neoforge";
                }
                if (all.contains("net.minecraftforge:forge")
                        || all.contains("minecraftforge:forge")) {
                    return "forge";
                }
                if (all.contains("fabric-loader") || all.contains("intermediary")) {
                    return "fabric";
                }
            }
        } catch (Exception ignored) {
        }
        if (id.contains("neoforge")) {
            return "neoforge";
        }
        if (id.contains("forge")) {
            return "forge";
        }
        if (id.startsWith("quilt-loader-")) {
            return "quilt";
        }
        if (id.startsWith("fabric-loader-") || id.contains("fabric")) {
            return "fabric";
        }
        return null;
    }
}
