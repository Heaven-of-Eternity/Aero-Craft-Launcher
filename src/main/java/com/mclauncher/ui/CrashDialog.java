package com.mclauncher.ui;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.util.List;

/**
 * 崩溃 / 冲突报告弹窗：状态标记 + 原因/建议分区 + 导出动作。
 * 用局部结构（色点、徽标、分隔线）承担层级，不靠加大字号。
 */
public final class CrashDialog {

    private CrashDialog() {
    }

    /**
     * @param title   标题（游戏崩溃 / 无法启动）
     * @param badge   右上角徽标（如“退出码 1”“3 处冲突”）
     * @param rows    分区内容：每项 {标签, 正文}
     * @param footer  底部补充说明（常见原因 / 下一步），可空
     * @param accent  状态色（红 #E5484D / 橙 #F59E0B）
     */
    public static void show(Node owner, String title, String badge,
                            List<String[]> rows, String footer, String accent,
                            Runnable onExport) {
        show(owner, title, badge, rows, footer, accent, "导出崩溃日志", onExport);
    }

    public static void show(Node owner, String title, String badge,
                            List<String[]> rows, String footer, String accent,
                            String confirmText, Runnable onConfirm) {
        if (owner == null || owner.getScene() == null
                || !(owner.getScene().getRoot() instanceof Pane root)) {
            return;
        }

        // 顶部：状态圆点 + 标题 + 徽标
        Circle dot = new Circle(5);
        boolean danger = "#E5484D".equals(accent);
        dot.setStyle(danger ? "-fx-fill: " + accent + ";" : "-fx-fill: -mc-primary;");
        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("crash-title");
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        Label badgeLabel = new Label(badge);
        badgeLabel.getStyleClass().add("crash-badge");
        HBox header = new HBox(10, dot, titleLabel, headerSpacer, badgeLabel);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox body = new VBox(12);
        for (String[] row : rows) {
            Label key = new Label(row[0]);
            key.getStyleClass().add("crash-label");
            Label value = new Label(row[1]);
            value.getStyleClass().add("crash-value");
            value.setWrapText(true);
            value.setMaxWidth(380);
            body.getChildren().add(new VBox(4, key, value));
        }

        VBox content = new VBox(12, header, body);
        if (footer != null && !footer.isBlank()) {
            // 只有存在页脚时才画分隔线，避免空出一条线
            Region divider = new Region();
            divider.getStyleClass().add("crash-divider");
            Label foot = new Label(footer);
            foot.getStyleClass().add("crash-footer");
            foot.setWrapText(true);
            foot.setMaxWidth(380);
            content.getChildren().addAll(divider, foot);
        }

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("cdlg-cancel");
        Button export = new Button(confirmText);
        export.getStyleClass().add(danger ? "cdlg-danger" : "cdlg-primary");
        Region btnSpacer = new Region();
        HBox.setHgrow(btnSpacer, Priority.ALWAYS);
        HBox buttons = new HBox(8, btnSpacer, cancel, export);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(16, content, buttons);
        card.getStyleClass().add("cdlg-card");
        card.setPadding(new Insets(18, 20, 16, 20));
        card.setMaxWidth(440);
        card.setMaxHeight(Region.USE_PREF_SIZE);

        StackPane overlay = new StackPane(card);
        overlay.getStyleClass().add("cdlg-scrim");
        overlay.setPickOnBounds(true);
        overlay.setMaxWidth(Double.MAX_VALUE);
        overlay.setMaxHeight(Double.MAX_VALUE);
        if (root instanceof Region region) {
            overlay.prefWidthProperty().bind(region.widthProperty());
            overlay.prefHeightProperty().bind(region.heightProperty());
        }

        Runnable dismiss = () -> root.getChildren().remove(overlay);
        cancel.setOnAction(e -> dismiss.run());
        export.setOnAction(e -> {
            dismiss.run();
            if (onConfirm != null) {
                onConfirm.run();
            }
        });
        overlay.setOnMouseClicked(e -> {
            if (e.getTarget() == overlay) {
                dismiss.run();
            }
        });
        overlay.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                dismiss.run();
            }
        });
        overlay.setFocusTraversable(true);

        overlay.setOpacity(0);
        card.setScaleX(0.97);
        card.setScaleY(0.97);
        root.getChildren().add(overlay);
        overlay.requestFocus();
        FadeTransition in = new FadeTransition(Duration.millis(140), overlay);
        in.setToValue(1);
        ScaleTransition pop = new ScaleTransition(Duration.millis(180), card);
        pop.setToX(1);
        pop.setToY(1);
        new ParallelTransition(in, pop).play();
    }
}
