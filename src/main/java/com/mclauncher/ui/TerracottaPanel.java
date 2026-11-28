package com.mclauncher.ui;

import com.mclauncher.config.Account;
import com.mclauncher.config.LauncherConfig;
import com.mclauncher.net.TerracottaApi;
import com.mclauncher.net.TerracottaManager;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/** 陶瓦联机：身份选择 → 房间页（房主建房 / 房客加入）。 */
public final class TerracottaPanel extends VBox {

    private final LauncherConfig config;
    private final Label status = new Label();
    private final StackPane views = new StackPane();

    private final VBox chooser = new VBox(14);
    private final VBox hostView = new VBox(0);
    private final VBox guestView = new VBox(0);

    private final Label inviteCode = new Label("");
    private final Label roomAddress = new Label("");
    private final VBox hostMembers = new VBox(8);
    private final VBox guestMembers = new VBox(8);
    private final TextField inviteInput = new TextField();

    private VBox hostRoomBox;
    private VBox guestMembersArea;
    private Button startHostButton;
    private Button copyButton;
    private Button exitRoomButton;
    private Timeline poller;
    private String lastRoom = "";
    private java.util.List<String> cachedNodes;

    public TerracottaPanel(LauncherConfig config) {
        this.config = config;
        setSpacing(10);
        status.getStyleClass().add("tc-status");
        status.setManaged(false);
        status.setVisible(false);

        chooser.getChildren().add(identityTiles());
        hostView.getChildren().add(buildHost());
        guestView.getChildren().add(buildGuest());
        hostView.setVisible(false);
        hostView.setManaged(false);
        guestView.setVisible(false);
        guestView.setManaged(false);

        views.getChildren().addAll(chooser, hostView, guestView);
        views.setAlignment(Pos.TOP_LEFT);
        getChildren().addAll(views, status);
        setMaxWidth(Double.MAX_VALUE);
    }

    // ---------------- 身份选择 ----------------

    private HBox identityTiles() {
        VBox host = tile("房主", ICON_HOST, this::beginHost);
        VBox guest = tile("房客", ICON_GUEST, this::showGuest);
        HBox row = new HBox(12, host, guest);
        HBox.setHgrow(host, Priority.ALWAYS);
        HBox.setHgrow(guest, Priority.ALWAYS);
        return row;
    }

    /** 房主：屋顶 + 门 */
    private static final String ICON_HOST =
            "M 4 8.5 L 10 3.5 L 16 8.5 V 15.5 H 4 Z M 8.2 15.5 V 11.2 H 11.8 V 15.5";
    /** 房客：门 + 进入箭头 */
    private static final String ICON_GUEST =
            "M 9.5 3.8 H 15.5 V 16.2 H 9.5 M 3.8 10 H 11.2 M 8.2 7 L 11.2 10 L 8.2 13";

    private VBox tile(String title, String iconPath, Runnable onClick) {
        SVGPath icon = new SVGPath();
        icon.setContent(iconPath);
        icon.getStyleClass().add("tc-tile-icon");
        StackPane iconBox = new StackPane(icon);
        iconBox.getStyleClass().add("tc-tile-iconbox");
        iconBox.setMinSize(38, 38);
        iconBox.setPrefSize(38, 38);
        iconBox.setMaxSize(38, 38);

        Label text = new Label(title);
        text.getStyleClass().add("tc-tile-title");

        VBox box = new VBox(14, iconBox, text);
        box.getStyleClass().add("tc-tile");
        box.setMaxWidth(Double.MAX_VALUE);
        box.setCursor(javafx.scene.Cursor.HAND);
        box.setOnMouseClicked(e -> {
            animatePress(box);
            javafx.animation.PauseTransition wait =
                    new javafx.animation.PauseTransition(Duration.millis(110));
            wait.setOnFinished(ev -> onClick.run());
            wait.play();
        });
        return box;
    }

    // ---------------- 房主页 ----------------

    private VBox buildHost() {
        Button back = iconButton("M 9 4 L 4 9 L 9 14", "返回", this::showChooser);
        Label title = new Label("房间");
        title.getStyleClass().add("tc-heading");
        Region headSpacer = new Region();
        HBox.setHgrow(headSpacer, Priority.ALWAYS);
        exitRoomButton = new Button("退出房间");
        exitRoomButton.getStyleClass().add("tc-secondary");
        exitRoomButton.setVisible(false);
        exitRoomButton.setManaged(false);
        exitRoomButton.setOnAction(e -> leaveRoom());
        HBox head = new HBox(10, back, title, headSpacer, exitRoomButton);
        head.setAlignment(Pos.CENTER_LEFT);

        inviteCode.getStyleClass().add("tc-invite");
        copyButton = new Button();
        copyButton.getStyleClass().add("tc-copy");
        copyButton.setGraphic(copyGlyph());
        copyButton.setTooltip(new Tooltip("复制邀请码"));
        copyButton.setOnAction(e -> copyInvite());
        HBox codeRow = new HBox(10, inviteCode, copyButton);
        codeRow.setAlignment(Pos.CENTER_LEFT);

        roomAddress.getStyleClass().add("tc-subtle");
        roomAddress.setManaged(false);
        roomAddress.setVisible(false);

        startHostButton = new Button("启动联机");
        startHostButton.getStyleClass().add("tc-primary");
        startHostButton.setOnAction(e -> beginHost());

        Label memberLabel = new Label("成员");
        memberLabel.getStyleClass().add("tc-section");
        hostRoomBox = new VBox(10, codeRow, roomAddress, memberLabel, hostMembers);
        hostRoomBox.setManaged(false);
        hostRoomBox.setVisible(false);

        return new VBox(16, head, startHostButton, hostRoomBox);
    }

    private void beginHost() {
        show(hostView);
        startHostButton.setDisable(true);
        setStatus("正在准备联机服务…");
        runAsync(() -> {
            ensureService();
            TerracottaApi.reset();
            TerracottaApi.startHostScanning(currentName(), nodes());
            setStatus("正在扫描本机房间，请先在游戏里「对局域网开放」");
            startPolling();
        });
    }

    // ---------------- 房客页 ----------------

    private VBox buildGuest() {
        Button back = iconButton("M 9 4 L 4 9 L 9 14", "返回", this::showChooser);
        Label title = new Label("加入房间");
        title.getStyleClass().add("tc-heading");
        HBox head = new HBox(10, back, title);
        head.setAlignment(Pos.CENTER_LEFT);

        inviteInput.setPromptText("邀请码");
        inviteInput.getStyleClass().add("tc-field");
        HBox.setHgrow(inviteInput, Priority.ALWAYS);
        Button join = new Button("加入");
        join.getStyleClass().add("tc-primary");
        join.setOnAction(e -> joinRoom());
        HBox search = new HBox(10, inviteInput, join);
        search.setAlignment(Pos.CENTER_LEFT);

        Label memberLabel = new Label("成员");
        memberLabel.getStyleClass().add("tc-section");
        guestMembersArea = new VBox(8, memberLabel, guestMembers);
        guestMembersArea.setManaged(false);
        guestMembersArea.setVisible(false);

        return new VBox(16, head, search, guestMembersArea);
    }

    private void showGuest() {
        show(guestView);
        clearStatus();
    }

    private void joinRoom() {
        String code = inviteInput.getText() == null ? "" : inviteInput.getText().trim();
        if (code.isEmpty()) {
            setStatus("请先输入邀请码");
            return;
        }
        setStatus("正在加入房间…");
        runAsync(() -> {
            ensureService();
            TerracottaApi.joinRoom(code, currentName(), nodes());
            startPolling();
        });
    }

    // ---------------- 状态轮询 ----------------

    private void startPolling() {
        stopPolling();
        poller = new Timeline(new KeyFrame(Duration.millis(1200), e -> {
            try {
                String json = TerracottaApi.state();
                onState(TerracottaApi.stateName(json), json);
            } catch (Exception ignored) {
            }
        }));
        poller.setCycleCount(Timeline.INDEFINITE);
        poller.play();
    }

    private void stopPolling() {
        if (poller != null) {
            poller.stop();
            poller = null;
        }
    }

    private void onState(String state, String json) {
        Platform.runLater(() -> {
            switch (state) {
                case "host-scanning" -> setStatus("正在扫描本机房间，请先在游戏里「对局域网开放」");
                case "host-starting" -> setStatus("正在创建房间…");
                case "host-ok" -> {
                    String room = field(json, "room");
                    if (room != null && !room.isBlank()) {
                        lastRoom = room;
                        inviteCode.setText(room);
                    }
                    String url = field(json, "url");
                    if (url != null && !url.isBlank()) {
                        roomAddress.setText(url);
                        roomAddress.setVisible(true);
                        roomAddress.setManaged(true);
                    }
                    clearStatus();
                    startHostButton.setVisible(false);
                    startHostButton.setManaged(false);
                    if (exitRoomButton != null) {
                        exitRoomButton.setVisible(true);
                        exitRoomButton.setManaged(true);
                    }
                    hostRoomBox.setVisible(true);
                    hostRoomBox.setManaged(true);
                    members(hostMembers, json);
                }
                case "guest-connecting", "guest-starting" -> setStatus("正在连接房主…");
                case "guest-ok" -> {
                    clearStatus();
                    guestMembersArea.setVisible(true);
                    guestMembersArea.setManaged(true);
                    members(guestMembers, json);
                }
                case "waiting" -> clearStatus();
                case "exception" -> setStatus(exceptionText(json));
                default -> {
                }
            }
        });
    }

    /** exception 状态按 type 给出具体原因 */
    private static String exceptionText(String json) {
        int type = 5;
        int key = json.indexOf("type");
        if (key > 0) {
            int colon = json.indexOf(':', key);
            StringBuilder digits = new StringBuilder();
            int i = colon + 1;
            while (i < json.length() && Character.isDigit(json.charAt(i))) {
                digits.append(json.charAt(i));
                i++;
            }
            if (digits.length() > 0) {
                type = Integer.parseInt(digits.toString());
            }
        }
        return switch (type) {
            case 0 -> "无法连接房主，房间可能已关闭";
            case 1 -> "与房主的连接中断";
            case 2 -> "加入方 EasyTier 崩溃，请重试";
            case 3 -> "房主端 EasyTier 崩溃，请重新建房";
            case 4 -> "房主已退出存档";
            default -> "联机异常，请把 acl-cache/terracotta.log 反馈给开发者";
        };
    }

    private static String field(String json, String key) {
        int i = json.indexOf('"' + key + '"');
        if (i < 0) {
            return null;
        }
        int start = json.indexOf('"', json.indexOf(':', i) + 1);
        int end = json.indexOf('"', start + 1);
        return start > 0 && end > start ? json.substring(start + 1, end) : null;
    }

    // ---------------- 成员 ----------------

    private void members(VBox box, String json) {
        box.getChildren().clear();
        java.util.List<String[]> profiles = json == null
                ? java.util.List.of() : TerracottaApi.profiles(json);
        if (profiles.isEmpty()) {
            box.getChildren().add(memberRow(currentName(), "房主"));
            return;
        }
        boolean first = true;
        for (String[] profile : profiles) {
            String role = "HOST".equalsIgnoreCase(profile[1]) ? "房主" : "房客";
            String name = first ? currentName() : profile[0];
            first = false;
            box.getChildren().add(memberRow(name, role));
        }
    }

    private HBox memberRow(String name, String role) {
        Label letter = new Label(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
        letter.getStyleClass().add("tc-letter");
        StackPane avatar = new StackPane(letter);
        avatar.getStyleClass().add("tc-avatar");
        avatar.setMinSize(36, 36);
        avatar.setPrefSize(36, 36);
        avatar.setMaxSize(36, 36);
        Account account = currentAccount();
        if (account != null) {
            javafx.scene.image.ImageView head = new javafx.scene.image.ImageView();
            head.setFitWidth(36);
            head.setFitHeight(36);
            head.setPreserveRatio(true);
            head.setSmooth(false);
            javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(36, 36);
            clip.setArcWidth(10);
            clip.setArcHeight(10);
            head.setClip(clip);
            avatar.getChildren().add(head);
            com.mclauncher.auth.SkinHeadUtil.loadHeadCached(account, 36, image -> {
                if (image != null) {
                    head.setImage(image);
                    letter.setVisible(false);
                }
            });
        }
        Label n = new Label(name);
        n.getStyleClass().add("tc-name");
        Label r = new Label(role);
        r.getStyleClass().add("tc-role");
        VBox info = new VBox(1, n, r);
        HBox.setHgrow(info, Priority.ALWAYS);
        HBox row = new HBox(10, avatar, info);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("tc-member");
        return row;
    }

    // ---------------- 复制 ----------------

    private void copyInvite() {
        String code = inviteCode.getText();
        if (code == null || code.isBlank()) {
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(code);
        Clipboard.getSystemClipboard().setContent(content);
        copyButton.setGraphic(checkGlyph());
        javafx.animation.PauseTransition revert =
                new javafx.animation.PauseTransition(Duration.seconds(3));
        revert.setOnFinished(e -> copyButton.setGraphic(copyGlyph()));
        revert.play();
    }

    private SVGPath copyGlyph() {
        SVGPath path = new SVGPath();
        path.setContent("M 4 4 H 10 V 12 H 4 Z M 6.5 2 H 12.5 V 10");
        path.getStyleClass().add("tc-icon");
        return path;
    }

    private SVGPath checkGlyph() {
        SVGPath path = new SVGPath();
        path.setContent("M 3 8 L 6.5 11.5 L 13 4.5");
        path.getStyleClass().add("tc-icon-ok");
        return path;
    }

    // ---------------- 工具 ----------------

    private Button iconButton(String iconPath, String tip, Runnable action) {
        SVGPath icon = new SVGPath();
        icon.setContent(iconPath);
        icon.getStyleClass().add("tc-icon");
        Button button = new Button();
        button.setGraphic(icon);
        button.getStyleClass().add("tc-ghost");
        button.setTooltip(new Tooltip(tip));
        button.setOnAction(e -> action.run());
        return button;
    }

    private void setStatus(String text) {
        status.setText(text == null ? "" : text);
        boolean show = text != null && !text.isBlank();
        status.setVisible(show);
        status.setManaged(show);
    }

    private void clearStatus() {
        setStatus("");
    }

    private java.util.List<String> nodes() {
        if (cachedNodes == null) {
            cachedNodes = TerracottaApi.fetchPublicNodes();
            if (cachedNodes == null) {
                cachedNodes = java.util.List.of();
            }
        }
        return cachedNodes;
    }

    private void ensureService() throws Exception {
        if (TerracottaManager.panelUrl() == null) {
            TerracottaManager.start(msg -> System.out.println("[terracotta] " + msg));
            for (int i = 0; i < 66 && TerracottaManager.panelUrl() == null; i++) {
                Thread.sleep(300);
            }
        }
        if (TerracottaManager.panelUrl() == null) {
            throw new IllegalStateException("联机服务未就绪");
        }
    }

    private Account currentAccount() {
        try {
            String forced = System.getProperty("acl.account");
            for (Account account : config.getAccounts()) {
                if (forced != null && forced.equalsIgnoreCase(account.getName())) {
                    return account;
                }
            }
            String id = config.getCurrentAccountId();
            for (Account account : config.getAccounts()) {
                if (id != null && id.equals(account.getId())) {
                    return account;
                }
            }
            if (!config.getAccounts().isEmpty()) {
                return config.getAccounts().get(0);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String currentName() {
        Account account = currentAccount();
        return account == null ? "本机玩家" : account.getName();
    }

    private void runAsync(ThrowingAction action) {
        Thread t = new Thread(() -> {
            try {
                action.run();
            } catch (Exception ex) {
                Platform.runLater(() -> setStatus("操作失败：" + ex.getMessage()));
            }
        }, "terracotta-ui");
        t.setDaemon(true);
        t.start();
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }

    private void show(VBox view) {
        for (javafx.scene.Node n : views.getChildren()) {
            boolean active = n == view;
            n.setVisible(active);
            n.setManaged(active);
        }
        if (com.mclauncher.ui.CardAnimator.isReducedMotion()) {
            view.setOpacity(1);
            view.setTranslateY(0);
            return;
        }
        view.setOpacity(0);
        view.setTranslateY(10);
        new Timeline(new KeyFrame(Duration.millis(230),
                new javafx.animation.KeyValue(view.opacityProperty(), 1,
                        com.mclauncher.ui.Motion.EASE_OUT),
                new javafx.animation.KeyValue(view.translateYProperty(), 0,
                        com.mclauncher.ui.Motion.EASE_OUT))).play();
    }

    private void animatePress(VBox card) {
        if (com.mclauncher.ui.CardAnimator.isReducedMotion()) {
            return;
        }
        card.setScaleX(0.985);
        card.setScaleY(0.985);
        new Timeline(
                new KeyFrame(Duration.millis(110),
                        new javafx.animation.KeyValue(card.scaleXProperty(), 1.012,
                                com.mclauncher.ui.Motion.EASE_OUT),
                        new javafx.animation.KeyValue(card.scaleYProperty(), 1.012,
                                com.mclauncher.ui.Motion.EASE_OUT)),
                new KeyFrame(Duration.millis(220),
                        new javafx.animation.KeyValue(card.scaleXProperty(), 1),
                        new javafx.animation.KeyValue(card.scaleYProperty(), 1,
                                com.mclauncher.ui.Motion.EASE_OUT))).play();
    }

    private void showChooser() {
        stopPolling();
        show(chooser);
        clearStatus();
    }

    public void reset() {
        showChooser();
    }

    /** 退出房间：重置联机服务并回到身份选择 */
    private void leaveRoom() {
        stopPolling();
        runAsync(() -> {
            try {
                TerracottaApi.reset();
            } catch (Exception ignored) {
            }
        });
        if (exitRoomButton != null) {
            exitRoomButton.setVisible(false);
            exitRoomButton.setManaged(false);
        }
        inviteCode.setText("");
        roomAddress.setVisible(false);
        roomAddress.setManaged(false);
        hostRoomBox.setVisible(false);
        hostRoomBox.setManaged(false);
        if (startHostButton != null) {
            startHostButton.setVisible(true);
            startHostButton.setManaged(true);
            startHostButton.setDisable(false);
        }
        showChooser();
    }

    /** 账号切换后刷新成员卡片里的本机名字 */
    public void refreshMembers() {
        if (hostRoomBox != null && hostRoomBox.isVisible()) {
            members(hostMembers, null);
        }
        if (guestMembersArea != null && guestMembersArea.isVisible()) {
            members(guestMembers, null);
        }
    }

    /** 自检：展示房主页 */
    public void demoHost() {
        show(hostView);
        lastRoom = "ACL-8K2M";
        inviteCode.setText(lastRoom);
        startHostButton.setVisible(false);
        startHostButton.setManaged(false);
        hostRoomBox.setVisible(true);
        hostRoomBox.setManaged(true);
        members(hostMembers, null);
        clearStatus();
    }

    /** 自检：展示房客页 */
    public void demoGuest() {
        show(guestView);
        inviteInput.setText("ACL-8K2M");
        guestMembersArea.setVisible(true);
        guestMembersArea.setManaged(true);
        members(guestMembers, null);
        clearStatus();
    }
}
