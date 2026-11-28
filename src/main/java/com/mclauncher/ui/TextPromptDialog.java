package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.function.Consumer;

/** 与启动器风格一致的单行输入弹窗（替代系统 TextInputDialog） */
public final class TextPromptDialog {

    private TextPromptDialog() {
    }

    public static void show(javafx.stage.Window owner, String title, String hint,
                            String initial, Consumer<String> onConfirm) {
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

        TextField field = new TextField(initial == null ? "" : initial);
        field.getStyleClass().add("mt-input");
        field.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(field, Priority.ALWAYS);

        Label error = new Label();
        error.getStyleClass().add("dialog-error");

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());
        Button ok = new Button("确定");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        Runnable submit = () -> {
            String text = field.getText() == null ? "" : field.getText().trim();
            if (text.isEmpty()) {
                error.setText("名称不能为空");
                return;
            }
            stage.close();
            if (onConfirm != null) {
                onConfirm.accept(text);
            }
        };
        ok.setOnAction(e -> submit.run());
        field.setOnAction(e -> submit.run());

        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox footer = new HBox(8, error, gap, cancel, ok);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, heading, subtitle, field, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 16, 22));
        card.setMaxWidth(380);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        ThemeManager.applyTo(root);

        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                TextPromptDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        stage.show();
        stage.toFront();
        field.requestFocus();
        field.selectAll();
    }
}
