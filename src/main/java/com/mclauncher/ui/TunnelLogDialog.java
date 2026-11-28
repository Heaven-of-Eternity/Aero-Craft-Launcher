package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 樱花隧道日志窗：穿透地址加粗高亮、点击复制；日志逐行渲染，地址可单独着色。
 */
public final class TunnelLogDialog {

    /** 日志里的地址：&gt;&gt;host:port&lt;&lt;、域名:端口、IPv4:端口 */
    private static final Pattern ADDRESS = Pattern.compile(
            ">>([^<>\\s]+:\\d+)<<|((?:[a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}:\\d+)"
                    + "|((?:\\d{1,3}\\.){3}\\d{1,3}:\\d+)");

    private final Stage stage = new Stage();
    private final VBox lines = new VBox(2);
    private final ScrollPane scroll = new ScrollPane(lines);

    public TunnelLogDialog(javafx.stage.Window owner, String address, String initialText) {
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("隧道日志");
        title.getStyleClass().add("dialog-title");

        boolean hasAddress = address != null && !address.isBlank();
        Label addressLabel;
        HBox addressRow;
        if (hasAddress) {
            addressLabel = new Label(address);
            addressLabel.getStyleClass().add("tunnel-address");
            addressLabel.setOnMouseClicked(e -> copy(addressLabel.getText()));
            addressRow = new HBox(10, addressLabel);
        } else {
            addressLabel = null;
            Label idle = new Label("未启动");
            idle.getStyleClass().addAll("tunnel-chip", "tunnel-chip-off");
            addressRow = new HBox(10, idle);
        }
        addressRow.setAlignment(Pos.CENTER_LEFT);

        lines.setPadding(new Insets(8, 10, 8, 10));
        if (initialText == null || initialText.isBlank()) {
            Label empty = new Label("启动隧道后，连接日志会实时出现在这里");
            empty.getStyleClass().add("tunnel-log-empty");
            lines.getChildren().add(empty);
        }
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("tunnel-log-scroll");
        SmoothScroll.install(scroll);
        scroll.setMinHeight(240);
        scroll.setPrefHeight(320);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        Button close = new Button("关闭");
        close.getStyleClass().add("btn-secondary");
        close.setOnAction(e -> stage.close());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(8, spacer, close);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(14, title, addressRow, scroll, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 16, 24));
        card.setMaxWidth(600);
        card.setMaxHeight(Double.MAX_VALUE);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(18));

        ThemeManager.applyTo(root);
        Scene scene = new Scene(root, 660, 560);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                TunnelLogDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);

        if (initialText != null && !initialText.isBlank()) {
            append(initialText);
        }
    }

    public void show() {
        stage.show();
        stage.toFront();
    }

    /** 追加日志（可能多行），地址段单独高亮可点 */
    public void append(String text) {
        for (String raw : text.split("\\R")) {
            if (raw.isBlank()) {
                continue;
            }
            lines.getChildren().add(buildLine(raw));
        }
        javafx.application.Platform.runLater(() -> scroll.setVvalue(scroll.getVmax()));
    }

    private javafx.scene.layout.FlowPane buildLine(String text) {
        javafx.scene.layout.FlowPane flow = new javafx.scene.layout.FlowPane(0, 0);
        flow.getStyleClass().add("tunnel-log-line");
        Matcher matcher = ADDRESS.matcher(text);
        int last = 0;
        while (matcher.find()) {
            if (matcher.start() > last) {
                flow.getChildren().add(text(text.substring(last, matcher.start()), false));
            }
            String value = matcher.group(1) != null ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            flow.getChildren().add(text(value, true));
            last = matcher.end();
        }
        if (last < text.length()) {
            flow.getChildren().add(text(text.substring(last), false));
        }
        return flow;
    }

    private Label text(String content, boolean isAddress) {
        Label label = new Label(content);
        if (isAddress) {
            label.getStyleClass().add("tunnel-log-address");
            label.setOnMouseClicked(e -> copy(label.getText()));
        } else {
            label.getStyleClass().add("tunnel-log-text");
        }
        return label;
    }

    private void copy(String value) {
        ClipboardContent content = new ClipboardContent();
        content.putString(value);
        Clipboard.getSystemClipboard().setContent(content);
    }
}
