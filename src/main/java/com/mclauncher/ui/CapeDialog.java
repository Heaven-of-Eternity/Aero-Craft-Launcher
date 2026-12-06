package com.mclauncher.ui;

import com.mclauncher.auth.CapeService;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.util.List;

/** 选择披风：与 PCL 一致的「无披风 + 账号已有披风」单选列表 */
public final class CapeDialog {

    public record Result(boolean confirmed, String capeId) {
    }

    private CapeDialog() {
    }

    public static Result choose(Window owner, List<CapeService.Cape> capes) {
        Result[] result = {new Result(false, null)};
        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("选择披风");
        title.getStyleClass().add("dialog-title");
        Region line = new Region();
        line.getStyleClass().add("dialog-sep");
        line.setMinHeight(1);
        line.setPrefHeight(1);

        ToggleGroup group = new ToggleGroup();
        VBox options = new VBox(2);
        RadioButton none = new RadioButton("无披风");
        none.setToggleGroup(group);
        none.getStyleClass().add("cape-option");
        none.setUserData("");
        options.getChildren().add(none);

        String activeId = "";
        for (CapeService.Cape cape : capes) {
            RadioButton radio = new RadioButton(cape.displayName());
            radio.setToggleGroup(group);
            radio.getStyleClass().add("cape-option");
            radio.setUserData(cape.id());
            options.getChildren().add(radio);
            if (cape.active()) {
                activeId = cape.id();
            }
        }
        for (var node : options.getChildren()) {
            if (node instanceof RadioButton radio
                    && activeId.equals(String.valueOf(radio.getUserData()))) {
                radio.setSelected(true);
            }
        }
        if (group.getSelectedToggle() == null) {
            none.setSelected(true);
        }

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Button confirm = new Button("确定");
        confirm.getStyleClass().add("btn-primary");
        confirm.setDefaultButton(true);
        confirm.setOnAction(e -> {
            var selected = group.getSelectedToggle();
            String id = selected == null ? "" : String.valueOf(selected.getUserData());
            result[0] = new Result(true, id == null ? "" : id);
            stage.close();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, spacer, confirm, cancel);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(12, title, line, options, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 24, 18, 24));
        card.setPrefWidth(420);
        card.setMaxWidth(420);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(16));
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                CapeDialog.class.getResource("/styles/theme.css").toExternalForm());
        ThemeManager.applyTo(root);
        stage.setScene(scene);
        PopupFx.showAndWait(stage, root);
        return result[0];
    }
}
