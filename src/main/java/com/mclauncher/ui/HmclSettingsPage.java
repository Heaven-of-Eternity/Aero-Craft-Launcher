package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** 设置页（HMCL 风格）：左侧分类 + 右侧分组行。外观分类复用原有设置页。 */
public final class HmclSettingsPage extends HBox {
    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final Node appearancePage;
    private final StackPane content = new StackPane();
    private final List<Button> navItems = new ArrayList<>();

    private final Runnable onBack;

    private final Runnable openDownloadCenter;

    public HmclSettingsPage(LauncherConfig config, ConfigManager configManager,
                            Node appearancePage, Runnable onBack,
                            Runnable openDownloadCenter) {
        this.config = config;
        this.configManager = configManager;
        this.appearancePage = appearancePage;
        this.openDownloadCenter = openDownloadCenter;
        if (appearancePage instanceof SettingsPage sp) {
            sp.showThemeOnly();
        }
        this.onBack = onBack;
        setSpacing(16);
        setPadding(new Insets(12, 20, 16, 20));
        VBox nav = new VBox(2);
        nav.setMinWidth(150);
        nav.setPrefWidth(150);
        nav.setMaxWidth(150);
        nav.getStyleClass().add("inst-side-nav");
        String[] names = {"启动器", "高级", "游戏", "下载", "外观", "关于", "功能", "日志与诊断"};
        // 统一图标语言：20×20 网格、1.6 描边、圆角端点，
        // 全部由「矩形/圆 + 一条语义线」构成，保证七个图标的视觉重量一致
        String[] icons = {
                LucideIcons.PLAY,
                LucideIcons.SLIDERS,
                LucideIcons.GAMEPAD,
                LucideIcons.DOWNLOAD,
                LucideIcons.SUN_MOON,
                LucideIcons.INFO,
                LucideIcons.GRID,
                LucideIcons.FILE_TEXT
        };

        for (int i = 0; i < names.length; i++) {
            final int index = i;
            Button item = new Button(names[i]);
            item.getStyleClass().add("inst-nav-item");
            item.setMaxWidth(Double.MAX_VALUE);
            item.setGraphic(LucideIcons.node(icons[i], 16));
            item.setGraphicTextGap(11);
            item.setOnAction(e -> select(index));
            navItems.add(item);
            nav.getChildren().add(item);
        }
        Button back = new Button("返回");
        back.getStyleClass().add("detail-action");
        javafx.scene.shape.SVGPath arrow = new javafx.scene.shape.SVGPath();
        arrow.setContent("M 12 4 L 6 10 L 12 16");
        arrow.getStyleClass().add("detail-action-glyph");
        back.setGraphic(arrow);
        back.setGraphicTextGap(6);
        back.setOnAction(e -> {
            if (onBack != null) {
                onBack.run();
            }
        });
        VBox left = new VBox(10, back, nav);
        left.setMinWidth(150);
        left.setPrefWidth(150);
        left.setMaxWidth(150);

        HBox.setHgrow(content, Priority.ALWAYS);
        content.setAlignment(Pos.TOP_LEFT);
        // 内容区统一放进滚动容器：关于页/长列表都能滚，且带惯性
        ScrollPane contentScroll = scroll(content);
        HBox.setHgrow(contentScroll, Priority.ALWAYS);
        getChildren().addAll(left, contentScroll);
        select(0);
    }

    /** 供自检跳转到指定分类 */
    public void selectCategory(int index) {
        select(index);
    }

    /** 百宝箱：常用工具与维护操作 */
    private Node toolboxSection() {
        // 随机数：范围可调，结果可复制
        javafx.scene.control.TextField minField = new javafx.scene.control.TextField("1");
        javafx.scene.control.TextField maxField = new javafx.scene.control.TextField("100");
        minField.setPrefWidth(70);
        maxField.setPrefWidth(70);
        Label randomResult = new Label("—");
        randomResult.getStyleClass().add("tool-result");
        randomResult.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        Button roll = new Button("生成");
        roll.getStyleClass().add("btn-secondary");
        roll.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        roll.setOnAction(e -> {
            try {
                long min = Long.parseLong(minField.getText().trim());
                long max = Long.parseLong(maxField.getText().trim());
                if (max < min) {
                    long t = min;
                    min = max;
                    max = t;
                }
                long value = min + (long) (java.util.concurrent.ThreadLocalRandom.current()
                        .nextDouble() * (max - min + 1));
                randomResult.setText(String.valueOf(value));
            } catch (Exception ex) {
                randomResult.setText("请输入整数");
            }
        });
        HBox randomBox = new HBox(6, minField, new Label("~"), maxField, roll, randomResult);
        randomBox.setAlignment(Pos.CENTER_RIGHT);

        // 离线 UUID：与 Minecraft 离线模式算法一致
        Label uuidResult = new Label("—");
        uuidResult.getStyleClass().add("tool-result-mono");
        uuidResult.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        Button uuidCopy = new Button();
        uuidCopy.getStyleClass().add("tool-copy");
        uuidCopy.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        javafx.scene.shape.SVGPath copyGlyph = new javafx.scene.shape.SVGPath();
        copyGlyph.setContent("M 7 4 H 15 V 12 M 4 7 H 12 V 15 H 4 Z");
        copyGlyph.getStyleClass().add("tool-copy-glyph");
        javafx.scene.shape.SVGPath checkGlyph = new javafx.scene.shape.SVGPath();
        checkGlyph.setContent("M 4 8.5 L 7.2 12 L 13 4.5");
        checkGlyph.getStyleClass().add("tool-copy-glyph");
        uuidCopy.setGraphic(copyGlyph);
        uuidCopy.setVisible(false);
        uuidCopy.setManaged(false);
        uuidCopy.setOnAction(e -> {
            javafx.scene.input.ClipboardContent content =
                    new javafx.scene.input.ClipboardContent();
            content.putString(uuidResult.getText());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
            uuidCopy.setGraphic(checkGlyph);
            javafx.animation.PauseTransition back = new javafx.animation.PauseTransition(
                    javafx.util.Duration.seconds(3));
            back.setOnFinished(ev -> uuidCopy.setGraphic(copyGlyph));
            back.play();
        });
        Button uuidBtn = new Button("生成");
        uuidBtn.getStyleClass().add("btn-secondary");
        uuidBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        uuidBtn.setOnAction(e -> {
            var cfgNow = new com.mclauncher.config.ConfigManager().load();
            String name = "Steve";
            String currentId = cfgNow.getCurrentAccountId();
            for (var acc : cfgNow.getAccounts()) {
                if (acc.getId().equals(currentId)) {
                    name = acc.getName();
                }
            }
            String value = offlineUuid(name);
            uuidResult.setText(value);
            uuidCopy.setVisible(true);
            uuidCopy.setManaged(true);
            // 同一账号名的离线 UUID 是固定的；给一次可见反馈，避免"点了没反应"的错觉
            uuidResult.setOpacity(0.25);
            javafx.animation.Timeline flash = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(180),
                            new javafx.animation.KeyValue(uuidResult.opacityProperty(), 1)));
            flash.play();
        });
        uuidResult.setTooltip(new javafx.scene.control.Tooltip(
                "离线 UUID 由账号名决定，同一名字结果固定"));
        HBox uuidBox = new HBox(6, uuidBtn, uuidResult, uuidCopy);
        uuidBox.setAlignment(Pos.CENTER_RIGHT);

        Node randomRow = row("随机数", "在指定范围内生成一个整数", randomBox);
        Node uuidRow = row("离线 UUID", "按当前账号名计算（与服务端离线模式一致）", uuidBox);
        VBox main = card("功能", randomRow, uuidRow);
        // 功能页去掉标题线与行间分隔线，改为纯留白分隔
        ((HBox) main.getChildren().get(0)).setStyle("-fx-border-width: 0;");
        for (Node n : new Node[]{randomRow, uuidRow}) {
            n.setStyle("-fx-border-width: 0;");
        }
        VBox dlCard = buildMultiThreadDownloadCard();
        return scroll(new VBox(12, main, dlCard));
    }



    /** 网络线路：自动 / 优先 IPv6 / 仅 IPv4（重启生效） */
    private VBox buildNetworkCard() {
        javafx.scene.control.ChoiceBox<String> mode = new javafx.scene.control.ChoiceBox<>();
        mode.getItems().addAll("自动", "优先 IPv6", "仅 IPv4");
        String current = config.getNetworkMode();
        mode.setValue("ipv4".equals(current) ? "仅 IPv4"
                : "auto".equals(current) ? "自动" : "优先 IPv6");
        mode.getStyleClass().add("mt-input");
        mode.setPrefWidth(150);
        mode.setMinWidth(150);
        mode.setPrefHeight(34);
        mode.setMinHeight(34);
        mode.setStyle("-fx-font-size: 12.5px; -fx-padding: 2 8 2 8;");
        javafx.scene.control.Label note = new javafx.scene.control.Label();
        note.getStyleClass().add("hint");
        mode.valueProperty().addListener((o, a, b) -> {
            String v = b == null ? "自动" : b;
            config.setNetworkMode("仅 IPv4".equals(v) ? "ipv4"
                    : "自动".equals(v) ? "auto" : "ipv6");
            configManager.save(config);
            note.setText("已保存，重启启动器后生效");
        });
        javafx.scene.control.Label hint = new javafx.scene.control.Label(
                "IPv4 到部分 CDN 节点可能被限速，默认优先 IPv6；无 IPv6 网络会回落到 IPv4");
        hint.getStyleClass().add("hmcl-row-desc");
        hint.setWrapText(true);
        javafx.scene.control.Button restartBtn = new javafx.scene.control.Button("立即重启");
        restartBtn.getStyleClass().add("btn-secondary");
        restartBtn.setOnAction(e -> {
            config.setNetworkMode(networkValueOf(mode.getValue()));
            configManager.save(config);
            restartBtn.setDisable(true);
            com.mclauncher.Restart.restart();
        });
        javafx.scene.layout.HBox row = new javafx.scene.layout.HBox(10,
                new javafx.scene.control.Label("线路"), mode, restartBtn);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        return card("网络", row, hint, note);
    }

    private static String networkValueOf(String label) {
        return "仅 IPv4".equals(label) ? "ipv4" : "自动".equals(label) ? "auto" : "ipv6";
    }

    private javafx.scene.control.Label hintLabel(String text) {
        javafx.scene.control.Label l = new javafx.scene.control.Label(text);
        l.getStyleClass().add("hint");
        return l;
    }

    /** CurseForge API Key：填了就走官方接口（搜索 <1 秒），留空走免 Key 镜像 */
    private VBox buildCurseForgeCard() {
        javafx.scene.control.TextField keyField = new javafx.scene.control.TextField(
                config.getCurseForgeApiKey() == null ? "" : config.getCurseForgeApiKey());
        keyField.setPromptText("粘贴自己的 CurseForge API Key（留空则用免 Key 镜像）");
        keyField.getStyleClass().add("mt-input");
        keyField.setPrefWidth(320);
        javafx.scene.control.Button save = new javafx.scene.control.Button("保存");
        save.getStyleClass().add("btn-primary");
        javafx.scene.control.Label status = new javafx.scene.control.Label();
        status.getStyleClass().add("hint");
        save.setOnAction(e -> {
            config.setCurseForgeApiKey(keyField.getText() == null
                    ? "" : keyField.getText().trim());
            configManager.save(config);
            status.setText(config.isCurseForgeKeyConfigured()
                    ? "已保存，之后搜索将直连官方接口" : "已清空，将使用免 Key 镜像");
        });
        javafx.scene.layout.HBox row = new javafx.scene.layout.HBox(8, keyField, save);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        javafx.scene.control.Label hint = new javafx.scene.control.Label(
                "在 console.curseforge.com 免费申请；官方接口通常 <1 秒，镜像约 8-10 秒");
        hint.getStyleClass().add("hmcl-row-desc");
        hint.setWrapText(true);
        return card("CurseForge", row, hint, status);
    }

    /** 多线程下载卡片：URL + 保存位置 + 线程数，进度只在下载时出现 */
    private VBox buildMultiThreadDownloadCard() {
        // ---- 下载地址
        javafx.scene.control.TextField urlField = new javafx.scene.control.TextField();
        urlField.setPromptText("https://example.com/file.zip");
        urlField.getStyleClass().add("mt-input");
        urlField.setMaxWidth(Double.MAX_VALUE);

        // ---- 保存位置
        javafx.scene.control.TextField pathField = new javafx.scene.control.TextField();
        pathField.setPromptText("选择保存到…");
        pathField.getStyleClass().add("mt-input");
        HBox.setHgrow(pathField, Priority.ALWAYS);
        Button pick = new Button("选择");
        pick.getStyleClass().add("btn-secondary");
        pick.setMinWidth(64);
        pick.setOnAction(e -> {
            // 选目录而不是"另存为"：另存为对话框要求先输入文件名，
            // 用户不填就保存不了，这里改成选文件夹 + 自动用 URL 的文件名
            javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
            chooser.setTitle("选择保存文件夹");
            java.io.File dir = chooser.showDialog(
                    getScene() == null ? null : getScene().getWindow());
            if (dir == null) {
                return;
            }
            String name = suggestFileName(urlField.getText());
            pathField.setText(new java.io.File(dir, name).getAbsolutePath());
        });
        HBox pathRow = new HBox(8, pathField, pick);
        pathRow.setAlignment(Pos.CENTER_LEFT);

        // ---- 线程数
        javafx.scene.control.ComboBox<Integer> threadsBox = new javafx.scene.control.ComboBox<>();
        threadsBox.getItems().addAll(1, 2, 4, 8, 16, 32, 64);
        threadsBox.setValue(16);
        threadsBox.getStyleClass().add("mt-combo");
        threadsBox.setPrefWidth(88);
        Label threadHint = new Label("默认 16；单连接限速的站点可调到 32/64");
        threadHint.getStyleClass().add("mt-hint");
        Label threadWarn = new Label("线程过多可能被服务器限速");
        threadWarn.getStyleClass().add("mt-warn");
        threadWarn.setVisible(false);
        threadWarn.setManaged(false);
        final java.util.concurrent.atomic.AtomicBoolean runningThreads =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        final com.mclauncher.download.HttpFileDownloader[] current = new com.mclauncher.download.HttpFileDownloader[1];
        threadsBox.valueProperty().addListener((o, ov, nv) -> {
            boolean many = nv != null && nv > 16;
            threadWarn.setVisible(many);
            threadWarn.setManaged(many);
            // 下载进行中改线程数：立即生效（工作线程抢块模型）
            if (runningThreads.get() && current[0] != null && nv != null) {
                current[0].setThreads(nv);
                com.mclauncher.AuditLog.write("mtdl", "threads -> " + nv);
            }
        });
        javafx.scene.control.TextField limitField = new javafx.scene.control.TextField(
                config.getDownloadLimitKbps() > 0
                        ? String.valueOf(config.getDownloadLimitKbps()) : "");
        limitField.setPromptText("0 = 不限速");
        limitField.getStyleClass().add("mt-input");
        limitField.setPrefWidth(120);
        HBox limitRow = new HBox(10, new Label("限速 (KB/s)") {{
            getStyleClass().add("mt-label");
        }}, limitField);

        HBox threadRow = new HBox(10, new Label("线程数") {{
            getStyleClass().add("mt-label");
        }}, threadsBox, threadHint, threadWarn);
        threadRow.setAlignment(Pos.CENTER_LEFT);

        // 进度/取消统一由下载中心负责，这里只保留一句校验提示
        Label status = new Label();
        status.getStyleClass().add("mt-status");
        status.setVisible(false);
        status.setManaged(false);

        Button start = new Button("开始下载");
        start.getStyleClass().add("btn-primary");
        start.setMinWidth(96);
        start.setOnAction(e -> {
            String url = urlField.getText() == null ? "" : urlField.getText().trim();
            String path = pathField.getText() == null ? "" : pathField.getText().trim();
            if (url.isEmpty() || path.isEmpty()) {
                status.setText("请先填写下载地址，并选择保存位置");
                status.setVisible(true);
                status.setManaged(true);
                return;
            }
            com.mclauncher.download.HttpFileDownloader downloader;
            try {
                int limit = 0;
                try {
                    limit = limitField.getText() == null || limitField.getText().isBlank()
                            ? 0 : Math.max(0, Integer.parseInt(limitField.getText().trim()));
                } catch (NumberFormatException ignored) {
                }
                config.setDownloadLimitKbps(limit);
                configManager.save(config);
                com.mclauncher.download.DownloadCenter.setDownloadLimitKbps(limit);
                downloader = new com.mclauncher.download.HttpFileDownloader(
                        url, Path.of(path),
                        threadsBox.getValue() == null ? 16 : threadsBox.getValue(), limit);
            } catch (IllegalArgumentException ex) {
                status.setText(ex.getMessage());
                status.setVisible(true);
                status.setManaged(true);
                return;
            }
            status.setVisible(false);
            status.setManaged(false);
            current[0] = downloader;
            runningThreads.set(true);
            String fileName = Path.of(path).getFileName().toString();
            // 进度、速度、取消都在下载中心；这里点完直接跳过去
            com.mclauncher.download.DownloadCenter.start(fileName, url, task -> {
                task.onCancel(downloader::cancel);
                downloader.run(new com.mclauncher.download.HttpFileDownloader.Listener() {
                    @Override
                    public void onProgress(long received, long total, double speed) {
                        javafx.application.Platform.runLater(() -> {
                            task.progressProperty().set(
                                    total > 0 ? (double) received / total : -1);
                            task.setSubtitle(formatSize(received)
                                    + (total > 0 ? " / " + formatSize(total) : ""));
                            task.setSpeedText(speed > 0
                                    ? String.format("%.1f MB/s", speed / 1048576.0) : "");
                        });
                    }

                    @Override
                    public void onMessage(String message) {
                        javafx.application.Platform.runLater(() -> task.setSubtitle(message));
                    }
                });
                runningThreads.set(false);
            });
        });

        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox actions = new HBox(8, status, gap, start);
        actions.setAlignment(Pos.CENTER_RIGHT);
        VBox body = new VBox(12,
                subtitle("粘贴直链，选择保存位置，按线程数分段下载"),
                labeled("下载地址", urlField),
                labeled("保存位置", pathRow),
                threadRow,
                limitRow,
                actions);
        VBox card = card("多线程下载", body);
        ((HBox) card.getChildren().get(0)).setStyle("-fx-border-width: 0;");
        return card;
    }

    /** 从下载地址里取文件名；取不到时用 download.bin */
    private static String suggestFileName(String url) {
        if (url == null || url.isBlank()) {
            return "download.bin";
        }
        try {
            String path = java.net.URI.create(url.trim()).getPath();
            if (path != null) {
                String name = path.substring(path.lastIndexOf('/') + 1);
                if (!name.isBlank()) {
                    return java.net.URLDecoder.decode(name,
                            java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        return "download.bin";
    }

    private static Label subtitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("mt-subtitle");
        return label;
    }

    private static VBox labeled(String text, javafx.scene.Node field) {
        Label label = new Label(text);
        label.getStyleClass().add("mt-label");
        VBox box = new VBox(5, label, field);
        return box;
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format("%.1f MB", bytes / 1048576.0);
        }
        return String.format("%.2f GB", bytes / 1073741824.0);
    }

    /** Minecraft 离线 UUID：UUID.nameUUIDFromBytes("OfflinePlayer:" + name) */
    private static String offlineUuid(String name) {
        return java.util.UUID.nameUUIDFromBytes(
                ("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .toString();
    }

    private void openFolderSafe(Path dir) {
        try {
            java.nio.file.Files.createDirectories(dir);
            java.awt.Desktop.getDesktop().open(dir.toFile());
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    private static void deleteTree(Path root) {
        try (var walk = java.nio.file.Files.walk(root)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                java.nio.file.Files.deleteIfExists(p);
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 高级：Java / 自定义命令 / 图形 / 本地库 合并为一个页面 */
    private Node advancedSection() {
        VBox box = new VBox(16,
                unwrapScroll(jvmSection()),
                unwrapScroll(commandSection()),
                unwrapScroll(graphicsSection()),
                unwrapScroll(librarySection()));
        return scroll(box);
    }

    /** 取出内部区块，避免两层 ScrollPane 嵌套 */
    private static Node unwrapScroll(Node node) {
        if (node instanceof javafx.scene.control.ScrollPane sp && sp.getContent() != null) {
            return sp.getContent();
        }
        return node;
    }

    private void select(int index) {
        for (int i = 0; i < navItems.size(); i++) {
            navItems.get(i).getStyleClass().remove("selected");
            if (i == index) {
                navItems.get(i).getStyleClass().add("selected");
            }
        }
        Node page = switch (index) {
            case 1 -> advancedSection();
            case 2 -> gameSection();
            case 3 -> downloadSection();
            case 4 -> appearancePage;
            case 5 -> aboutSection();
            case 6 -> toolboxSection();
            case 7 -> logsSection();
            default -> launcherSection();
        };
        content.getChildren().setAll(page);
        animateEnter(page);
    }

    /** 分类切换：内容从下往上、由小到大淡入（带轻微模糊收敛） */
    private void animateEnter(Node page) {
        page.setOpacity(0);
        page.setTranslateY(22);
        page.setScaleX(0.965);
        page.setScaleY(0.965);
        if (CardAnimator.isReducedMotion()) {
            page.setOpacity(1);
            page.setTranslateY(0);
            page.setScaleX(1);
            page.setScaleY(1);
            return;
        }
        javafx.scene.effect.GaussianBlur blur = new javafx.scene.effect.GaussianBlur(4);
        page.setEffect(blur);
        javafx.animation.Interpolator ease = Motion.EASE_OUT;
        javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(300),
                        new javafx.animation.KeyValue(page.opacityProperty(), 1, ease),
                        new javafx.animation.KeyValue(page.translateYProperty(), 0, ease),
                        new javafx.animation.KeyValue(page.scaleXProperty(), 1, ease),
                        new javafx.animation.KeyValue(page.scaleYProperty(), 1, ease)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(220),
                        new javafx.animation.KeyValue(blur.radiusProperty(), 0, ease)));
        timeline.setOnFinished(e -> page.setEffect(null));
        timeline.play();
    }

    private Node launcherSection() {
        Button moveData = new Button();
        moveData.getStyleClass().add("tool-copy");
        javafx.scene.shape.SVGPath folderGlyph = new javafx.scene.shape.SVGPath();
        // 带折页分隔的文件夹：一体轮廓 + 一条翻盖线，比"矩形+三角"更有体积感
        folderGlyph.setContent("M 2.8 6.2 C 2.8 5.4 3.4 4.8 4.2 4.8 H 8 L 9.8 6.8 H 15.8 "
                + "C 16.6 6.8 17.2 7.4 17.2 8.2 V 14.2 C 17.2 15 16.6 15.6 15.8 15.6 H 4.2 "
                + "C 3.4 15.6 2.8 15 2.8 14.2 Z M 2.8 9 H 17.2");
        folderGlyph.getStyleClass().add("tool-copy-glyph");
        folderGlyph.setScaleX(1.05);
        folderGlyph.setScaleY(1.05);
        moveData.setGraphic(folderGlyph);
        moveData.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        moveData.setTooltip(new javafx.scene.control.Tooltip("更改文件存放位置"));
        moveData.setOnAction(e -> changeDataLocation());
        javafx.scene.control.Label pathLabel = new javafx.scene.control.Label(
                shortPath(com.mclauncher.AppHome.home()));
        pathLabel.getStyleClass().add("path-chip-text");
        pathLabel.setTooltip(new javafx.scene.control.Tooltip(
                com.mclauncher.AppHome.home().toString()));
        HBox dataActions = new HBox(4, pathLabel, moveData);
        dataActions.getStyleClass().add("path-chip");
        dataActions.setAlignment(Pos.CENTER_LEFT);
        dataActions.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        dataActions.setAlignment(Pos.CENTER_RIGHT);
        VBox main = card("启动器设置",
                row("文件存放位置", "账号、缓存、日志与默认游戏目录都在这里", dataActions),
                gameDirRow(),
                switchRow("允许同时运行多个启动器",
                        "关闭后同一时间只允许一个窗口（避免配置互相覆盖）",
                        config.isAllowMultiInstance(),
                        v -> save(c -> c.setAllowMultiInstance(v))),
                choice("启动器可见性", "游戏启动后如何处理启动器窗口",
                        List.of("游戏启动后隐藏启动器", "保持显示"),
                        config.isHideAfterLaunch() ? "游戏启动后隐藏启动器" : "保持显示",
                        v -> save(c -> c.setHideAfterLaunch("游戏启动后隐藏启动器".equals(v)))),
                switchRow("允许启动器修改游戏", "通过附加 Java Agent 修改游戏以改善游戏体验",
                        config.isAllowGamePatches(), v -> save(c -> c.setAllowGamePatches(v))),
                switchRow("自动切换游戏语言", null, config.isAutoSwitchGameLanguage(),
                        v -> save(c -> c.setAutoSwitchGameLanguage(v))),
                switchRow("查看日志", "启动游戏后自动打开日志窗口", config.isOpenLogWindow(),
                        v -> save(c -> c.setOpenLogWindow(v))),
                switchRow("输出调试日志", null, config.isOutputDebugLog(),
                        v -> save(c -> c.setOutputDebugLog(v))),
                switchRow("不检查游戏完整性", null, config.isSkipGameIntegrityCheck(),
                        v -> save(c -> c.setSkipGameIntegrityCheck(v))),
                fieldRow("微软 client_id", "用于微软账号登录的应用 ID",
                        config.getMicrosoftClientId(), "Azure 公开客户端 ID",
                        v -> save(c -> c.setMicrosoftClientId(v))),
                fieldRow("头像 API", "离线账号头像查询接口",
                        config.getAvatarApiBase(), "https://api.rms.net.cn",
                        v -> save(c -> c.setAvatarApiBase(v))));

        VBox language = card("语言",
                choice("语言", "重启后生效",
                        List.of("跟随系统语言", "简体中文", "English"),
                        switch (config.getLauncherLanguage()) {
                            case "zh_cn" -> "简体中文";
                            case "en_us" -> "English";
                            default -> "跟随系统语言";
                        },
                        v -> save(c -> c.setLauncherLanguage(switch (v) {
                            case "简体中文" -> "zh_cn";
                            case "English" -> "en_us";
                            default -> "system";
                        }))));

        VBox misc = card("杂项",
                switchRow("不启用愚人节功能", "重启后生效", config.isDisableAprilFools(),
                        v -> save(c -> c.setDisableAprilFools(v))));

        VBox debug = card("调试",
                iconActionRow("日志文件夹", "打开启动器日志所在目录",
                        "M 3 5.5 L 8 4 L 9.5 5.6 L 16.4 5.6 L 16.4 15 L 3 15 Z",
                        this::openLog),
                actionRow("导出启动器日志", "把 logs 目录打包成 zip", "导出", this::exportLogs));

        VBox update = card("启动器更新",
                updateRow(),
                choice("更新通道", "稳定版经过完整测试；预览版可提前体验新功能",
                        List.of("稳定版", "提前预览版"),
                        "preview".equals(config.getUpdateChannel()) ? "提前预览版" : "稳定版",
                        v -> save(c -> c.setUpdateChannel(
                                "提前预览版".equals(v) ? "preview" : "stable"))),
                switchRow("不自动显示更新弹窗", "启用后启动器不会自动弹出更新提示",
                        config.isSuppressUpdatePopup(),
                        v -> save(c -> c.setSuppressUpdatePopup(v))));

        return scroll(new VBox(12, main, update, language, misc, debug));
    }

    private Node jvmSection() {
        return scroll(new VBox(12, cardWithHelp("Java 虚拟机设置",
                "这三个开关是干什么的",
                """
添加默认的 Java 虚拟机参数：
出门前帮你把钥匙、钱包塞进包里——启动器替你加几条常用基础参数（限制内存池、别乱回收内存）。关掉就什么都不加，完全靠 Java 默认设置。一般不用关。

自动添加 Java 虚拟机优化参数：
给"清垃圾的保洁"换更勤快的排班（G1 回收器调优）。开着内存回收更平稳、卡顿少一点；关掉也不出错，只是没那么顺。普通玩家保持开着。

检查 Java 虚拟机与游戏的兼容性：
像装软件前先看一眼"这软件要 Windows 10，你是 Windows 7"。开着时版本不匹配会直接拦下并说明原因，避免启动后神秘闪退；关掉则不检查、硬启动，适合你知道自己在干什么的时候。

一句话：前两个是帮你加参数，第三个是帮你把关版本。默认全开最省心。
""",

                switchRow("添加默认的 Java 虚拟机参数",
                        "按 Java 版本注入基础参数（元空间上限、禁用显式 GC）",
                        config.isAddDefaultJvmArgs(),
                        v -> save(c -> c.setAddDefaultJvmArgs(v))),
                switchRow("自动添加 Java 虚拟机优化参数",
                        "追加 G1 回收器调优参数，适合大多数现代版本",
                        config.isAddOptimizedJvmArgs(),
                        v -> save(c -> c.setAddOptimizedJvmArgs(v))),
                switchRow("检查 Java 虚拟机与游戏的兼容性",
                        "版本要求高于当前 Java 时拒绝启动，避免启动即崩溃",
                        !config.isSkipJvmCompatibilityCheck(),
                        v -> save(c -> c.setSkipJvmCompatibilityCheck(!v))),
                fieldRow("Java 虚拟机参数",
                        "留空则不追加；多个参数用空格分隔",
                        config.getExtraJvmArgs(),
                        "例如 -XX:+UseG1GC", v -> save(c -> c.setExtraJvmArgs(v))))));
    }

    private Node gameSection() {
        return scroll(new VBox(12,
                card("基本设置", choice("默认版本隔离策略",
                        "安装新实例时，是否为该实例开启版本隔离",
                        List.of("隔离", "不隔离"),
                        "global".equals(config.getIsolationPolicy()) ? "不隔离" : "隔离",
                        v -> save(c -> c.setIsolationPolicy(
                                "不隔离".equals(v) ? "global" : "isolate")))),
                card("预设", presetRow()),
                card("游戏设置",
                        javaRow(),
                        memoryRow(),
                        choice("游戏窗口类型", null, List.of("窗口化", "全屏", "最大化"),
                                switch (config.getWindowType()) {
                                    case "fullscreen" -> "全屏";
                                    case "maximized" -> "最大化";
                                    default -> "窗口化";
                                },
                                v -> save(c -> {
                                    String type = switch (v) {
                                        case "全屏" -> "fullscreen";
                                        case "最大化" -> "maximized";
                                        default -> "windowed";
                                    };
                                    c.setWindowType(type);
                                    // options.txt 的 fullscreen 开关跟随窗口类型
                                    c.setFullscreen("fullscreen".equals(type));
                                })),
                        fieldRow("快速游玩", "启动游戏后直接进入指定服务器或世界",
                                config.getQuickPlayTarget(), "世界名或服务器地址",
                                v -> save(c -> c.setQuickPlayTarget(v))),
                        fieldRow("窗口宽度", "窗口模式下的初始宽度",
                                String.valueOf(config.getWindowWidth()), "854",
                                v -> saveInt(v, n -> c -> c.setWindowWidth(n))),
                        fieldRow("窗口高度", "窗口模式下的初始高度",
                                String.valueOf(config.getWindowHeight()), "480",
                                v -> saveInt(v, n -> c -> c.setWindowHeight(n))),
                        choice("游戏语言", null, List.of("简体中文", "English"),
                                "en_us".equals(config.getGameLanguage()) ? "English" : "简体中文",
                                v -> save(c -> c.setGameLanguage(
                                        "English".equals(v) ? "en_us" : "zh_cn"))),
                        switchRow("自动为 Java 使用高性能显卡",
                                "启动 Minecraft 时自动使用高性能显卡。支持 Windows 和 Linux。",
                                config.isHighPerformanceGpu(), enabled -> {
                                    save(c -> c.setHighPerformanceGpu(enabled));
                                    applyGpuPreference(enabled,
                                            new javafx.scene.control.Label());
                                }),
                switchRow("启动前自动备份", "距上次备份超过 12 小时才执行，最多保留 5 份",
                        config.isAutoBackup(), v -> save(c -> c.setAutoBackup(v))),
                choice("备份内容", "自动备份包含哪些内容",
                        List.of("全部", "仅配置", "仅存档"),
                        "saves".equals(config.getAutoBackupScope()) ? "仅存档"
                                : "config".equals(config.getAutoBackupScope()) ? "仅配置" : "全部",
                        v2 -> save(c -> c.setAutoBackupScope(
                                "仅存档".equals(v2) ? "saves"
                                        : "仅配置".equals(v2) ? "config" : "all"))),
                switchRow("退出后自动备份", "游戏退出后立刻备份一次实例",
                        config.isAutoBackupOnExit(),
                        v2 -> save(c -> c.setAutoBackupOnExit(v2))),
                choice("备份间隔", "启动前距上次备份超过该间隔才执行",
                        List.of("关闭", "每 6 小时", "每 12 小时", "每 24 小时", "每 48 小时"),
                        config.getBackupIntervalHours() == 0 ? "关闭"
                                : "每 " + config.getBackupIntervalHours() + " 小时",
                        v2 -> save(c -> c.setBackupIntervalHours(switch (v2) {
                            case "每 6 小时" -> 6;
                            case "每 12 小时" -> 12;
                            case "每 24 小时" -> 24;
                            case "每 48 小时" -> 48;
                            default -> 0;
                        }))),
                backupDirRow())));
    }

    private Node commandSection() {
        return scroll(new VBox(12, card("自定义命令",
                fieldRow("游戏启动前执行命令", "将在游戏启动前调用",
                        config.getPreLaunchCommand(), "例如 echo start",
                        v -> save(c -> c.setPreLaunchCommand(v))),
                fieldRow("包装命令", "如填写 optirun 后，启动命令将从 java … 变为 optirun java …",
                        config.getWrapperCommand(), "例如 optirun",
                        v -> save(c -> c.setWrapperCommand(v))),
                fieldRow("游戏结束后执行命令", "将在游戏结束后调用",
                        config.getPostExitCommand(), "例如 echo done",
                        v -> save(c -> c.setPostExitCommand(v))))));
    }

    private Node graphicsSection() {
        return scroll(new VBox(12, card("图形设置",
                choice("图形 API", "仅对 Minecraft 26.2+ 生效",
                        List.of("默认", "OpenGL", "Vulkan"),
                        switch (config.getGraphicsApi()) {
                            case "opengl" -> "OpenGL";
                            case "vulkan" -> "Vulkan";
                            default -> "默认";
                        },
                        v -> save(c -> c.setGraphicsApi(switch (v) {
                            case "OpenGL" -> "opengl";
                            case "Vulkan" -> "vulkan";
                            default -> "default";
                        }))),
                fieldRow("OpenGL 渲染器 / 驱动", "留空或 default 表示交给显卡驱动决定",
                        config.getOpenGlRenderer(), "default",
                        v -> save(c -> c.setOpenGlRenderer(v.trim().isEmpty() ? "default" : v.trim()))),
                fieldRow("Vulkan 渲染器 / 驱动", "需要显卡与驱动支持 Vulkan",
                        config.getVulkanRenderer(), "default",
                        v -> save(c -> c.setVulkanRenderer(v.trim().isEmpty() ? "default" : v.trim()))))));
    }

    /** 关于：品牌区 + 贡献者名单（头像 + 名称 + 说明 + 跳转） */
    private Node aboutSection() {
        // 品牌区：直接画矢量字母标记（无底纹、无描边），小尺寸下也不会出现"白框里的缩小图标"
        javafx.scene.Node monogram;
        // 关于页与任务栏使用同一张图标（白底 + 细线 A），保证两处完全一致
        var iconUrl = HmclSettingsPage.class.getResource("/images/icon.png");
        if (iconUrl != null) {
            javafx.scene.image.ImageView mark = new javafx.scene.image.ImageView(
                    new javafx.scene.image.Image(iconUrl.toExternalForm(), 88, 88, true, true));
            mark.setFitWidth(44);
            mark.setFitHeight(44);
            mark.setSmooth(true);
            monogram = mark;
        } else {
            Label fallback = new Label("ACL");
            fallback.getStyleClass().add("about-monogram");
            monogram = fallback;
        }

        VBox brand = new VBox(3,
                new Label("Aero Craft Launcher") {{
                    getStyleClass().add("about-title");
                }},
                new Label("Minecraft 启动器 · 简洁、快速、可定制") {{
                    getStyleClass().add("about-sub");
                }});
        String commit = com.mclauncher.AppInfo.COMMIT;
        Label version = new Label("v" + com.mclauncher.AppInfo.VERSION
                + (commit.isBlank() || "dev".equals(commit) ? "" : " (" + commit + ")"));
        version.getStyleClass().add("about-version");
        Region brandSpacer = new Region();
        HBox.setHgrow(brandSpacer, Priority.ALWAYS);
        HBox hero = new HBox(12, monogram, brand, brandSpacer, version);
        hero.setAlignment(Pos.CENTER_LEFT);

        // 头像、名称、说明、主页链接
        String[][] developers = {
                {"松间纱雾", "制作人 · 整体设计、界面实现、功能开发",
                        "https://github.com/baiqingxia123",
                        "baiqingxia123", null},
                {"Qi_iling", "提供思路与技术支持",
                        "https://github.com/QiLing-Yu",
                        "QiLing-Yu", null},
        };
        String[][] thanks = {
                {"Zkitefly", "EasyTier 公共节点与文档维护",
                        "https://github.com/zkitefly", "zkitefly"},
                {"burningtnt", "陶瓦联机（Terracotta）作者",
                        "https://github.com/burningtnt", "burningtnt"},
                {"bangbang93", "提供 BMCLAPI 下载源，欢迎赞助 BMCLAPI",
                        "https://github.com/bangbang93", "bangbang93"},
                {"MC 百科", "提供模组中文名称与简介数据", "https://www.mcmod.cn",
                        avatarUrl("mcmod.png"), null}
        };
        VBox devBox = new VBox(14);
        for (String[] person : developers) {
            String glyph = person.length > 4 ? person[4] : null;
            devBox.getChildren().add(creditRow(person[0], person[1], person[2], person[3],
                    true, glyph));
        }
        VBox thanksBox = new VBox(14);
        for (String[] person : thanks) {
            String glyph = person.length > 4 ? person[4] : null;
            thanksBox.getChildren().add(creditRow(person[0], person[1], person[2], person[3],
                    true, glyph));
        }

        // 开源项目清单：本项目实际使用的依赖与数据来源
        String[][] projects = {
                {"JavaFX", "界面框架 · GPL v2 + Classpath Exception", "https://github.com/openjdk/jfx"},
                {"Gson", "JSON 解析 · Apache-2.0", "https://github.com/google/gson"},
                {"Jackson Databind", "版本规则解析 · Apache-2.0", "https://github.com/FasterXML/jackson"},
                {"TwelveMonkeys ImageIO", "WebP 图像解码 · BSD-3-Clause", "https://github.com/haraldk/TwelveMonkeys"},
                {"OpenJDK", "运行时环境 · GPL v2 + Classpath Exception", "https://github.com/openjdk/jdk"},
                {"BMCLAPI", "版本与资源下载镜像", "https://github.com/bangbang93/BMCLAPI"},
                {"MCIM", "Modrinth / CurseForge 镜像", "https://github.com/mcim-org"},
                {"MC 百科 API", "模组中文名称与简介", "https://www.mcmod.cn"},
                {"HMCL 元数据", "Forge / OptiFine 版本索引", "https://github.com/HMCL-dev/HMCL"},
                {"Terracotta", "陶瓦联机 · GPL-3.0", "https://github.com/burningtnt/Terracotta"},
                {"EasyTier", "P2P 组网 · LGPL-3.0", "https://github.com/EasyTier/EasyTier"},
                {"JCodec", "内置 H.264 解码 · BSD-2", "https://github.com/jcodec/jcodec"},
                {"JavaCV / FFmpeg", "可选解码器 · Apache-2.0 / LGPL",
                        "https://github.com/bytedeco/javacv"},
                {"Fabric", "加载器图标 · Apache-2.0", "https://github.com/FabricMC/fabric"},
                {"Quilt", "加载器图标 · Apache-2.0", "https://github.com/QuiltMC/quilt-loader"},
                {"Minecraft Forge", "加载器图标 · LGPL-2.1", "https://github.com/MinecraftForge/MinecraftForge"},
                {"NeoForge", "加载器图标 · LGPL-2.1", "https://github.com/neoforged/NeoForge"},
                {"LiteLoader", "加载器图标", "https://www.liteloader.com"}
        };
        VBox projectsBox = new VBox(14);
        for (String[] project : projects) {
            // 有官方图标的项目（如 MC 百科）显示图标，其余保持纯文字
            boolean hasIcon = project.length > 3 && project[3] != null && !project[3].isBlank();
            projectsBox.getChildren().add(creditRow(project[0], project[1], project[2],
                    hasIcon ? project[3] : null, hasIcon, null));
        }

        VBox body = new VBox(0, hero,
                sectionLabel("开发"), devBox,
                sectionLabel("特别感谢"), thanksBox,
                sectionLabel("开源项目"), projectsBox);
        VBox aboutCard = card("关于", body);
        // 关于页去掉标题下方的分隔线，品牌区直接与标题留白衔接
        if (!aboutCard.getChildren().isEmpty()
                && aboutCard.getChildren().get(0) instanceof HBox head) {
            head.setStyle("-fx-border-width: 0;");
        }
        return aboutCard;
    }

    /** 一行贡献者：圆形头像 + 名称/说明 + 主页跳转箭头 */
    /** 已加载头像的内存缓存，避免每次进「关于」重新解码/联网 */
    private static final java.util.Map<String, javafx.scene.image.Image> AVATAR_MEMO =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 启动后空闲时预取「关于」页头像 */
    public static void prefetchAvatars() {
        String[] urls = {
                githubAvatar("baiqingxia123"), githubAvatar("QiLing-Yu"),
                githubAvatar("zkitefly"), githubAvatar("burningtnt"),
                githubAvatar("bangbang93"), avatarUrl("mcmod.png")};
        Thread t = new Thread(() -> {
            for (String url : urls) {
                if (url == null) {
                    continue;
                }
                try {
                    java.nio.file.Path cached = avatarCacheFile(url);
                    javafx.scene.image.Image img;
                    if (java.nio.file.Files.isRegularFile(cached)) {
                        img = new javafx.scene.image.Image(cached.toUri().toString(), 68, 68, true, true);
                    } else if (url.startsWith("classpath:")) {
                        java.nio.file.Files.createDirectories(cached.getParent());
                        try (var in = HmclSettingsPage.class.getResourceAsStream(
                                url.substring("classpath:".length()))) {
                            if (in != null) {
                                java.nio.file.Files.copy(in, cached);
                                img = new javafx.scene.image.Image(cached.toUri().toString(), 68, 68, true, true);
                            } else {
                                continue;
                            }
                        }
                    } else {
                        img = new javafx.scene.image.Image(url, 68, 68, true, true, true);
                    }
                    if (img != null && !img.isError()) {
                        AVATAR_MEMO.put(url, img);
                    }
                } catch (Exception ignored) {
                }
            }
        }, "avatar-prefetch");
        t.setDaemon(true);
        t.start();
    }

    private static String avatarUrl(String file) {
        // 用 classpath 前缀，交给 loadAvatar 按输入流读取，避免 jar: URL 加载失败
        var u = HmclSettingsPage.class.getResource("/images/avatars/" + file);
        return u == null ? null : "classpath:/images/avatars/" + file;
    }

    private Node creditRow(String name, String desc, String url, String avatarUser) {
        return creditRow(name, desc, url, avatarUser, true);
    }

    private Node creditRow(String name, String desc, String url, String avatarUser,
                           boolean showAvatar) {
        return creditRow(name, desc, url, avatarUser, showAvatar, null);
    }

    private Node creditRow(String name, String desc, String url, String avatarUser,
                           boolean showAvatar, String glyphPath) {
        javafx.scene.layout.StackPane avatar = new javafx.scene.layout.StackPane();
        avatar.getStyleClass().add("about-avatar");
        avatar.setMinSize(34, 34);
        avatar.setPrefSize(34, 34);
        avatar.setMaxSize(34, 34);
        Label letter = new Label(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
        letter.getStyleClass().add("about-avatar-letter");
        avatar.getChildren().add(letter);
        if (avatarUser != null) {
            boolean direct = avatarUser.startsWith("http")
                    || avatarUser.startsWith("file:")
                    || avatarUser.startsWith("classpath:");
            loadAvatar(avatar, letter, direct ? avatarUser : githubAvatar(avatarUser));
        }

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("about-name");
        VBox info = new VBox(2, nameLabel);
        if (desc != null && !desc.isBlank()) {
            Label descLabel = new Label(desc);
            descLabel.getStyleClass().add("about-desc");
            info.getChildren().add(descLabel);
        }
        HBox.setHgrow(info, Priority.ALWAYS);

        Button open = new Button();
        javafx.scene.shape.SVGPath arrow = new javafx.scene.shape.SVGPath();
        arrow.setContent("M 4 12 L 12 4 M 6 4 H 12 V 10");
        arrow.getStyleClass().add("about-link-icon");
        open.setGraphic(arrow);
        open.getStyleClass().add("about-link");
        open.setOnAction(e -> openUrl(url));
        open.setTooltip(new javafx.scene.control.Tooltip("打开主页"));

        HBox row = showAvatar ? new HBox(12, avatar, info, open) : new HBox(12, info, open);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("about-row");
        return row;
    }

    /** GitHub 头像 CDN 地址（比 github.com/<user>.png 快很多） */
    public static String githubAvatar(String user) {
        return "https://avatars.githubusercontent.com/" + user + "?s=68";
    }

    /** 头像本地缓存文件（与加载逻辑共用同一命名规则） */
    public static java.nio.file.Path avatarCacheFile(String url) {
        String fileName = url.replaceAll("[^A-Za-z0-9._-]", "_");
        return com.mclauncher.CachePaths.root().resolve("avatars").resolve(fileName);
    }

    /** 加载头像：缓存命中立即显示，未命中走后台线程，失败保留首字母占位 */
    private void loadAvatar(javafx.scene.layout.StackPane holder, Label letter, String url) {
        javafx.scene.image.Image memo = AVATAR_MEMO.get(url);
        if (memo != null) {
            showAvatar(holder, letter, memo);
            return;
        }
        // 缓存优先：读几十 KB 文件，可直接在 UI 线程完成，避免"先白一下"
        try {
            java.nio.file.Path cached = avatarCacheFile(url);
            if (java.nio.file.Files.isRegularFile(cached)) {
                javafx.scene.image.Image img = new javafx.scene.image.Image(
                        cached.toUri().toString(), 68, 68, true, true);
                AVATAR_MEMO.put(url, img);
                showAvatar(holder, letter, img);
                return;   // 缓存已显示，无需再走网络，避免重复添加 ImageView
            }
        } catch (Exception ignored) {   // 读缓存失败不阻塞网络加载
        }
        Thread t = new Thread(() -> {
            try {
                if (url.startsWith("classpath:")) {
                    // 内置头像先落到缓存文件，再走与网络头像相同的加载路径
                    java.nio.file.Path cached = avatarCacheFile(url);
                    java.nio.file.Files.createDirectories(cached.getParent());
                    if (!java.nio.file.Files.isRegularFile(cached)) {
                        try (var in = HmclSettingsPage.class.getResourceAsStream(
                                url.substring("classpath:".length()))) {
                            if (in == null) {
                                return;
                            }
                            java.nio.file.Files.copy(in, cached);
                        }
                    }
                    javafx.scene.image.Image img = new javafx.scene.image.Image(
                            cached.toUri().toString(), 68, 68, true, true);
                    javafx.application.Platform.runLater(() -> {
                        javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(img);
                        view.setFitWidth(34);
                        view.setFitHeight(34);
                        view.setPreserveRatio(true);
                        javafx.scene.shape.Rectangle clip =
                                new javafx.scene.shape.Rectangle(34, 34);
                        clip.setArcWidth(34);
                        clip.setArcHeight(34);
                        view.setClip(clip);
                        letter.setVisible(false);
                        holder.getChildren().add(view);
                    });
                    return;
                }
                java.nio.file.Path cached = avatarCacheFile(url);
                java.nio.file.Files.createDirectories(cached.getParent());
                javafx.scene.image.Image image;
                if (java.nio.file.Files.isRegularFile(cached)) {
                    image = new javafx.scene.image.Image(cached.toUri().toString(), 68, 68, true, true);
                } else {
                    image = new javafx.scene.image.Image(url, 68, 68, true, true, true);
                }
                if (image.isError()) {
                    return;
                }
                if (!java.nio.file.Files.isRegularFile(cached)) {
                    saveImage(image, cached);
                }
                javafx.application.Platform.runLater(() -> {
                    javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(image);
                    view.setFitWidth(34);
                    view.setFitHeight(34);
                    view.setPreserveRatio(true);
                    javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(34, 34);
                    clip.setArcWidth(34);
                    clip.setArcHeight(34);
                    view.setClip(clip);
                    letter.setVisible(false);
                    holder.getChildren().add(view);
                });
            } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
            }
        }, "avatar-loader");
        t.setDaemon(true);
        t.start();
    }

    private void showAvatar(javafx.scene.layout.StackPane holder, Label letter,
                            javafx.scene.image.Image image) {
        if (image == null || image.isError()) {
            return;
        }
        Runnable add = () -> {
            javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(image);
            view.setFitWidth(34);
            view.setFitHeight(34);
            view.setPreserveRatio(true);
            javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(34, 34);
            clip.setArcWidth(34);
            clip.setArcHeight(34);
            view.setClip(clip);
            letter.setVisible(false);
            holder.getChildren().add(view);
        };
        if (javafx.application.Platform.isFxApplicationThread()) {
            add.run();
        } else {
            javafx.application.Platform.runLater(add);
        }
    }

    /** 把已下载的头像写入本地缓存，下次直接读盘（避免每次都等网络） */
    private void saveImage(javafx.scene.image.Image image, java.nio.file.Path target) {
        try {
            int w = (int) image.getWidth();
            int h = (int) image.getHeight();
            java.awt.image.BufferedImage buffered =
                    new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            javafx.scene.image.PixelReader reader = image.getPixelReader();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    buffered.setRGB(x, y, reader.getArgb(x, y));
                }
            }
            javax.imageio.ImageIO.write(buffered, "png", target.toFile());
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    private void openUrl(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    private Region rule() {
        Region r = new Region();
        r.getStyleClass().add("about-rule");
        r.setMinHeight(1);
        r.setPrefHeight(1);
        return r;
    }

    private Label sectionLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("about-section");
        VBox.setMargin(label, new Insets(26, 0, 14, 0));
        return label;
    }

    private Node creditRow(String role, String name, String desc) {
        Label roleLabel = new Label(role);
        roleLabel.getStyleClass().add("about-role");
        roleLabel.setMinWidth(88);
        roleLabel.setPrefWidth(88);
        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("about-name");
        Label descLabel = new Label(desc);
        descLabel.getStyleClass().add("about-desc");
        VBox right = new VBox(1, nameLabel, descLabel);
        HBox row = new HBox(16, roleLabel, right);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("about-row");
        return row;
    }

    private Node infoLine(String key, String value) {
        Label k = new Label(key);
        k.getStyleClass().add("about-role");
        k.setMinWidth(88);
        k.setPrefWidth(88);
        Label v = new Label(value);
        v.getStyleClass().add("about-value");
        HBox row = new HBox(16, k, v);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("about-row");
        return row;
    }

    private Node librarySection() {
        return scroll(new VBox(12, card("本地库设置",
                switchRow("使用自定义本地库", null, config.isUseCustomLibDir(),
                        v -> save(c -> c.setUseCustomLibDir(v))),
                fieldRow("本地库路径（LWJGL）", null, config.getCustomLibDir(),
                        "留空使用默认", v -> save(c -> c.setCustomLibDir(v))),
                switchRow("不尝试自动替换本地库", null, config.isNoLibraryReplace(),
                        v -> save(c -> c.setNoLibraryReplace(v))),
                switchRow("使用系统 GLFW", "仅 Linux / FreeBSD", config.isUseSystemGlfw(),
                        v -> save(c -> c.setUseSystemGlfw(v))),
                switchRow("使用系统 OpenAL", "仅 Linux / FreeBSD", config.isUseSystemOpenal(),
                        v -> save(c -> c.setUseSystemOpenal(v))))));
    }

    /** 已检测到的 Java 列表（后台线程填充） */
    private java.util.List<com.mclauncher.core.JavaDetector.JavaInfo> detectedJavas;
    private boolean detectingJavas;
    private Button javaValueButton;
    private javafx.scene.shape.SVGPath javaChevron;
    private Button javaDownloadBtn;
    private Button javaManagerBtn;

    /** 游戏 Java：按钮下方就地展开 HMCL 式列表（不弹菜单） */
    private final VBox javaListBox = new VBox(0);
    private boolean javaListOpen;

    /** 游戏实例位置：实例、模组、存档、光影所在目录 */
    private Node gameDirRow() {
        Label path = new Label(config.getGameDir());
        path.getStyleClass().add("hmcl-row-desc");
        path.setMaxWidth(360);
        path.setTooltip(new javafx.scene.control.Tooltip(path.getText()));
        Button pick = new Button();
        javafx.scene.shape.SVGPath folder = new javafx.scene.shape.SVGPath();
        folder.setContent("M 2.8 6.2 C 2.8 5.4 3.4 4.8 4.2 4.8 H 8 L 9.8 6.8 H 15.8 "
                + "C 16.6 6.8 17.2 7.4 17.2 8.2 V 14.2 C 17.2 15 16.6 15.6 15.8 15.6 H 4.2 "
                + "C 3.4 15.6 2.8 15 2.8 14.2 Z");
        folder.getStyleClass().add("tool-copy-glyph");
        pick.setGraphic(folder);
        pick.setTooltip(new javafx.scene.control.Tooltip("更改游戏实例位置"));
        pick.getStyleClass().add("tool-copy");
        pick.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        pick.setOnAction(e -> {
            var chooser = new javafx.stage.DirectoryChooser();
            chooser.setTitle("选择游戏实例目录");
            java.nio.file.Path current = java.nio.file.Path.of(config.getGameDir());
            if (java.nio.file.Files.isDirectory(current)) {
                chooser.setInitialDirectory(current.toFile());
            }
            var dir = chooser.showDialog(getScene() == null ? null : getScene().getWindow());
            if (dir == null) {
                return;
            }
            java.nio.file.Path oldDir = java.nio.file.Path.of(config.getGameDir());
            java.nio.file.Path newDir = dir.toPath();
            config.setGameDir(newDir.toAbsolutePath().toString());
            configManager.save(config);
            path.setText(newDir.toAbsolutePath().toString());
            path.setTooltip(new javafx.scene.control.Tooltip(newDir.toAbsolutePath().toString()));
            if (java.nio.file.Files.isDirectory(oldDir) && !oldDir.equals(newDir)) {
                ConfirmDialog.show(getScene() == null ? null : getScene().getRoot(),
                        "迁移现有文件？",
                        "新目录：" + newDir + "\n\n是否把旧目录里的实例、模组和存档迁移过去？",
                        "迁移", false, () -> migrateGameDir(oldDir, newDir));
            } else {
                Toast.show(getScene() == null ? null : getScene().getRoot(),
                        "已保存，重启启动器后生效");
            }
        });
        HBox control = new HBox(8, path, pick);
        control.setAlignment(Pos.CENTER_RIGHT);
        return row("游戏实例位置", "实例、模组、存档、光影所在的目录", control);
    }

    /** 后台迁移游戏目录（robocopy /MOVE），完成后提示重启 */
    private void migrateGameDir(java.nio.file.Path from, java.nio.file.Path to) {
        Toast.show(getScene() == null ? null : getScene().getRoot(), "开始迁移…");
        Thread t = new Thread(() -> {
            try {
                java.nio.file.Files.createDirectories(to);
                Process p = new ProcessBuilder("cmd.exe", "/c", "robocopy",
                        from.toString(), to.toString(), "/E", "/MOVE", "/R:1", "/W:1")
                        .redirectErrorStream(true).start();
                int code = p.waitFor();
                String msg = code >= 0 && code < 8
                        ? "迁移完成，重启启动器后生效"
                        : "迁移失败（robocopy 退出码 " + code + "）";
                com.mclauncher.AuditLog.write("migrate", "gameDir " + from + " -> " + to
                        + " code=" + code);
                javafx.application.Platform.runLater(() -> Toast.show(
                        getScene() == null ? null : getScene().getRoot(), msg));
            } catch (Exception ex) {
                com.mclauncher.AuditLog.write("migrate", "failed: " + ex);
                javafx.application.Platform.runLater(() -> Toast.show(
                        getScene() == null ? null : getScene().getRoot(),
                        "迁移失败：" + ex.getMessage()));
            }
        }, "game-dir-migrate");
        t.setDaemon(true);
        t.start();
    }

    private Node backupDirRow() {
        Label path = new Label(config.getBackupDir().isBlank()
                ? "默认：游戏目录/backups" : config.getBackupDir());
        path.getStyleClass().add("hmcl-row-desc");
        path.setMaxWidth(360);
        path.setTooltip(new javafx.scene.control.Tooltip(path.getText()));
        Button pick = new Button();
        javafx.scene.shape.SVGPath folder = new javafx.scene.shape.SVGPath();
        folder.setContent("M 2.8 6.2 C 2.8 5.4 3.4 4.8 4.2 4.8 H 8 L 9.8 6.8 H 15.8 "
                + "C 16.6 6.8 17.2 7.4 17.2 8.2 V 14.2 C 17.2 15 16.6 15.6 15.8 15.6 H 4.2 "
                + "C 3.4 15.6 2.8 15 2.8 14.2 Z");
        folder.getStyleClass().add("tool-copy-glyph");
        pick.setGraphic(folder);
        pick.setTooltip(new javafx.scene.control.Tooltip("选择备份目录"));
        pick.getStyleClass().add("tool-copy");
        pick.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        pick.setOnAction(e -> {
            var chooser = new javafx.stage.DirectoryChooser();
            chooser.setTitle("选择备份目录");
            if (!config.getBackupDir().isBlank()) {
                chooser.setInitialDirectory(new java.io.File(config.getBackupDir()));
            }
            var dir = chooser.showDialog(getScene() == null ? null : getScene().getWindow());
            if (dir == null) {
                return;
            }
            config.setBackupDir(dir.getAbsolutePath());
            configManager.save(config);
            com.mclauncher.version.InstanceBackup.setRoot(dir.toPath());
            path.setText(dir.getAbsolutePath());
            path.setTooltip(new javafx.scene.control.Tooltip(dir.getAbsolutePath()));
        });
        Button reset = new Button("恢复默认");
        reset.getStyleClass().add("history-clear");
        reset.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        reset.setOnAction(e -> {
            config.setBackupDir("");
            configManager.save(config);
            com.mclauncher.version.InstanceBackup.setRoot(null);
            path.setText("默认：游戏目录/backups");
            path.setTooltip(null);
        });
        HBox actions = new HBox(8, reset, pick);
        actions.setAlignment(Pos.CENTER_RIGHT);
        VBox control = new VBox(6, path, actions);
        control.setAlignment(Pos.CENTER_RIGHT);
        control.setMinWidth(220);
        return row("备份目录", "存档与实例备份的存放位置", control);
    }

    private Node mirrorTestRow(Node mirrorBox) {
        Button test = new Button("测速");
        test.getStyleClass().add("history-clear");
        Label result = new Label();
        result.getStyleClass().add("hint");
        test.setOnAction(e -> {
            result.setText("测试中…");
            Thread t = new Thread(() -> {
                String[] names = {"ghproxy.net", "gh-proxy.com", "mirror.ghproxy.com"};
                String[] hosts = {"https://ghproxy.net/https://github.com",
                        "https://gh-proxy.com/https://github.com",
                        "https://mirror.ghproxy.com/https://github.com"};
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < hosts.length; i++) {
                    long start = System.currentTimeMillis();
                    try {
                        var client = java.net.http.HttpClient.newBuilder()
                                .connectTimeout(java.time.Duration.ofSeconds(5)).build();
                        var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(hosts[i]))
                                .method("HEAD", java.net.http.HttpRequest.BodyPublishers.noBody())
                                .timeout(java.time.Duration.ofSeconds(5)).build();
                        client.send(req, java.net.http.HttpResponse.BodyHandlers.discarding());
                        sb.append(names[i]).append(" ").append(System.currentTimeMillis() - start)
                                .append("ms  ");
                    } catch (Exception ex) {
                        sb.append(names[i]).append(" 超时  ");
                    }
                }
                String text = sb.toString().trim();
                javafx.application.Platform.runLater(() -> result.setText(text));
            }, "mirror-test");
            t.setDaemon(true);
            t.start();
        });
        HBox box = new HBox(8, mirrorBox, test, result);
        box.setAlignment(Pos.CENTER_RIGHT);
        return box;
    }

    private Node javaRow() {
        javaValueButton = new Button(javaLabel());
        javaValueButton.getStyleClass().add("hmcl-choice");
        javaChevron = new javafx.scene.shape.SVGPath();
        javaChevron.setContent("M 4 7 L 9 12 L 14 7");
        javaChevron.getStyleClass().add("hmcl-chevron");
        javaValueButton.setGraphic(javaChevron);
        javaValueButton.setGraphicTextGap(6);
        javaValueButton.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        javaValueButton.setOnAction(e -> toggleJavaList());

        javaListBox.getStyleClass().add("hmcl-java-list");
        javaListBox.setVisible(false);
        javaListBox.setManaged(false);
        buildJavaListItems();

        Button javaManager = new Button("管理 Java…");
        javaManagerBtn = javaManager;
        javaManager.getStyleClass().add("history-clear");
        javaManager.setOnAction(e -> JavaManagerDialog.show(
                getScene() == null ? null : getScene().getWindow(), config, configManager));
        Button javaDownload = new Button("下载 Java…");
        javaDownloadBtn = javaDownload;
        javaDownload.getStyleClass().add("history-clear");
        javaDownload.setOnAction(e -> JavaSetup.prompt(
                getScene() == null ? null : getScene().getWindow(), config, configManager,
                path -> {
                    loadJavasAsync();
                    javaValueButton.setText(javaLabel());
                }));
        HBox head = (HBox) row("游戏 Java", "选择游戏使用的 Java 运行时", javaValueButton);
        VBox.setMargin(javaListBox, new Insets(6, 0, 0, 0));

        VBox wrapper = new VBox(0, head, javaListBox);
        loadJavasAsync();
        return wrapper;
    }

    private Node javaActionsRow(Button download, Button manager) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox row = new HBox(10, download, manager, gap);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("hmcl-java-actions");
        return row;
    }

    private void toggleJavaList() {
        javaListOpen = !javaListOpen;
        if (javaListOpen) {
            buildJavaListItems();
            loadJavasAsync();
        }
        animatePanel(javaListBox, javaListOpen);
        flipChevron(javaChevron, javaListOpen);
    }

    /** 构建/刷新就地展开的 Java 列表 */
    private void buildJavaListItems() {
        javaListBox.getChildren().clear();
        // 操作行在列表重建后仍保留
        if (javaDownloadBtn == null) {
            javaDownloadBtn = new Button("下载 Java…");
            javaDownloadBtn.getStyleClass().add("history-clear");
            javaDownloadBtn.setOnAction(e -> JavaSetup.prompt(
                    getScene() == null ? null : getScene().getWindow(), config, configManager,
                    path2 -> {
                        loadJavasAsync();
                        javaValueButton.setText(javaLabel());
                    }));
            javaManagerBtn = new Button("管理 Java…");
            javaManagerBtn.getStyleClass().add("history-clear");
            javaManagerBtn.setOnAction(e -> JavaManagerDialog.show(
                    getScene() == null ? null : getScene().getWindow(), config, configManager));
        }
        String current = config.getGameJavaPath();
        javaListBox.getChildren().add(javaOption("自动选择合适的 Java", "",
                current == null || current.isBlank(), () -> applyJava(""), false));
        javaListBox.getChildren().add(javaOption("指定 Java 版本", "",
                current != null && !current.isBlank(), this::loadJavasAsync, false));
        if (detectedJavas == null) {
            javaListBox.getChildren().add(javaOption("正在检测已安装的 Java…", "", false, null, true));
        } else if (detectedJavas.isEmpty()) {
            javaListBox.getChildren().add(javaOption("没有检测到 Java（可能只有 32 位，或未安装）",
                    "", false, null, true));
            javaListBox.getChildren().add(javaOption("点下面「自定义」手动选 java.exe",
                    "", false, null, true));
        } else {
            for (var info : detectedJavas) {
                String label = info.majorVersion() + (info.is64Bit() ? " (64 位)" : "");
                javaListBox.getChildren().add(javaOption(label, info.path(),
                        info.path().equalsIgnoreCase(current), () -> applyJava(info.path()), false));
            }
        }
        javaListBox.getChildren().add(javaOption("自定义", "", false, this::pickJava, false));        javaDownloadBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        javaManagerBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        javaListBox.getChildren().add(javaActionsRow(javaDownloadBtn, javaManagerBtn));

    }

    /** 列表行：圆点 + 名称 + 右侧路径；自定义行右侧显示选择按钮 */
    private Node javaOption(String label, String path, boolean selected,
                            Runnable action, boolean disabled) {
        javafx.scene.shape.Circle dot = new javafx.scene.shape.Circle(6);
        dot.getStyleClass().add("java-option-dot");
        Label name = new Label(label);
        name.getStyleClass().add("java-option-name");
        Label pathLabel = new Label(path == null ? "" : path);
        pathLabel.getStyleClass().add("java-option-path");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10, dot, name, spacer, pathLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("java-option");
        if (selected) {
            row.getStyleClass().add("selected");
        }
        if (disabled) {
            row.setOpacity(0.6);
            return row;
        }
        if ("自定义".equals(label)) {
            javafx.scene.control.Button pick = new javafx.scene.control.Button();
            javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
            icon.setContent("M 3 5.5 L 8 4 L 9.5 5.6 L 16.4 5.6 L 16.4 15 L 3 15 Z");
            icon.getStyleClass().add("row-icon-glyph");
            pick.setGraphic(icon);
            pick.getStyleClass().add("row-icon-btn");
            pick.setOnAction(e -> action.run());
            row.getChildren().add(pick);
        }
        row.setOnMouseClicked(e -> action.run());
        return row;
    }

    private String javaLabel() {
        String path = config.getGameJavaPath();
        if (path == null || path.isBlank()) {
            return "自动";
        }
        if (detectedJavas != null) {
            for (var info : detectedJavas) {
                if (info.path().equalsIgnoreCase(path)) {
                    return info.majorVersion() + (info.is64Bit() ? " (64 位)" : "");
                }
            }
        }
        return "已指定";
    }

    private void chooseJavaManually() {
        var chooser = new javafx.stage.FileChooser();
        chooser.setTitle("选择 java.exe");
        chooser.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("java.exe", "java.exe"));
        var file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        applyJava(file.getAbsolutePath());
    }

    private void loadJavasAsync() {
        if (detectingJavas || detectedJavas != null) {
            return;
        }
        detectingJavas = true;
        Thread worker = new Thread(() -> {
            java.util.List<com.mclauncher.core.JavaDetector.JavaInfo> list;
            try {
                list = com.mclauncher.core.JavaDetector.detectAll();
            } catch (Exception e) {
                list = java.util.List.of();
            }
            final java.util.List<com.mclauncher.core.JavaDetector.JavaInfo> result = list;
            javafx.application.Platform.runLater(() -> {
                detectedJavas = result;
                detectingJavas = false;
                if (javaValueButton != null) {
                    javaValueButton.setText(javaLabel());
                }
                buildJavaListItems();
            });
        }, "java-detect");
        worker.setDaemon(true);
        worker.start();
    }

    private void applyJava(String path) {
        save(c -> c.setGameJavaPath(path));
        if (javaValueButton != null) {
            javaValueButton.setText(javaLabel());
        }
        buildJavaListItems();
    }

    /** 游戏内存：下拉按钮 + 就地展开（自动 / 手动滑块 + 内存占用条） */
    private final VBox memoryListBox = new VBox(0);
    private Button memoryValueButton;
    private Label memInfoRight;

    private javafx.scene.shape.SVGPath memoryChevron;
    private boolean memoryListOpen;

    private Node memoryRow() {
        memoryValueButton = new Button(memoryLabel());
        memoryValueButton.getStyleClass().add("hmcl-choice");
        memoryChevron = new javafx.scene.shape.SVGPath();
        memoryChevron.setContent("M 4 7 L 9 12 L 14 7");
        memoryChevron.getStyleClass().add("hmcl-chevron");
        memoryValueButton.setGraphic(memoryChevron);
        memoryValueButton.setGraphicTextGap(6);
        memoryValueButton.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        memoryValueButton.setOnAction(e -> toggleMemoryList());

        memoryListBox.getStyleClass().add("hmcl-java-list");
        memoryListBox.setVisible(false);
        memoryListBox.setManaged(false);
        buildMemoryList();

        HBox head = (HBox) row("游戏内存", "自动按系统内存分配，或手动指定上限", memoryValueButton);
        VBox.setMargin(memoryListBox, new Insets(6, 0, 0, 0));
        return new VBox(0, head, memoryListBox);
    }

    private String memoryLabel() {
        return "manual".equals(config.getMemoryMode()) ? "手动选择内存" : "自动分配内存";
    }

    private void toggleMemoryList() {
        memoryListOpen = !memoryListOpen;
        if (memoryListOpen) {
            buildMemoryList();
        }
        animatePanel(memoryListBox, memoryListOpen);
        flipChevron(memoryChevron, memoryListOpen);
    }

    private void buildMemoryList() {
        memoryListBox.getChildren().clear();
        boolean manual = "manual".equals(config.getMemoryMode());

        // 自动
        memoryListBox.getChildren().add(memoryOption("自动分配内存", !manual, () -> {
            save(c -> c.setMemoryMode("auto"));
            memoryValueButton.setText(memoryLabel());
            buildMemoryList();
        }));

        // 手动
        HBox manualRow = memoryOptionRow("手动选择内存", manual);
        javafx.scene.control.Slider slider = new javafx.scene.control.Slider(1024, maxMemoryMb(), config.getMaxMemory());
        slider.setPrefWidth(220);
        slider.getStyleClass().add("hmcl-slider");
        javafx.scene.control.TextField field = new javafx.scene.control.TextField(
                String.valueOf(config.getMaxMemory()));
        field.getStyleClass().add("dialog-field");
        field.setPrefWidth(70);
        Label unit = new Label("MiB");
        unit.getStyleClass().add("hmcl-value");

        slider.valueProperty().addListener((o, a, b) -> {
            int mb = (int) (Math.round(b.doubleValue() / 128.0) * 128);
            field.setText(String.valueOf(mb));
            save(c -> {
                c.setMemoryMode("manual");
                c.setMaxMemory(mb);
            });
            if (memInfoRight != null) {
                memInfoRight.setText(String.format("游戏分配 %.1f GiB", mb / 1024.0));
            }

            if (memoryValueButton != null) {
                memoryValueButton.setText(memoryLabel());
            }
        });
        field.focusedProperty().addListener((o, a, focused) -> {
            if (focused) {
                return;
            }
            try {
                int mb = Math.max(1024, Integer.parseInt(field.getText().trim()));
                slider.setValue(mb);
                save(c -> {
                    c.setMemoryMode("manual");
                    c.setMaxMemory(mb);
                });
            } catch (NumberFormatException ignored) {
                field.setText(String.valueOf(config.getMaxMemory()));
            }
        });

        manualRow.getChildren().addAll(slider, field, unit);
        manualRow.setOnMouseClicked(e -> {
            save(c -> c.setMemoryMode("manual"));
            memoryValueButton.setText(memoryLabel());
            buildMemoryList();
        });
        memoryListBox.getChildren().add(manualRow);

        // 仅保留文字信息，不显示进度条
        memoryListBox.getChildren().add(memoryInfoRow());
    }

    private HBox memoryOption(String label, boolean selected, Runnable action) {
        HBox row = memoryOptionRow(label, selected);
        row.setOnMouseClicked(e -> action.run());
        return row;
    }

    private HBox memoryOptionRow(String label, boolean selected) {
        javafx.scene.shape.Circle dot = new javafx.scene.shape.Circle(6);
        dot.getStyleClass().add("java-option-dot");
        Label name = new Label(label);
        name.getStyleClass().add("java-option-name");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10, dot, name, spacer);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("java-option");
        if (selected) {
            row.getStyleClass().add("selected");
        }
        return row;
    }

    private Node memoryInfoRow() {
        double totalGb = 0;
        double usedGb = 0;
        try {
            var os = (com.sun.management.OperatingSystemMXBean)
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            long total = os.getTotalMemorySize();
            totalGb = total / 1073741824.0;
            usedGb = (total - os.getFreeMemorySize()) / 1073741824.0;
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        Label left = new Label(String.format("已使用 %.1f GiB / 总内存 %.1f GiB", usedGb, totalGb));
        left.getStyleClass().add("hmcl-row-desc");
        Label right;
        if ("manual".equals(config.getMemoryMode())) {
            right = new Label(String.format("游戏分配 %.1f GiB", config.getMaxMemory() / 1024.0));
        } else {
            right = new Label("游戏内存：自动分配");
        }
        right.getStyleClass().add("hmcl-row-desc");
        memInfoRight = right;
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(8, left, spacer, right);
        row.setPadding(new Insets(4, 10, 6, 10));
        return row;
    }

    private int maxMemoryMb() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean)
                    java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            return (int) Math.max(2048, os.getTotalMemorySize() / (1024 * 1024));
        } catch (Exception e) {
            return 16384;
        }
    }

    /** 展开时箭头翻身：向下 0° → 向上 180° */
    private void flipChevron(javafx.scene.Node chevron, boolean open) {
        if (chevron == null) {
            return;
        }
        javafx.animation.RotateTransition rotate =
                new javafx.animation.RotateTransition(
                        javafx.util.Duration.millis(200), chevron);
        rotate.setToAngle(open ? 180 : 0);
        rotate.setInterpolator(javafx.animation.Interpolator.SPLINE(0.22, 0.72, 0.18, 1));
        rotate.play();
    }

    /** 回弹曲线：先冲过目标再回落，制造惯性感 */
    private static final javafx.animation.Interpolator BACK_OUT =
            new javafx.animation.Interpolator() {
                @Override
                protected double curve(double t) {
                    double c1 = 1.35;
                    double c3 = c1 + 1;
                    return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
                }
            };

    private static final javafx.animation.Interpolator SOFT_OUT =
            new javafx.animation.Interpolator() {
                @Override
                protected double curve(double t) {
                    return 1 - Math.pow(1 - t, 3);
                }
            };

    /** 面板展开/收起：高度带过冲回弹、子项错峰淡入、模糊收敛 */
    private void animatePanel(VBox box, boolean open) {
        if (box.getProperties().get("anim") instanceof javafx.animation.Timeline old) {
            old.stop();
        }
        box.getProperties().remove("anim");

        if (open) {
            box.setVisible(true);
            box.setManaged(true);
            box.applyCss();
            box.autosize();
            double target = box.prefHeight(box.getWidth() <= 0 ? 360 : box.getWidth());
            if (target <= 0) {
                target = Math.max(120, box.getHeight());
            }
            javafx.scene.effect.GaussianBlur blur = new javafx.scene.effect.GaussianBlur(7);
            box.setEffect(blur);
            box.setOpacity(0);
            box.setScaleY(0.96);
            box.setMaxHeight(0);

            javafx.beans.property.DoubleProperty h =
                    new javafx.beans.property.SimpleDoubleProperty(0);
            javafx.beans.property.DoubleProperty op =
                    new javafx.beans.property.SimpleDoubleProperty(0);
            javafx.beans.property.DoubleProperty sc =
                    new javafx.beans.property.SimpleDoubleProperty(0.96);
            h.addListener((o, a, b) -> box.setMaxHeight(b.doubleValue()));
            op.addListener((o, a, b) -> box.setOpacity(b.doubleValue()));
            sc.addListener((o, a, b) -> box.setScaleY(b.doubleValue()));

            javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(180),
                            new javafx.animation.KeyValue(op, 1, SOFT_OUT),
                            new javafx.animation.KeyValue(blur.radiusProperty(), 2, SOFT_OUT)),
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(420),
                            new javafx.animation.KeyValue(h, target, BACK_OUT),
                            new javafx.animation.KeyValue(sc, 1, BACK_OUT)),
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(360),
                            new javafx.animation.KeyValue(blur.radiusProperty(), 0, SOFT_OUT)));
            timeline.setOnFinished(e -> {
                box.setEffect(null);
                box.setMaxHeight(Region.USE_PREF_SIZE);
                box.setOpacity(1);
                box.setScaleY(1);
            });
            box.getProperties().put("anim", timeline);
            timeline.play();

            // 子项错峰淡入：越靠下越晚一点，跟着高度的展开"落"下来
            int i = 0;
            for (javafx.scene.Node child : box.getChildren()) {
                child.setOpacity(0);
                javafx.animation.Timeline t = new javafx.animation.Timeline(
                        new javafx.animation.KeyFrame(javafx.util.Duration.millis(140 + i * 22),
                                new javafx.animation.KeyValue(child.opacityProperty(), 1, SOFT_OUT)));
                t.play();
                i++;
            }
        } else {
            javafx.scene.effect.GaussianBlur blur = new javafx.scene.effect.GaussianBlur(0);
            box.setEffect(blur);
            javafx.beans.property.DoubleProperty op =
                    new javafx.beans.property.SimpleDoubleProperty(1);
            javafx.beans.property.DoubleProperty h =
                    new javafx.beans.property.SimpleDoubleProperty(box.getHeight());
            op.addListener((o, a, b) -> box.setOpacity(b.doubleValue()));
            h.addListener((o, a, b) -> box.setMaxHeight(b.doubleValue()));
            javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                    new javafx.animation.KeyFrame(javafx.util.Duration.millis(170),
                            new javafx.animation.KeyValue(op, 0, SOFT_OUT),
                            new javafx.animation.KeyValue(h, 0, SOFT_OUT),
                            new javafx.animation.KeyValue(blur.radiusProperty(), 5, SOFT_OUT)));
            timeline.setOnFinished(e -> {
                box.setEffect(null);
                box.setVisible(false);
                box.setManaged(false);
                box.setOpacity(1);
                box.setMaxHeight(Region.USE_PREF_SIZE);
                for (javafx.scene.Node child : box.getChildren()) {
                    child.setOpacity(1);
                }
            });
            box.getProperties().put("anim", timeline);
            timeline.play();
        }
    }

    /** 数字字段：解析失败时忽略 */
    private void saveInt(String text, java.util.function.IntFunction<Consumer<LauncherConfig>> factory) {
        try {
            int value = Integer.parseInt(text.trim());
            save(factory.apply(value));
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 预设：下拉按钮 + 就地展开 9 个可自定义的预设 */
    private final VBox presetListBox = new VBox(0);
    private Button presetValueButton;
    private javafx.scene.shape.SVGPath presetChevron;
    private boolean presetOpen;

    private Node presetRow() {
        presetValueButton = new Button(config.getPresetName());
        presetValueButton.getStyleClass().add("hmcl-choice");
        presetChevron = new javafx.scene.shape.SVGPath();
        presetChevron.setContent("M 4 7 L 9 12 L 14 7");
        presetChevron.getStyleClass().add("hmcl-chevron");
        presetValueButton.setGraphic(presetChevron);
        presetValueButton.setGraphicTextGap(6);
        presetValueButton.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        presetValueButton.setOnAction(e -> togglePresetList());

        presetListBox.getStyleClass().add("hmcl-java-list");
        presetListBox.setVisible(false);
        presetListBox.setManaged(false);
        buildPresetItems();

        HBox head = (HBox) row("当前预设", "共 9 个预设，点击可切换，铅笔可改名", presetValueButton);
        VBox.setMargin(presetListBox, new Insets(6, 0, 0, 0));
        return new VBox(0, head, presetListBox);
    }

    private void togglePresetList() {
        presetOpen = !presetOpen;
        if (presetOpen) {
            buildPresetItems();
        }
        animatePanel(presetListBox, presetOpen);
        // 箭头翻转：向下 → 向上
        javafx.animation.RotateTransition rotate =
                new javafx.animation.RotateTransition(
                        javafx.util.Duration.millis(200), presetChevron);
        rotate.setToAngle(presetOpen ? 180 : 0);
        rotate.setInterpolator(javafx.animation.Interpolator.SPLINE(0.22, 0.72, 0.18, 1));
        rotate.play();
    }

    private void buildPresetItems() {
        presetListBox.getChildren().clear();
        java.util.List<String> names = config.presetNameList();
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            String name = names.get(i);
            boolean selected = name.equals(config.getPresetName());
            javafx.scene.shape.Circle dot = new javafx.scene.shape.Circle(6);
            dot.getStyleClass().add("java-option-dot");
            Label label = new Label(name);
            label.getStyleClass().add("java-option-name");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            javafx.scene.control.Button edit = new javafx.scene.control.Button();
            javafx.scene.shape.SVGPath pencil = new javafx.scene.shape.SVGPath();
            pencil.setContent("M 4 16 L 4 12 L 12 4 L 16 8 L 8 16 Z");
            pencil.getStyleClass().add("row-icon-glyph");
            edit.setGraphic(pencil);
            edit.getStyleClass().add("row-icon-btn");
            edit.setOnAction(e -> renamePreset(index));

            HBox row = new HBox(10, dot, label, spacer, edit);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("java-option");
            if (selected) {
                row.getStyleClass().add("selected");
            }
            row.setOnMouseClicked(e -> {
                save(c -> c.setPresetName(config.presetNameList().get(index)));
                presetValueButton.setText(config.getPresetName());
                buildPresetItems();
            });
            presetListBox.getChildren().add(row);
        }
    }

    /** 小弹窗改名：写回 9 个预设列表 */
    private void renamePreset(int index) {
        javafx.scene.control.TextInputDialog dialog =
                new javafx.scene.control.TextInputDialog(
                        config.presetNameList().get(index));
        dialog.setTitle("重命名预设");
        dialog.setHeaderText(null);
        dialog.setContentText("预设名称：");
        dialog.initOwner(getScene() == null ? null : getScene().getWindow());
        dialog.showAndWait().ifPresent(value -> {
            String name = value == null ? "" : value.trim();
            if (name.isEmpty()) {
                return;
            }
            java.util.List<String> names = config.presetNameList();
            String old = names.get(index);
            names.set(index, name);
            save(c -> {
                c.setPresetNameList(names);
                if (old.equals(c.getPresetName())) {
                    c.setPresetName(name);
                }
            });
            presetValueButton.setText(config.getPresetName());
            buildPresetItems();
        });
    }

    /** 启动器更新：当前版本 + 立即检查 */
    private Node updateRow() {
        Label version = new Label("当前版本 " + com.mclauncher.AppInfo.VERSION);
        version.getStyleClass().add("hmcl-value");
        Button check = new Button("检查更新");
        check.getStyleClass().add("detail-action");
        check.setOnAction(e -> {
            String url = config.getUpdateUrl();
            if (url == null || url.isBlank()) {
                version.setText("未配置更新地址（updateUrl）");
                return;
            }
            check.setDisable(true);
            version.setText("正在检查…");
            new Thread(() -> {
                try {
                    var info = com.mclauncher.update.Updater.check(url, config.getUpdateChannel());
                    javafx.application.Platform.runLater(() -> {
                        check.setDisable(false);
                        if (info == null) {
                            version.setText("已是最新版本（"
                                    + com.mclauncher.AppInfo.VERSION + "）");
                            return;
                        }
                        version.setText("发现新版本 " + info.version());
                        ConfirmDialog.show(this, "发现新版本 " + info.version(),
                                (info.notes().isBlank() ? "是否下载并安装？" : info.notes()
                                        + "\n\n是否下载并安装？"),
                                "下载并安装", false, () -> downloadUpdate(info, version));
                    });
                } catch (Exception ex) {
                    javafx.application.Platform.runLater(() -> {
                        check.setDisable(false);
                        version.setText("检查失败：" + ex.getMessage());
                    });
                }
            }, "update-check").start();
        });
        HBox box = new HBox(10, version, check);
        box.setAlignment(Pos.CENTER_RIGHT);

        String[][] mirrorPresets = {
                {"不使用镜像", ""},
                {"ghproxy.net", "https://ghproxy.net/{url}"},
                {"gh-proxy.com", "https://gh-proxy.com/{url}"},
                {"mirror.ghproxy.com", "https://mirror.ghproxy.com/{url}"}};
        String current = config.getUpdateMirror() == null ? "" : config.getUpdateMirror().trim();
        String currentLabel = "自定义…";
        for (String[] p : mirrorPresets) {
            if (p[1].equals(current)) {
                currentLabel = p[0];
                break;
            }
        }
        javafx.scene.control.ComboBox<String> mirrorChoice = new javafx.scene.control.ComboBox<>();
        for (String[] p : mirrorPresets) {
            mirrorChoice.getItems().add(p[0]);
        }
        mirrorChoice.getItems().add("自定义…");
        mirrorChoice.setValue(current.isEmpty() ? "不使用镜像" : currentLabel);
        mirrorChoice.setPrefWidth(170);
        mirrorChoice.getStyleClass().add("hmcl-choice-combo");

        javafx.scene.control.TextField mirrorCustom = new javafx.scene.control.TextField(current);
        mirrorCustom.setPromptText("https://镜像域名/{url}");
        mirrorCustom.getStyleClass().add("dialog-field");
        mirrorCustom.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.HBox customRow = new javafx.scene.layout.HBox(mirrorCustom);
        javafx.scene.layout.HBox.setHgrow(mirrorCustom, Priority.ALWAYS);
        customRow.setPadding(new Insets(4, 0, 0, 0));
        boolean custom = "自定义…".equals(currentLabel);
        customRow.setVisible(custom);
        customRow.setManaged(custom);

        mirrorChoice.valueProperty().addListener((o, a, sel) -> {
            if (sel == null) {
                return;
            }
            if ("自定义…".equals(sel)) {
                customRow.setVisible(true);
                customRow.setManaged(true);
                mirrorCustom.requestFocus();
                return;
            }
            String value = "";
            for (String[] p : mirrorPresets) {
                if (p[0].equals(sel)) {
                    value = p[1];
                    break;
                }
            }
            final String chosen = value;
            save(c -> c.setUpdateMirror(chosen));
            com.mclauncher.update.Updater.setMirrorBase(chosen);
            customRow.setVisible(false);
            customRow.setManaged(false);
        });
        Runnable commitCustom = () -> {
            if (!"自定义…".equals(mirrorChoice.getValue())) {
                return;
            }
            String v = mirrorCustom.getText() == null ? "" : mirrorCustom.getText().trim();
            save(c -> c.setUpdateMirror(v));
            com.mclauncher.update.Updater.setMirrorBase(v);
        };
        mirrorCustom.setOnAction(e -> commitCustom.run());
        mirrorCustom.focusedProperty().addListener((o, a, focused) -> {
            if (!focused) {
                commitCustom.run();
            }
        });

        HBox mirrorBox = new HBox(10, mirrorChoice);
        mirrorBox.setAlignment(Pos.CENTER_RIGHT);
        VBox mirrorRow = new VBox(0,
                row("更新镜像", "GitHub 下载失败时自动切换（可选）", mirrorTestRow(mirrorBox)),
                customRow);
        return new VBox(0, row("启动器更新", "检查是否有新版本可用", box), mirrorRow);
    }

    /** 下载更新 → 标记待应用 → 询问重启 */
    private void downloadUpdate(com.mclauncher.update.Updater.UpdateInfo info, Label version) {
        version.setText("正在下载 " + info.version() + "…");
        com.mclauncher.download.DownloadCenter.start("启动器更新 " + info.version(),
                "准备下载…", task -> {
                    try {
                        var jar = com.mclauncher.update.Updater.download(info,
                                p -> task.progressProperty().set(p));
                        com.mclauncher.update.Updater.markPending(jar, info);
                        com.mclauncher.update.Updater.applyPending();
                        com.mclauncher.Restart.preferJar(
                                com.mclauncher.update.Updater.getLastApplied());
                        javafx.application.Platform.runLater(() -> {
                            version.setText("已下载 " + info.version() + "，重启生效");
                            ConfirmDialog.show(this, "更新已就绪",
                                    "新版本 " + info.version()
                                            + " 已下载完成，重启启动器后生效。",
                                    "立即重启", false, () -> {
                                        // 给旧 jar 的静默清理留时间，避免重启后仍加载旧版本
                                        new Thread(() -> {
                                            try {
                                                Thread.sleep(7000);
                                            } catch (InterruptedException ignored) {
                                            }
                                            javafx.application.Platform.runLater(
                                                    com.mclauncher.Restart::restart);
                                        }, "update-restart").start();
                                    });
                        });
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                });
    }

    /** 下载源 / 缓存 / 线程 / 代理 */
    /** 长路径取"盘符 + 末两级"，避免中间省略号破坏可读性 */
    private static String shortPath(java.nio.file.Path path) {
        String full = path.toString();
        if (full.length() <= 46) {
            return full;
        }
        String drive = path.getRoot() == null ? "" : path.getRoot().toString();
        java.nio.file.Path name = path.getFileName();
        java.nio.file.Path parent = path.getParent() == null ? null : path.getParent().getFileName();
        StringBuilder sb = new StringBuilder(drive);
        if (!drive.endsWith(java.io.File.separator)) {
            sb.append(java.io.File.separator);
        }
        sb.append("…");
        if (parent != null) {
            sb.append(java.io.File.separator).append(parent);
        }
        if (name != null) {
            sb.append(java.io.File.separator).append(name);
        }
        return sb.toString();
    }

    /** 更改数据存放位置：复制到新目录 → 写指针 → 提示重启 */
    private void changeDataLocation() {
        javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
        chooser.setTitle("选择数据存放位置");
        java.io.File dir = chooser.showDialog(getScene() == null ? null : getScene().getWindow());
        if (dir == null) {
            return;
        }
        java.nio.file.Path target = dir.toPath().resolve(com.mclauncher.AppHome.DIR_NAME);
        ConfirmDialog.show(getScene() == null ? null : getScene().getRoot(),
                "更改数据存放位置", "将把现有数据复制到：" + System.lineSeparator() + target + System.lineSeparator() + System.lineSeparator() + "复制完成后需要重启启动器。", "开始复制", false, () -> {
                    Thread worker = new Thread(() -> {
                        try {
                            copyTree(com.mclauncher.AppHome.home(), target);
                            java.nio.file.Files.writeString(
                                    com.mclauncher.AppHome.launcherDir().resolve("acl-home.path"),
                                    target.toAbsolutePath().toString());
                            javafx.application.Platform.runLater(() -> ConfirmDialog.info(null,
                                    "已完成", "数据已复制到：" + System.lineSeparator() + target + System.lineSeparator() + System.lineSeparator() + "请手动重启启动器，新位置随后生效。"));
                        } catch (Exception ex) {
                            javafx.application.Platform.runLater(() -> ConfirmDialog.info(null,
                                    "复制失败", String.valueOf(ex.getMessage())));
                        }
                    }, "data-move");
                    worker.setDaemon(true);
                    worker.start();
                });
    }

    private static void copyTree(java.nio.file.Path from, java.nio.file.Path to)
            throws java.io.IOException {
        java.nio.file.Files.createDirectories(to);
        try (var walk = java.nio.file.Files.walk(from)) {
            for (java.nio.file.Path p : walk.toList()) {
                java.nio.file.Path dest = to.resolve(from.relativize(p).toString());
                if (java.nio.file.Files.isDirectory(p)) {
                    java.nio.file.Files.createDirectories(dest);
                } else {
                    java.nio.file.Files.createDirectories(dest.getParent());
                    java.nio.file.Files.copy(p, dest,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private Node downloadSection() {
        VBox sourceCard = card("下载源",
                choice("版本列表来源", "获取游戏版本清单的来源",
                        List.of("自动选择下载源", "Mojang 官方", "BMCLAPI 镜像"),
                        switch (config.getVersionListSource()) {
                            case "mojang" -> "Mojang 官方";
                            case "bmclapi" -> "BMCLAPI 镜像";
                            default -> "自动选择下载源";
                        },
                        v -> save(c -> c.setVersionListSource(switch (v) {
                            case "Mojang 官方" -> "mojang";
                            case "BMCLAPI 镜像" -> "bmclapi";
                            default -> "auto";
                        }))),
                choice("下载源", "jar / 库 / 资源文件的下载来源",
                        List.of("自动选择下载源", "Mojang 官方", "BMCLAPI 镜像"),
                        "bmclapi".equals(config.getMirror()) ? "BMCLAPI 镜像"
                                : ("mojang".equals(config.getMirror()) ? "Mojang 官方" : "自动选择下载源"),
                        v -> save(c -> c.setMirror(switch (v) {
                            case "Mojang 官方" -> "mojang";
                            case "BMCLAPI 镜像" -> "bmclapi";
                            default -> "auto";
                        }))),
                choice("附加内容默认下载源", "模组 / 整合包搜索时的默认来源",
                        List.of("Modrinth", "CurseForge"),
                        "curseforge".equals(config.getDefaultResourceSource())
                                ? "CurseForge" : "Modrinth",
                        v -> save(c -> c.setDefaultResourceSource(
                                "CurseForge".equals(v) ? "curseforge" : "modrinth"))));

        javafx.scene.control.Button clear = new javafx.scene.control.Button("清理缓存");
        clear.getStyleClass().add("detail-action");
        clear.setTooltip(new javafx.scene.control.Tooltip(
                cacheDir().toAbsolutePath().toString()));
        clear.setOnAction(e -> clearCache());
        javafx.scene.control.Button diag = new javafx.scene.control.Button("导出诊断包");
        diag.getStyleClass().add("detail-action");
        diag.setTextOverrun(javafx.scene.control.OverrunStyle.CLIP);
        diag.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        diag.setOnAction(e -> {
            try {
                java.nio.file.Path zip = com.mclauncher.Diagnostics.export();
                new Thread(() -> {
                    try {
                        java.awt.Desktop.getDesktop().open(zip.getParent().toFile());
                    } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
                    }
                }).start();
                com.mclauncher.ui.Toast.show(this, "诊断包已导出：" + zip.getFileName());
            } catch (Exception ex) {
                com.mclauncher.ui.Toast.show(this, "导出失败：" + ex.getMessage());
            }
        });
        javafx.scene.control.Button netTest = new javafx.scene.control.Button("网络测速");
        netTest.getStyleClass().add("detail-action");
        netTest.setTextOverrun(javafx.scene.control.OverrunStyle.CLIP);
        netTest.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        javafx.scene.layout.VBox netResult = new javafx.scene.layout.VBox(4);
        netResult.setFillWidth(true);
        netTest.setOnAction(e -> {
            netTest.setDisable(true);
            netResult.getChildren().setAll(hintLabel("正在测速…"));
            new Thread(() -> {
                var results = com.mclauncher.download.NetDiagnostics.run();
                javafx.application.Platform.runLater(() -> {
                    java.util.List<javafx.scene.Node> rows = new java.util.ArrayList<>();
                    for (var r : results) {
                        javafx.scene.control.Label name = new javafx.scene.control.Label(
                                r.name());
                        name.getStyleClass().add("diag-name");
                        javafx.scene.layout.Region gap = new javafx.scene.layout.Region();
                        javafx.scene.layout.HBox.setHgrow(gap,
                                javafx.scene.layout.Priority.ALWAYS);
                        javafx.scene.control.Label value =
                                new javafx.scene.control.Label(
                                        r.ok() ? r.ms() + " ms" : "超时（" + r.error() + "）");
                        value.getStyleClass().add(r.ok() ? "diag-ok" : "diag-fail");
                        javafx.scene.layout.HBox row = new javafx.scene.layout.HBox(10,
                                name, gap, value);
                        row.setPadding(new javafx.geometry.Insets(3, 2, 3, 2));
                        rows.add(row);
                    }
                    netResult.getChildren().setAll(rows);
                    netTest.setDisable(false);
                });
            }, "net-diag").start();
        });
        javafx.scene.control.Button cleanup = new javafx.scene.control.Button("清理数据…");
        cleanup.getStyleClass().add("detail-action");
        cleanup.setOnAction(e -> CleanupDialog.show(
                getScene() == null ? null : getScene().getWindow(),
                java.nio.file.Path.of(config.getGameDir())));
        HBox cacheBox = new HBox(10, clear, cleanup);
        cacheBox.setAlignment(Pos.CENTER_RIGHT);

        HBox diagActions = new HBox(10, diag, netTest);
        diagActions.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox diagCard = card("诊断", diagActions, netResult);
        VBox cacheCard = card("下载",
                switchRow("使用 MCIM 镜像",
                        "通过 mod.mcimirror.top 加速 Modrinth / CurseForge 接口与图标",
                        config.isUseApiMirror(),
                        v -> save(c -> c.setUseApiMirror(v))),
                row("文件下载缓存文件夹", cacheDir().toAbsolutePath().toString(), cacheBox),
                choice("下载速度单位", "显示进度条下方的速度时使用",
                        List.of("自动（KB/s · MB/s）", "MiB/s", "Mbps"),
                        com.mclauncher.config.SpeedUnit.from(config.getSpeedUnit()).label(),
                        v -> save(c -> c.setSpeedUnit(
                                com.mclauncher.config.SpeedUnit.values()[List.of(
                                                "自动（KB/s · MB/s）", "MiB/s", "Mbps").indexOf(v)]
                                        .key()))),
                choice("文件下载源", "官方 CDN 与镜像的优先顺序（镜像有时更快、有时更慢）",
                        List.of("官方 CDN 优先", "MCIM 镜像优先"),
                        "mirror".equals(config.getDownloadSource())
                                ? "MCIM 镜像优先" : "官方 CDN 优先",
                        v -> {
                            String mode = "MCIM 镜像优先".equals(v) ? "mirror" : "official";
                            save(c -> c.setDownloadSource(mode));
                            com.mclauncher.download.DownloadCenter.setPreferOfficial(
                                    !"mirror".equals(mode));
                        }),
                choice("下载线程数", "并发下载数量，过高可能被限速",
                        List.of("自动选择线程数", "8", "16", "32", "48"),
                        config.getDownloadThreads() == 8 ? "8"
                                : config.getDownloadThreads() == 48 ? "48"
                                        : config.getDownloadThreads() == 32 ? "32"
                                                : config.getDownloadThreads() == 16 ? "16"
                                                        : "自动选择线程数",
                        v -> {
                            int threads = switch (v) {
                                case "8" -> 8;
                                case "16" -> 16;
                                case "32" -> 32;
                                case "48" -> 48;
                                default -> 48;
                            };
                            save(c -> c.setDownloadThreads(threads));
                            com.mclauncher.download.DownloadCenter.setDownloadThreads(threads);
                        }));

        VBox proxyCard = card("代理",
                choice("代理模式", "游戏外的网络请求走哪个代理",
                        List.of("使用系统代理", "不使用代理", "HTTP", "SOCKS"),
                        switch (config.getProxyMode()) {
                            case "none" -> "不使用代理";
                            case "http" -> "HTTP";
                            case "socks" -> "SOCKS";
                            default -> "使用系统代理";
                        },
                        v -> save(c -> c.setProxyMode(switch (v) {
                            case "不使用代理" -> "none";
                            case "HTTP" -> "http";
                            case "SOCKS" -> "socks";
                            default -> "system";
                        }))),
                fieldRow("主机", null, config.getProxyHost(), "127.0.0.1",
                        v -> save(c -> c.setProxyHost(v.trim()))),
                fieldRow("端口", null, String.valueOf(config.getProxyPort()), "7890",
                        v -> saveInt(v, n -> c -> c.setProxyPort(n))),
                switchRow("身份验证", "代理需要账号密码时开启",
                        config.isProxyAuth(), v -> save(c -> c.setProxyAuth(v))),
                fieldRow("账号", null, config.getProxyUser(), "",
                        v -> save(c -> c.setProxyUser(v.trim()))),
                fieldRow("密码", null, config.getProxyPass(), "",
                        v -> save(c -> c.setProxyPass(v.trim()))));

        VBox cfCard = buildCurseForgeCard();
        VBox netCard = buildNetworkCard();
        return scroll(new VBox(12, sourceCard, cacheCard, proxyCard, cfCard, netCard, diagCard));
    }

    private java.nio.file.Path cacheDir() {
        return com.mclauncher.CachePaths.root();
    }

    private void clearCache() {
        try (var walk = java.nio.file.Files.walk(cacheDir())) {
            for (var path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                if (!path.equals(cacheDir())) {
                    java.nio.file.Files.deleteIfExists(path);
                }
            }
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    /** 卡片 + 右上角「?」：点击弹出朴素解释 */
    private VBox cardWithHelp(String title, String helpTitle, String helpBody, Node... rows) {
        VBox card = card(title, rows);
        javafx.scene.control.Button help = new javafx.scene.control.Button();
        help.getStyleClass().add("help-trigger");
        javafx.scene.shape.SVGPath ring = new javafx.scene.shape.SVGPath();
        ring.setContent("M 10 2.6 A 7.4 7.4 0 1 0 10 17.4 A 7.4 7.4 0 1 0 10 2.6 Z");
        ring.getStyleClass().add("help-trigger-icon");
        javafx.scene.text.Text mark = new javafx.scene.text.Text("?");
        mark.getStyleClass().add("help-trigger-mark");
        javafx.scene.layout.StackPane graphic = new javafx.scene.layout.StackPane(ring, mark);
        graphic.setPrefSize(20, 20);
        graphic.setMinSize(20, 20);
        graphic.setMaxSize(20, 20);
        help.setGraphic(graphic);
        help.setTooltip(new javafx.scene.control.Tooltip("这三项是什么"));
        help.setOnAction(e -> showHelp(helpTitle, helpBody));
        HBox header = (HBox) card.getChildren().get(0);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        header.getChildren().addAll(spacer, help);
        return card;
    }

    /** 说明弹窗：三段式排版，每段都是「标题 + 一句话」 */
    private void showHelp(String title, String body) {
        javafx.stage.Stage stage = new javafx.stage.Stage();
        stage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        stage.initStyle(javafx.stage.StageStyle.TRANSPARENT);
        if (getScene() != null) {
            stage.initOwner(getScene().getWindow());
        }

        VBox items = new VBox(0);
        String[][] sections = {
                {"添加默认的 Java 虚拟机参数",
                        "替你加几条常用基础参数（限制内存池、不滥用回收）。关掉就完全交给 Java 默认值。"},
                {"自动添加 Java 虚拟机优化参数",
                        "让内存回收更平稳，卡顿少一点。关掉也不出错，只是没那么顺。"},
                {"检查 Java 虚拟机与游戏的兼容性",
                        "版本不匹配就先拦下来告诉你原因，避免启动后神秘闪退。"}
        };
        for (int i = 0; i < sections.length; i++) {
            Label name = new Label(sections[i][0]);
            name.getStyleClass().add("help-item-title");
            Label desc = new Label(sections[i][1]);
            desc.getStyleClass().add("help-item-desc");
            desc.setWrapText(true);
            desc.setMaxWidth(348);
            VBox item = new VBox(4, name, desc);
            item.getStyleClass().add("help-item");
            items.getChildren().add(item);
        }

        Label foot = new Label("默认三项全开最省心；出问题先关前两项排查。");
        foot.getStyleClass().add("help-foot");
        foot.setWrapText(true);
        foot.setMaxWidth(348);

        javafx.scene.control.Button ok = new javafx.scene.control.Button("知道了");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> stage.close());
        HBox footer = new HBox(ok);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(10, items, foot, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(420);
        card.setMaxWidth(420);

        javafx.scene.layout.StackPane root = new javafx.scene.layout.StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
        scene.getStylesheets().add(
                HmclSettingsPage.class.getResource("/styles/theme.css").toExternalForm());
        // 独立 Scene 必须注入主题调色板，否则 -mc-* 解析不到会退回蓝灰默认色
        try {
            String palette = com.mclauncher.ui.ThemeManager.palette(
                    javafx.scene.paint.Color.web(config.getAccentHex()));
            root.setStyle(palette);
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
        stage.setScene(scene);
        PopupFx.showAndWait(stage, root);
    }

    /** 日志与诊断：单块面板 + 分隔线，紧凑排布 */
    private Node logsSection() {
        javafx.scene.control.Label status = new javafx.scene.control.Label();
        status.getStyleClass().add("hmcl-row-desc");
        status.setWrapText(true);
        status.setManaged(false);
        status.setVisible(false);

        javafx.scene.control.ComboBox<String> levelBox =
                new javafx.scene.control.ComboBox<>();
        levelBox.getItems().addAll("INFO", "DEBUG", "TRACE", "WARN", "ERROR");
        levelBox.setValue(config.getLogLevel());
        levelBox.getStyleClass().add("hmcl-choice");
        levelBox.setPrefWidth(132);
        levelBox.setMaxWidth(132);
        levelBox.valueProperty().addListener((o, a, b) -> {
            if (b == null) {
                return;
            }
            save(c -> c.setLogLevel(b));
            com.mclauncher.AuditLog.setLevel(b);
            status.setManaged(true);
            status.setVisible(true);
            status.setText("日志等级已切换为 " + b);
        });

        javafx.scene.control.Label levelTitle = blockTitle("日志等级");
        javafx.scene.control.Label levelDesc = blockDesc(
                "默认使用 INFO。DEBUG 与 TRACE 记录更详细，日志文件也更大。");
        javafx.scene.layout.VBox levelText = new javafx.scene.layout.VBox(2,
                levelTitle, levelDesc);
        javafx.scene.layout.HBox.setHgrow(levelText, Priority.ALWAYS);
        javafx.scene.layout.HBox levelRow =
                new javafx.scene.layout.HBox(16, levelText, levelBox);
        levelRow.setAlignment(Pos.CENTER_LEFT);
        levelRow.setPadding(new Insets(10, 16, 10, 16));

        javafx.scene.control.Label policyTitle = blockTitle("自动保留策略");
        javafx.scene.control.Label policyDesc = blockDesc(
                "30 分钟内保留全部等级；之后丢弃 TRACE，2 小时后丢弃 DEBUG；"
                        + "WARN 与 ERROR 保留 3 天。");
        javafx.scene.layout.VBox policyText = new javafx.scene.layout.VBox(2,
                policyTitle, policyDesc);
        javafx.scene.layout.HBox.setHgrow(policyText, Priority.ALWAYS);
        javafx.scene.control.Button clean = new javafx.scene.control.Button("立即清理");
        clean.getStyleClass().add("logs-link");
        clean.setOnAction(e -> {
            com.mclauncher.AuditLog.cleanupOld();
            status.setManaged(true);
            status.setVisible(true);
            status.setText("已按保留策略清理过期日志");
        });
        javafx.scene.layout.HBox policyRow =
                new javafx.scene.layout.HBox(16, policyText, clean);
        policyRow.setAlignment(Pos.CENTER_LEFT);
        policyRow.setPadding(new Insets(10, 16, 10, 16));

        javafx.scene.control.Label exportTitle = blockTitle("导出与诊断");
        javafx.scene.control.Label exportDesc = blockDesc(
                "把日志、环境摘要、实例日志与崩溃分析打包成 zip。");
        javafx.scene.control.Button export = new javafx.scene.control.Button("导出日志…");
        export.getStyleClass().add("logs-primary");
        export.setGraphic(LucideIcons.node(LucideIcons.DOWNLOAD, 15));
        export.setGraphicTextGap(6);
        export.setMinHeight(30);
        export.setOnAction(e -> exportLogs(status));
        javafx.scene.control.Button open = new javafx.scene.control.Button("打开日志文件夹");
        open.getStyleClass().add("logs-secondary");
        open.setGraphic(LucideIcons.node(LucideIcons.FOLDER, 15));
        open.setGraphicTextGap(6);
        open.setMinHeight(30);
        open.setOnAction(e -> openLogsFolder(status));
        javafx.scene.layout.HBox exportActions =
                new javafx.scene.layout.HBox(8, export, open);
        exportActions.setAlignment(Pos.CENTER_LEFT);
        javafx.scene.layout.VBox exportBlock = new javafx.scene.layout.VBox(6,
                exportTitle, exportDesc, exportActions, status);
        exportBlock.setPadding(new Insets(10, 16, 12, 16));

        javafx.scene.layout.VBox panel = card("日志与诊断",
                levelRow, separator(), policyRow, separator(), exportBlock);
        javafx.scene.layout.VBox main = new javafx.scene.layout.VBox(panel);
        return main;
    }

    private javafx.scene.control.Label blockTitle(String text) {
        javafx.scene.control.Label label = new javafx.scene.control.Label(text);
        label.getStyleClass().add("logs-block-title");
        return label;
    }

    private javafx.scene.control.Label blockDesc(String text) {
        javafx.scene.control.Label label = new javafx.scene.control.Label(text);
        label.getStyleClass().add("hmcl-row-desc");
        label.setWrapText(true);
        return label;
    }

    private javafx.scene.layout.Region separator() {
        javafx.scene.layout.Region line = new javafx.scene.layout.Region();
        line.getStyleClass().add("logs-sep");
        line.setMinHeight(1);
        line.setPrefHeight(1);
        line.setMaxHeight(1);
        line.setMaxWidth(Double.MAX_VALUE);
        return line;
    }

    private void exportLogs(javafx.scene.control.Label status) {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("导出日志");
        chooser.setInitialFileName("ACL-logs-"
                + java.time.LocalDateTime.now().format(
                        java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                + ".zip");
        chooser.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("ZIP 压缩包", "*.zip"));
        java.io.File file = chooser.showSaveDialog(
                getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        try {
            com.mclauncher.AuditLog.exportBundle(file.toPath(),
                    java.nio.file.Path.of(config.getGameDir()));
            status.setText("已导出：" + file.getAbsolutePath());
        } catch (Exception ex) {
            status.setText("导出失败：" + ex.getMessage());
        }
    }

    private void openLogsFolder(javafx.scene.control.Label status) {
        try {
            java.nio.file.Path dir = com.mclauncher.AuditLog.dir();
            java.nio.file.Files.createDirectories(dir);
            java.awt.Desktop.getDesktop().open(dir.toFile());
        } catch (Exception ex) {
            status.setText("无法打开日志目录：" + ex.getMessage());
        }
    }

    private void applyGpuPreference(boolean enabled, javafx.scene.control.Label status) {
        String java = config.getJavaPath();
        if (java == null || java.isBlank()) {
            com.mclauncher.core.JavaDetector.JavaInfo best =
                    com.mclauncher.core.JavaDetector.recommend();
            if (best != null) {
                java = best.path();
            }
        }
        if (java == null || java.isBlank()) {
            status.setText("还没有可用的 Java，启动游戏时会自动写入显卡偏好");
            return;
        }
        com.mclauncher.core.GpuPreference.apply(java, enabled);
        status.setText(enabled ? "已写入高性能显卡偏好（java.exe / javaw.exe）"
                : "已恢复默认显卡策略");
    }

    private VBox card(String title, Node... rows) {
        Label head = new Label(title);
        head.getStyleClass().add("hmcl-card-title");
        HBox headRow = new HBox(head);
        headRow.setAlignment(Pos.CENTER_LEFT);
        headRow.setPadding(new Insets(16, 18, 12, 18));
        headRow.getStyleClass().add("hmcl-card-head");

        VBox body = new VBox();
        body.getChildren().addAll(rows);
        VBox card = new VBox(0, headRow, body);
        card.getStyleClass().addAll("panel-card", "rail-card", "hmcl-card");
        return card;
    }

    private Node switchRow(String title, String desc, boolean value, Consumer<Boolean> onChange) {
        ToggleSwitch toggle = new ToggleSwitch(value);
        toggle.setOnToggle(() -> onChange.accept(toggle.isSelected()));
        return row(title, desc, toggle);
    }

    private Node choice(String title, String desc, List<String> options, String value,
                        Consumer<String> onChange) {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().addAll(options);
        box.setValue(value);
        box.getStyleClass().add("hmcl-choice");
        box.setMinWidth(160);
        box.valueProperty().addListener((o, a, b) -> {
            if (b != null) {
                onChange.accept(b);
            }
        });
        return row(title, desc, box);
    }

    private Node fieldRow(String title, String desc, String value, String prompt,
                          Consumer<String> onChange) {
        TextField field = new TextField(value == null ? "" : value);
        field.setPromptText(prompt);
        field.getStyleClass().add("dialog-field");
        field.setPrefWidth(300);
        field.focusedProperty().addListener((o, a, focused) -> {
            if (!focused) {
                onChange.accept(field.getText());
            }
        });
        return row(title, desc, field);
    }

    /** 带图标按钮的行（用于"打开文件夹"这类动作） */
    private Node iconActionRow(String title, String desc, String svg, Runnable action) {
        javafx.scene.control.Button button = new javafx.scene.control.Button();
        button.getStyleClass().add("row-icon-btn");
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent(svg);
        icon.getStyleClass().add("row-icon-glyph");
        button.setGraphic(icon);
        button.setOnAction(e -> action.run());
        button.setTooltip(new javafx.scene.control.Tooltip("打开"));
        return row(title, desc, button);
    }

    private Node textOnlyRow(String title, String desc, String value) {
        Label label = new Label(value);
        label.getStyleClass().add("hmcl-value");
        return row(title, desc, label);
    }

    private Node actionRow(String title, String desc, String text, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("detail-action");
        button.setOnAction(e -> action.run());
        return row(title, desc, button);
    }

    private Node row(String title, String desc, Node control) {
        Label name = new Label(title);
        name.getStyleClass().add("hmcl-row-title");
        VBox text = new VBox(2, name);
        if (desc != null && !desc.isBlank()) {
            Label sub = new Label(desc);
            sub.getStyleClass().add("hmcl-row-desc");
            sub.setWrapText(true);
            text.getChildren().add(sub);
        }
        text.setMaxWidth(420);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox controlBox = new HBox(control);
        controlBox.setAlignment(Pos.CENTER_RIGHT);
        controlBox.setMinWidth(220);
        controlBox.setPrefWidth(220);
        controlBox.setMaxWidth(220);
        HBox row = new HBox(16, text, spacer, controlBox);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("hmcl-row");
        row.setPadding(new Insets(11, 16, 11, 16));
        return row;
    }

    private ScrollPane scroll(Node node) {
        VBox holder = new VBox(node);
        holder.setAlignment(Pos.TOP_CENTER);
        holder.setPadding(new Insets(4, 0, 24, 0));
        if (node instanceof VBox box) {
            box.setMaxWidth(700);
            box.setPrefWidth(700);
        }
        ScrollPane scroll = new ScrollPane(holder);
        scroll.setFitToWidth(true);
        // 始终预留滚动条宽度：展开面板时高度变化不会再让内容横向“缩一下”
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.ALWAYS);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: transparent; -fx-background-insets: 0;"
                + " -fx-padding: 0; -fx-focus-color: transparent;");
        scroll.setPannable(false);
        scroll.getStyleClass().addAll("inst-scroll", "hmcl-scroll");
        SmoothScroll.install(scroll);
        return scroll;
    }

    private void save(Consumer<LauncherConfig> change) {
        change.accept(config);
        configManager.save(config);
    }

    /** 导出日志：把 logs 目录打包到 .exports */
    private void exportLogs() {
        try {
            java.nio.file.Path gameDir = java.nio.file.Path.of(config.getGameDir()).toAbsolutePath();
            java.nio.file.Path logs = gameDir.resolve("logs");
            if (!java.nio.file.Files.isDirectory(logs)) {
                return;
            }
            String stamp = java.time.format.DateTimeFormatter
                    .ofPattern("yyyyMMdd-HHmmss").format(java.time.LocalDateTime.now());
            java.nio.file.Path out = gameDir.resolve(".exports")
                    .resolve("launcher-logs-" + stamp + ".zip");
            java.nio.file.Files.createDirectories(out.getParent());
            try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(out))) {
                try (var stream = java.nio.file.Files.walk(logs)) {
                    for (java.nio.file.Path f : stream.filter(java.nio.file.Files::isRegularFile).toList()) {
                        zip.putNextEntry(new java.util.zip.ZipEntry(
                                logs.relativize(f).toString().replace(java.io.File.separatorChar, '/')));
                        java.nio.file.Files.copy(f, zip);
                        zip.closeEntry();
                    }
                }
            }
            java.awt.Desktop.getDesktop().open(out.getParent().toFile());
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    private void openLog() {
        // 直接打开日志目录：日志窗口在启动页/下载页已有入口
        try {
            java.nio.file.Path logs = java.nio.file.Path.of(config.getGameDir())
                    .toAbsolutePath().resolve("logs");
            java.nio.file.Files.createDirectories(logs);
            java.awt.Desktop.getDesktop().open(logs.toFile());
        } catch (Exception ignored) {   // 图标/尺寸/可选数据，失败不影响主流程
        }
    }

    private void pickJava() {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("选择 java.exe（也可以直接选 JDK 文件夹里的 bin）");
        java.io.File file = chooser.showOpenDialog(
                getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        java.nio.file.Path exe = file.toPath();
        // 允许选中 jdk 目录或 bin 目录，自动补 java.exe
        if (java.nio.file.Files.isDirectory(exe)) {
            java.nio.file.Path direct = exe.resolve("java.exe");
            exe = java.nio.file.Files.isRegularFile(direct) ? direct : exe.resolve("bin").resolve("java.exe");
        }
        final String chosen = exe.toAbsolutePath().toString();
        var info = com.mclauncher.core.JavaDetector.verify(chosen);
        if (info == null) {
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.WARNING,
                    "这个文件不能作为游戏 Java：\n" + exe
                            + "\n\n请选择 JDK/JRE 的 bin\\java.exe，或 64 位 Java 21 / 25。",
                    javafx.scene.control.ButtonType.OK);
            alert.initOwner(getScene() == null ? null : getScene().getWindow());
            alert.setHeaderText("无法识别该 Java");
            alert.showAndWait();
            return;
        }
        save(c -> c.setGameJavaPath(chosen));
        javaValueButton.setText(javaLabel());
        Toast.show(this, "已选择 Java " + info.majorVersion() + "：" + chosen);
        select(2);
    }
}
