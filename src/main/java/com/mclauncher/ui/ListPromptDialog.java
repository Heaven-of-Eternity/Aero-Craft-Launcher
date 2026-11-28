package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.List;
import java.util.function.Consumer;

/** 与启动器风格一致的列表选择弹窗（替代系统 ChoiceDialog） */
public final class ListPromptDialog {

    private ListPromptDialog() {
    }

    public static void show(javafx.stage.Window owner, String title, String hint,
                            List<String> options, Consumer<String> onChoose) {
        if (options == null || options.isEmpty()) {
            return;
        }
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        Label subtitle = new Label(hint);
        subtitle.getStyleClass().add("hmcl-row-desc");
        subtitle.setWrapText(true);

        ListView<String> list = new ListView<>();
        list.getItems().setAll(options);
        list.getSelectionModel().select(0);
        list.setPrefHeight(Math.min(260, 42 + options.size() * 34));
        list.getStyleClass().add("mt-list");

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());
        Button ok = new Button("确定");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> {
            String chosen = list.getSelectionModel().getSelectedItem();
            stage.close();
            if (chosen != null && onChoose != null) {
                onChoose.accept(chosen);
            }
        });

        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox footer = new HBox(8, gap, cancel, ok);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(12, heading, subtitle, list, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 16, 22));
        card.setMaxWidth(420);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);

        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                ListPromptDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.show();
        stage.toFront();
        list.requestFocus();
    }
}
