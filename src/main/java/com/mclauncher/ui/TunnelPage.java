package com.mclauncher.ui;

import com.mclauncher.config.ConfigManager;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.download.SakuraFrpApi;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * 联机页：内置樱花内网穿透（SakuraFrp）隧道管理。
 * 保存密钥后折叠输入区；支持编辑隧道、启动/停止 frpc、实时日志。
 */
public class TunnelPage extends javafx.scene.layout.StackPane {

    private static final String FRPC_BASE = "https://nya.globalslb.net/natfrp/client/frpc";

    private final LauncherConfig config;
    private final ConfigManager configManager;
    private final VBox list = new VBox(8);
    private final TextField tokenField = new TextField();
    private final StringBuilder logBuffer = new StringBuilder();
    private TunnelLogDialog logDialog;
    private final Label statusLabel = new Label();
    private final VBox content = new VBox();

    private HBox tokenRow;
    private HBox tabButtons;
    private TerracottaPanel tcPanel;
    private Button addTunnelFab;
    private HBox collapsedBar;
    private VBox authCard;
    private Label statusChip;

    private Process frpc;
    private SakuraFrpApi.Tunnel runningTunnel;
    private final java.util.Map<Integer, String> nodeHosts = new java.util.HashMap<>();
    private Path frpcDir;

    public TunnelPage(LauncherConfig config, ConfigManager configManager) {
        this.config = config;
        this.configManager = configManager;
        getStyleClass().add("page");
        content.setPadding(new Insets(24, 28, 20, 28));
        content.setSpacing(14);

        Label title = new Label("联机");
        title.getStyleClass().add("page-title");

        tokenField.setText(config.getSakuraToken() == null ? "" : config.getSakuraToken());
        tokenField.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.layout.StackPane tokenBox = FloatField.wrap(tokenField, "访问密钥",
                tokenField.getText() != null && !tokenField.getText().isBlank());
        HBox.setHgrow(tokenBox, Priority.ALWAYS);

        statusChip = new Label("未配置");
        statusChip.getStyleClass().addAll("tunnel-chip", "tunnel-chip-off");

        Label cardTitle = new Label("樱花隧道");
        cardTitle.getStyleClass().add("tunnel-auth-title");

        Region headSpacer = new Region();
        HBox.setHgrow(headSpacer, Priority.ALWAYS);
        HBox head = new HBox(10, cardTitle, statusChip, headSpacer,
                tunnelLink("访问密钥在哪？", "https://www.natfrp.com/user/"));
        head.setAlignment(Pos.CENTER_LEFT);

        Button save = new Button("保存");
        save.getStyleClass().add("btn-primary");
        save.setMinWidth(72);
        save.setOnAction(e -> {
            config.setSakuraToken(tokenField.getText().trim());
            configManager.save(config);
            statusLabel.setText("访问密钥已保存");
            applyCollapsed();
            reload();
        });

        Button refresh = actionButton("刷新隧道",
                "M 13 4 A 5.2 5.2 0 1 0 14.6 9.4 M 13 4 L 9.2 4 M 13 4 L 13 7.8",
                this::reload);

        Button editToken = actionButton("修改密钥",
                "M 4 13 L 4 10.5 L 11 3.5 L 13.5 6 L 6.5 13 Z M 9.5 5 L 12 7.5",
                null);
        editToken.setOnAction(e -> {
            config.setSakuraToken("");
            configManager.save(config);
            tokenField.setText("");
            applyCollapsed();
        });

        Button logButton = actionButton("日志",
                "M 4 3.5 L 13 3.5 M 4 7.5 L 13 7.5 M 4 11.5 L 10 11.5",
                this::openLogDialog);

        HBox keyRow = new HBox(10, tokenBox, save);
        keyRow.setAlignment(Pos.CENTER_LEFT);
        keyRow.getStyleClass().add("tunnel-key-row");

        collapsedBar = new HBox(8, editToken, refresh, logButton);
        collapsedBar.setAlignment(Pos.CENTER_LEFT);

        tokenRow = new HBox(8, refresh, logButton);
        tokenRow.setAlignment(Pos.CENTER_LEFT);

        statusLabel.getStyleClass().add("tunnel-auth-hint");

        VBox card = new VBox(8, head, keyRow, tokenRow, collapsedBar);
        card.getStyleClass().addAll("panel-card", "tunnel-auth");

        // 兼容原有折叠逻辑：tokenRow 承载未保存状态的按钮，collapsedBar 为已保存状态
        VBox authCard = card;
        this.authCard = authCard;

        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        SmoothScroll.install(scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);


        // ---- 顶部导航：樱花内网穿透 / 陶瓦联机 ----
        VBox sakuraPanel = new VBox(14, authCard, scroll);
        VBox terracottaPanel = buildTerracottaPanel();
        javafx.scene.layout.StackPane panelHost =
                new javafx.scene.layout.StackPane(sakuraPanel, terracottaPanel);
        panelHost.setAlignment(Pos.TOP_LEFT);
        VBox.setVgrow(panelHost, Priority.ALWAYS);
        terracottaPanel.setVisible(false);
        terracottaPanel.setManaged(false);

        HBox tabs = new HBox(6);
        tabs.getStyleClass().add("tunnel-tabs");
        this.tabButtons = tabs;
        String[] tabNames = {"樱花内网穿透", "陶瓦联机"};
        javafx.scene.Node[] panels = {sakuraPanel, terracottaPanel};
        for (int i = 0; i < tabNames.length; i++) {
            final int index = i;
            Button tab = new Button(tabNames[i]);
            tab.getStyleClass().add("tunnel-tab");
            tab.setOnAction(e -> {
                for (javafx.scene.Node child : tabs.getChildren()) {
                    child.getStyleClass().remove("selected");
                }
                tab.getStyleClass().add("selected");
                for (int k = 0; k < panels.length; k++) {
                    boolean active = k == index;
                    panels[k].setVisible(active);
                    panels[k].setManaged(active);
                }
                // 切换页签：选中胶囊轻微回弹 + 内容淡入上移
                com.mclauncher.ui.Motion.fadeInUp(panels[index]);
                // 右下角"新建隧道"只属于樱花页
                if (addTunnelFab != null) {
                    boolean sakura = index == 0;
                    addTunnelFab.setVisible(sakura);
                    addTunnelFab.setManaged(sakura);
                }
                if (!com.mclauncher.ui.CardAnimator.isReducedMotion()) {
                    tab.setScaleX(0.96);
                    tab.setScaleY(0.96);
                    new javafx.animation.Timeline(
                            new javafx.animation.KeyFrame(javafx.util.Duration.millis(120),
                                    new javafx.animation.KeyValue(tab.scaleXProperty(), 1.02,
                                            com.mclauncher.ui.Motion.EASE_OUT),
                                    new javafx.animation.KeyValue(tab.scaleYProperty(), 1.02,
                                            com.mclauncher.ui.Motion.EASE_OUT)),
                            new javafx.animation.KeyFrame(javafx.util.Duration.millis(240),
                                    new javafx.animation.KeyValue(tab.scaleXProperty(), 1),
                                    new javafx.animation.KeyValue(tab.scaleYProperty(), 1,
                                            com.mclauncher.ui.Motion.EASE_OUT))).play();
                }
            });
            if (i == 0) {
                tab.getStyleClass().add("selected");
            }
            tabs.getChildren().add(tab);
        }
        content.getChildren().addAll(title, tabs, panelHost);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        Button addTunnel = new Button();
        this.addTunnelFab = addTunnel;
        addTunnel.getStyleClass().add("tunnel-fab");
        javafx.scene.shape.SVGPath plus = new javafx.scene.shape.SVGPath();
        plus.setContent("M 12 5 L 12 19 M 5 12 L 19 12");
        plus.getStyleClass().add("tunnel-fab-icon");
        addTunnel.setGraphic(plus);
        addTunnel.setTooltip(new javafx.scene.control.Tooltip("新建隧道"));
        addTunnel.setOnAction(e -> openCreateDialog());
        javafx.scene.layout.StackPane.setAlignment(addTunnel,
                javafx.geometry.Pos.BOTTOM_RIGHT);
        javafx.scene.layout.StackPane.setMargin(addTunnel, new Insets(0, 26, 24, 0));

        getChildren().addAll(content, addTunnel);
        applyCollapsed();
        Platform.runLater(this::reload);
    }


    /** 陶瓦联机：与 HMCL 相同的开源方案（Terracotta） */
    private VBox buildTerracottaPanel() {
        tcPanel = new TerracottaPanel(config);
        return new VBox(0, tcPanel);
    }

    /** 切到指定联机页签（0 樱花 / 1 陶瓦） */
    public void selectTab(int index) {
        if (tabButtons != null && index >= 0 && index < tabButtons.getChildren().size()) {
            ((Button) tabButtons.getChildren().get(index)).fire();
        }
        // 账号可能刚被切换：刷新成员卡片里的本机名字
        if (tcPanel != null) {
            tcPanel.refreshMembers();
        }
    }

    /** 供自检：展示陶瓦房客页 */
    public void selftestTerracottaGuest() {
        selectTab(1);
        javafx.application.Platform.runLater(() -> {
            if (tcPanel != null) {
                tcPanel.demoGuest();
            }
        });
    }

    /** 供自检：切换页签并触发展示（host / guest / 其它=仅切换） */
    public void selftestTerracotta(String mode) {
        selectTab(1);
        if ("host".equals(mode)) {
            javafx.application.Platform.runLater(() -> {
                if (tcPanel != null) {
                    tcPanel.demoHost();
                }
            });
        } else if ("guest".equals(mode)) {
            selftestTerracottaGuest();
        }
    }

    /** 供自检：展示陶瓦房主页 */
    public void selftestTerracottaHost() {
        selectTab(1);
        javafx.application.Platform.runLater(() -> {
            if (tcPanel != null) {
                tcPanel.demoHost();
            }
        });
    }

    private void openBrowser(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            }
        } catch (Exception ignored) {
        }
    }

    /** 卡片内的"安静"动作按钮：图标 + 文字，无描边，hover 只在底色上变化 */
    private static Button actionButton(String text, String svg, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("tunnel-action");
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent(svg);
        icon.getStyleClass().add("tunnel-action-icon");
        icon.setFill(javafx.scene.paint.Color.TRANSPARENT);
        icon.setStroke(javafx.scene.paint.Color.web("#9A948A"));
        icon.setStrokeWidth(1.3);
        icon.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        button.setGraphic(icon);
        button.setGraphicTextGap(6);
        if (action != null) {
            button.setOnAction(e -> action.run());
        }
        return button;
    }

    /** 卡片内的外链（复用外链图标样式） */
    private static HBox tunnelLink(String text, String url) {
        javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        icon.setContent("M 4 2.5 L 2.5 2.5 L 2.5 13.5 L 13.5 13.5 L 13.5 12 "
                + "M 8 2.5 L 13.5 2.5 L 13.5 8 M 13.5 2.5 L 7.5 8.5");
        icon.setFill(javafx.scene.paint.Color.TRANSPARENT);
        icon.setStroke(javafx.scene.paint.Color.web("#9A948A"));
        icon.setStrokeWidth(1.2);
        icon.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        icon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        Label label = new Label(text);
        label.getStyleClass().add("ext-link-text");
        HBox box = new HBox(5, icon, label);
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("ext-link");
        box.setOnMouseClicked(e -> {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ignored) {
            }
        });
        box.setOnMouseEntered(e -> {
            icon.setStroke(javafx.scene.paint.Color.web(ThemeManager.accentHex()));
            label.getStyleClass().add("accent-text");
        });
        box.setOnMouseExited(e -> {
            icon.setStroke(javafx.scene.paint.Color.web("#9A948A"));
            label.setStyle("");
        });
        return box;
    }

    /** 新建隧道：先拉节点列表（只需允许创建的节点），再弹出创建窗 */
    private void openCreateDialog() {
        String token = config.getSakuraToken();
        if (token == null || token.isBlank()) {
            appendLog("[樱花] 先保存访问密钥\n");
            return;
        }
        appendLog("[樱花] 正在读取节点…\n");
        Thread worker = new Thread(() -> {
            try {
                var nodes = SakuraFrpApi.listNodes(token);
                Platform.runLater(() -> TunnelCreateDialog.show(
                        getScene() == null ? null : getScene().getWindow(),
                        config, nodes, message -> {
                            appendLog("[樱花] " + message + "\n");
                            reload();
                        }));
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Platform.runLater(() -> appendLog("[樱花] 读取节点失败：" + message + "\n"));
            }
        }, "tunnel-nodes");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐张自上而下弹出入场 */
    public void animateListIn() {
        CardAnimator.playStaggered(new java.util.ArrayList<>(list.getChildren()));
    }

    /** 写日志：首次输出时展开日志区 */
    private void appendLog(String text) {
        logBuffer.append(text);
        if (logDialog != null) {
            logDialog.append(text);
        }
    }

    /** 打开日志窗：显示当前运行隧道的穿透地址 + 历史输出 */
    private void openLogDialog() {
        String address = runningTunnel == null ? "" : resolveAddress(runningTunnel);
        logDialog = new TunnelLogDialog(getScene() == null ? null : getScene().getWindow(),
                address, logBuffer.toString());
        logDialog.show();
    }

    /** 穿透地址：节点 host + 远程端口（拿不到 host 时退化为端口） */
    private String resolveAddress(SakuraFrpApi.Tunnel tunnel) {
        String host = nodeHosts.get(tunnel.node());
        if (host != null && !host.isBlank() && tunnel.remote() != null
                && !tunnel.remote().isBlank()) {
            return host + ":" + tunnel.remote();
        }
        return tunnel.displayAddress();
    }

    /** 配置过密钥：隐藏输入框，只显示状态与「修改密钥」 */
    private void applyCollapsed() {
        boolean collapsed = config.getSakuraToken() != null && !config.getSakuraToken().isBlank();
        tokenRow.setVisible(!collapsed);
        tokenRow.setManaged(!collapsed);
        collapsedBar.setVisible(collapsed);
        collapsedBar.setManaged(collapsed);
        if (statusChip != null) {
            statusChip.setText(collapsed ? "已配置" : "未配置");
            statusChip.getStyleClass().setAll("tunnel-chip",
                    collapsed ? "tunnel-chip-on" : "tunnel-chip-off");
        }
    }

    /** 拉取隧道列表 */
    private void reload() {
        String token = config.getSakuraToken();
        if (token == null || token.isBlank()) {
            list.getChildren().clear();
            return;
        }
        statusLabel.setText("正在读取隧道…");
        Thread worker = new Thread(() -> {
            try {
                try {
                    for (SakuraFrpApi.Node node : SakuraFrpApi.listNodes(token)) {
                        nodeHosts.put(node.id(), node.name());
                    }
                } catch (Exception ignored) {
                }
                List<SakuraFrpApi.Tunnel> tunnels = SakuraFrpApi.listTunnels(token);
                Platform.runLater(() -> {
                    list.getChildren().clear();
                    if (tunnels.isEmpty()) {
                        list.getChildren().add(hint("该账号下还没有隧道，请先在 natfrp.com 创建"));
                    } else {
                        for (SakuraFrpApi.Tunnel tunnel : tunnels) {
                            list.getChildren().add(buildRow(tunnel));
                        }
                    }
                    String text = "共 " + tunnels.size() + " 条隧道";
                    statusLabel.setText(text);
                });
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Platform.runLater(() -> {
                    list.getChildren().setAll(hint("读取失败：" + message));
                    statusLabel.setText("");
                });
            }
        }, "sakura-tunnels");
        worker.setDaemon(true);
        worker.start();
    }

    private Label hint(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("hint");
        return label;
    }

    private HBox buildRow(SakuraFrpApi.Tunnel tunnel) {
        Label name = new Label(tunnel.name());
        name.getStyleClass().add("instance-name");
        Label meta = new Label(tunnel.type().toUpperCase() + " · 节点 " + tunnel.node()
                + " · 本地 " + tunnel.localIp() + ":" + tunnel.localPort());
        meta.getStyleClass().add("instance-type");
        Label remote = new Label("穿透地址：" + tunnel.displayAddress());
        remote.getStyleClass().add("hint");
        VBox info = new VBox(3, name, meta, remote);
        info.setMinWidth(0);
        HBox.setHgrow(info, Priority.ALWAYS);

        Button edit = new Button("编辑");
        edit.getStyleClass().add("btn-secondary");
        edit.setOnAction(e -> TunnelEditDialog.show(
                getScene() == null ? null : getScene().getWindow(),
                config, configManager, tunnel, message -> {
                    appendLog("[樱花] " + message + "\n");
                    reload();
                }));

        Button start = new Button("启动");
        start.getStyleClass().add("btn-primary");
        Button stop = new Button("停止");
        stop.getStyleClass().add("btn-secondary");
        stop.setDisable(true);
        start.setOnAction(e -> startTunnel(tunnel, start, stop));
        stop.setOnAction(e -> stopTunnel(start, stop));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10, info, spacer, edit, start, stop);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("instance-card");
        return row;
    }

    private void startTunnel(SakuraFrpApi.Tunnel tunnel, Button start, Button stop) {
        if (frpc != null && frpc.isAlive()) {
            appendLog("[樱花] 已有隧道在运行，请先停止\n");
            return;
        }
        start.setDisable(true);
        appendLog("[樱花] 正在准备隧道 " + tunnel.name() + "…\n");
        Thread worker = new Thread(() -> {
            try {
                String version = SakuraFrpApi.frpcVersion();
                String token = config.getSakuraToken();
                String text = SakuraFrpApi.tunnelConfig(token, tunnel.id(), version);
                Path dir = frpcDir();
                boolean toml = !text.contains("[common]");
                Path conf = dir.resolve("tunnel-" + tunnel.id() + (toml ? ".toml" : ".ini"));
                Files.writeString(conf, text, StandardCharsets.UTF_8);
                Path exe = ensureFrpc(version);
                Platform.runLater(() -> appendLog(
                        "[樱花] 配置已生成：" + conf.getFileName() + "\n"));

                ProcessBuilder builder = new ProcessBuilder(exe.toString(), "-c", conf.toString());
                builder.redirectErrorStream(true);
                builder.directory(dir.toFile());
                Process process = builder.start();
                frpc = process;
                runningTunnel = tunnel;
                Thread reader = new Thread(() -> {
                    try (BufferedReader in = new BufferedReader(
                            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = in.readLine()) != null) {
                            String content = line;
                            Platform.runLater(() -> {
                                appendLog(content + "\n");
                            });
                        }
                    } catch (Exception ignored) {
                    }
                    Platform.runLater(() -> {
                        start.setDisable(false);
                        stop.setDisable(true);
                        appendLog("[樱花] frpc 已退出\n");
                    });
                }, "frpc-log");
                reader.setDaemon(true);
                reader.start();

                Platform.runLater(() -> {
                    stop.setDisable(false);
                    appendLog("[樱花] 隧道已启动：" + tunnel.displayAddress() + "\n");
                });
            } catch (Exception ex) {
                String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                Platform.runLater(() -> {
                    start.setDisable(false);
                    appendLog("[樱花] 启动失败：" + message + "\n");
                });
            }
        }, "frpc-start");
        worker.setDaemon(true);
        worker.start();
    }

    private void stopTunnel(Button start, Button stop) {
        if (frpc != null) {
            frpc.destroy();
            frpc = null;
        }
        stop.setDisable(true);
        start.setDisable(false);
        appendLog("[樱花] 已停止隧道\n");
    }

    private Path frpcDir() throws Exception {
        if (frpcDir == null) {
            frpcDir = Path.of(System.getenv().getOrDefault("APPDATA",
                    System.getProperty("user.home")), "ACL", "frpc");
            Files.createDirectories(frpcDir);
        }
        return frpcDir;
    }

    /** 按平台下载对应 frpc 二进制（已存在则复用） */
    private Path ensureFrpc(String version) throws Exception {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        boolean mac = System.getProperty("os.name").toLowerCase().contains("mac");
        String arch = System.getProperty("os.arch").toLowerCase().contains("aarch64")
                ? "arm64" : "amd64";
        String file = windows ? "frpc_windows_" + arch + ".exe"
                : mac ? "frpc_darwin_" + arch : "frpc_linux_" + arch;
        Path target = frpcDir().resolve(file);
        if (Files.isRegularFile(target) && Files.size(target) > 1_000_000) {
            return target;
        }
        String url = FRPC_BASE + "/" + version + "/" + file;
        Platform.runLater(() -> appendLog("[樱花] 正在下载 frpc：" + url + "\n"));
        java.net.HttpURLConnection conn =
                (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(120_000);
        conn.setRequestProperty("User-Agent", "ACL/1.0");
        if (conn.getResponseCode() != 200) {
            throw new java.io.IOException("下载 frpc 失败：HTTP " + conn.getResponseCode());
        }
        Path tmp = frpcDir().resolve(file + ".part");
        try (var in = conn.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            conn.disconnect();
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        if (!windows) {
            target.toFile().setExecutable(true);
        }
        return target;
    }
}
