package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;

import java.util.function.Consumer;

/** 自由取色：色相滑条 + 饱和度/明度面板 + 十六进制输入。 */
public final class ColorPickerDialog {

    private ColorPickerDialog() {
    }

    public static void show(javafx.stage.Window owner, Color initial, Consumer<Color> onPick) {
        Stage stage = new Stage();
        stage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        stage.initStyle(javafx.stage.StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        double[] hsv = {0, 0.8, 0.9};
        if (initial != null) {
            hsv[0] = initial.getHue();
            hsv[1] = initial.getSaturation();
            hsv[2] = initial.getBrightness();
        }

        Label title = new Label("选择主题色");
        title.getStyleClass().add("dialog-title");

        // ---- 色相条 ----
        Region hueBar = new Region();
        hueBar.setPrefSize(268, 14);
        hueBar.setStyle("-fx-background-radius: 7; -fx-background-color: linear-gradient(to right,"
                + " #FF0000, #FFFF00, #00FF00, #00FFFF, #0000FF, #FF00FF, #FF0000);");
        Rectangle hueMark = new Rectangle(3, 20, Color.WHITE);
        hueMark.setArcWidth(3);
        hueMark.setArcHeight(3);
        hueMark.setStroke(Color.web("#FFFFFF"));
        Pane hueLayer = new Pane(hueBar, hueMark);
        hueLayer.setPrefSize(268, 20);
        hueBar.setLayoutY(3);
        hueMark.setLayoutY(0);

        // ---- 饱和度/明度面板 ----
        Rectangle svHue = new Rectangle(268, 130);
        Rectangle svWhite = new Rectangle(268, 130);
        Rectangle svBlack = new Rectangle(268, 130);
        svWhite.setFill(new LinearGradient(0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.WHITE), new Stop(1, Color.TRANSPARENT)));
        svBlack.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.TRANSPARENT), new Stop(1, Color.BLACK)));
        svHue.setMouseTransparent(true);
        svWhite.setMouseTransparent(true);
        svBlack.setMouseTransparent(true);
        StackPane sv = new StackPane(svHue, svWhite, svBlack);
        sv.setPickOnBounds(true);
        sv.setPrefSize(268, 130);
        Rectangle clip = new Rectangle(268, 130);
        clip.setArcWidth(12);
        clip.setArcHeight(12);
        sv.setClip(clip);
        Rectangle svMark = new Rectangle(12, 12);
        svMark.setArcWidth(12);
        svMark.setArcHeight(12);
        svMark.setFill(Color.TRANSPARENT);
        svMark.setStroke(Color.WHITE);
        svMark.setStrokeWidth(2);
        svMark.setMouseTransparent(true);
        Pane svLayer = new Pane(sv, svMark);
        svLayer.setPrefSize(268, 130);

        Rectangle preview = new Rectangle(28, 28);
        preview.setArcWidth(10);
        preview.setArcHeight(10);
        TextField hex = new TextField();
        hex.getStyleClass().add("dialog-field");
        hex.setPrefWidth(110);

        Runnable[] repaint = new Runnable[1];
        Runnable[] applyToUi = new Runnable[1];

        applyToUi[0] = () -> {
            Color c = Color.hsb(hsv[0], hsv[1], hsv[2]);
            svHue.setFill(Color.hsb(hsv[0], 1, 1));
            preview.setFill(c);
            String text = String.format("#%02X%02X%02X",
                    (int) Math.round(c.getRed() * 255),
                    (int) Math.round(c.getGreen() * 255),
                    (int) Math.round(c.getBlue() * 255));
            if (!hex.isFocused()) {
                hex.setText(text);
            }
            hueMark.setLayoutX(268 * (hsv[0] / 360.0) - 1.5);
            svMark.setLayoutX(268 * hsv[1] - 6);
            svMark.setLayoutY(130 * (1 - hsv[2]) - 6);
        };

        hueBar.setOnMousePressed(e -> {
            hsv[0] = Math.max(0, Math.min(1, e.getX() / 268.0)) * 360;
            applyToUi[0].run();
        });
        hueBar.setOnMouseDragged(e -> {
            hsv[0] = Math.max(0, Math.min(1, e.getX() / 268.0)) * 360;
            applyToUi[0].run();
        });
        sv.setOnMousePressed(e -> {
            hsv[1] = Math.max(0, Math.min(1, e.getX() / 268.0));
            hsv[2] = 1 - Math.max(0, Math.min(1, e.getY() / 130.0));
            applyToUi[0].run();
        });
        sv.setOnMouseDragged(e -> {
            hsv[1] = Math.max(0, Math.min(1, e.getX() / 268.0));
            hsv[2] = 1 - Math.max(0, Math.min(1, e.getY() / 130.0));
            applyToUi[0].run();
        });
        hex.setOnAction(e -> {
            String text = hex.getText() == null ? "" : hex.getText().trim();
            if (!text.startsWith("#")) {
                text = "#" + text;
            }
            try {
                Color c = Color.web(text);
                hsv[0] = c.getHue();
                hsv[1] = c.getSaturation();
                hsv[2] = c.getBrightness();
                applyToUi[0].run();
            } catch (Exception ignored) {
            }
        });

        HBox meta = new HBox(10, preview, hex);
        meta.setAlignment(Pos.CENTER_LEFT);

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());
        Button ok = new Button("应用");
        ok.getStyleClass().add("btn-primary");
        ok.setDefaultButton(true);
        ok.setOnAction(e -> {
            if (onPick != null) {
                onPick.accept(Color.hsb(hsv[0], hsv[1], hsv[2]));
            }
            stage.close();
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        HBox footer = new HBox(8, spacer, cancel, ok);
        footer.setAlignment(Pos.CENTER_RIGHT);

        VBox card = new VBox(12, title, hueLayer, svLayer, meta, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(20, 22, 16, 22));
        card.setPrefWidth(312);
        card.setMaxWidth(312);

        StackPane root = new StackPane(card);
        root.getStyleClass().add("ms-code-root");
        root.setPadding(new Insets(14));
        ThemeManager.applyTo(root);
        javafx.scene.Scene scene = new javafx.scene.Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                ColorPickerDialog.class.getResource("/styles/theme.css").toExternalForm());
        stage.setScene(scene);
        applyToUi[0].run();
        stage.showAndWait();
    }
}
