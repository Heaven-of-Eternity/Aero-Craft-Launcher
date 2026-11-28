package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/** 更新提示弹窗（应用内样式）：版本对比 + 更新说明 + 稍后/立即更新。 */
public final class UpdateDialog {

    private UpdateDialog() {
    }

    /** @return true = 用户选择立即更新 */
    public static boolean ask(javafx.stage.Window owner, String currentVersion,
                              String newVersion, String notes, boolean force) {
        boolean[] accepted = {false};
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        // 标题：图标 + 文案
        SVGPath icon = new SVGPath();
        icon.setContent("M 10 2.5 L 17 15.5 H 3 Z M 10 7 L 10 11 M 10 13.2 L 10 13.4");
        icon.getStyleClass().add("update-icon");
        Label title = new Label("发现新版本");
        title.getStyleClass().add("dialog-title");
        HBox head = new HBox(10, icon, title);
        head.setAlignment(Pos.CENTER_LEFT);

        // 版本对比
        Label from = new Label(currentVersion);
        from.getStyleClass().add("update-version-old");
        SVGPath arrow = new SVGPath();
        arrow.setContent("M 2 6 L 12 6 M 9 3 L 12 6 L 9 9");
        arrow.getStyleClass().add("update-arrow");
        Label to = new Label(newVersion);
        to.getStyleClass().add("update-version-new");
        HBox versions = new HBox(8, from, arrow, to);
        versions.setAlignment(Pos.CENTER_LEFT);

        Label notesLabel = new Label(notes == null || notes.isBlank()
                ? "该版本没有附带更新说明。" : notes);
        notesLabel.getStyleClass().add("update-notes");
        notesLabel.setWrapText(true);
        notesLabel.setMaxWidth(380);
        ScrollPane notesScroll = new ScrollPane(notesLabel);
        notesScroll.setFitToWidth(true);
        notesScroll.setPrefViewportHeight(notes == null || notes.isBlank() ? 56 : 132);
        notesScroll.getStyleClass().add("update-notes-scroll");

        Button later = new Button("稍后");
        later.getStyleClass().add("btn-secondary");
        later.setOnAction(e -> stage.close());
        if (force) {
            later.setDisable(true);
            later.setText("必须更新");
        }
        Button now = new Button("立即更新");
        now.getStyleClass().add("btn-primary");
        now.setDefaultButton(true);
        now.setOnAction(e -> {
            accepted[0] = true;
            stage.close();
        });
        HBox footer = new HBox(8, later, now);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(14, head, versions, notesScroll, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(440);
        card.setMaxWidth(440);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                UpdateDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.showAndWait();
        return accepted[0];
    }
}
