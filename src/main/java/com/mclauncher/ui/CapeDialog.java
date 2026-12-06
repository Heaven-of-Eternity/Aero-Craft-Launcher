package com.mclauncher.ui;

import com.mclauncher.auth.CapeService;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;

/** 选择披风：账号拥有的披风 + 无披风，带真实披风缩略图 */
public final class CapeDialog {

    public record Result(boolean confirmed, String capeId) {
    }

    private CapeDialog() {
    }

    public static Result choose(Window owner, List<CapeService.Cape> capes) {
        Result[] result = {new Result(false, null)};
        String[] selectedId = {""};
        for (CapeService.Cape cape : capes) {
            if (cape.active()) {
                selectedId[0] = cape.id();
            }
        }

        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("选择披风");
        title.getStyleClass().add("dialog-title");
        Label subtitle = new Label("只列出该账号拥有的披风，切换后重进游戏生效");
        subtitle.getStyleClass().add("dialog-subtitle");

        VBox list = new VBox(2);
        list.setPadding(new Insets(4, 0, 4, 0));
        List<Runnable> refreshRows = new ArrayList<>();

        list.getChildren().add(buildRow(null, selectedId, refreshRows));
        for (CapeService.Cape cape : capes) {
            list.getChildren().add(buildRow(cape, selectedId, refreshRows));
        }
        for (Runnable refresh : refreshRows) {
            refresh.run();
        }

        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("cape-scroll");
        scroll.setPrefViewportHeight(Math.min(430, (capes.size() + 1) * 50 + 8));

        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> stage.close());

        Button confirm = new Button("确定");
        confirm.getStyleClass().add("btn-primary");
        confirm.setDefaultButton(true);
        confirm.setOnAction(e -> {
            result[0] = new Result(true, selectedId[0]);
            stage.close();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, spacer, cancel, confirm);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.setPadding(new Insets(6, 0, 0, 0));

        VBox header = new VBox(2, title, subtitle);
        VBox card = new VBox(12, header, scroll, footer);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(22, 22, 18, 22));
        card.setPrefWidth(460);
        card.setMaxWidth(460);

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

    private static HBox buildRow(CapeService.Cape cape, String[] selectedId,
                                 List<Runnable> refreshRows) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("cape-row");
        row.setFocusTraversable(true);

        Circle ring = new Circle(7);
        ring.getStyleClass().add("cape-ring");
        Circle dot = new Circle(3.5);
        dot.getStyleClass().add("cape-dot");
        StackPane radio = new StackPane(ring, dot);

        javafx.scene.Node swatch = cape == null ? emptySwatch() : capeSwatch(cape.url());
        Label name = new Label(cape == null ? "无披风" : cape.displayName());
        name.getStyleClass().add("cape-name");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox text = new HBox(6, name, spacer);

        row.getChildren().addAll(radio, swatch, text);

        boolean[] active = {cape != null && cape.active()};
        if (active[0]) {
            Label badge = new Label("使用中");
            badge.getStyleClass().add("cape-badge");
            row.getChildren().add(badge);
        }

        String id = cape == null ? "" : cape.id();
        Runnable refresh = () -> {
            boolean on = id.equals(selectedId[0]);
            row.getStyleClass().remove("selected");
            if (on) {
                row.getStyleClass().add("selected");
            }
            dot.setVisible(on);
            ring.getStyleClass().remove("selected");
            if (on) {
                ring.getStyleClass().add("selected");
            }
        };
        refreshRows.add(refresh);

        Runnable select = () -> {
            selectedId[0] = id;
            for (Runnable r : refreshRows) {
                r.run();
            }
        };
        row.setOnMouseClicked(e -> select.run());
        row.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                select.run();
                e.consume();
            }
        });
        return row;
    }

    private static Region emptySwatch() {
        Region region = new Region();
        region.getStyleClass().add("cape-swatch-empty");
        region.setMinSize(22, 30);
        region.setPrefSize(22, 30);
        region.setMaxSize(22, 30);
        return region;
    }

    /** 披风贴图是 64×32，披风本体在 (0,0,10,16)，裁出来当缩略图 */
    private static javafx.scene.Node capeSwatch(String url) {
        StackPane box = new StackPane(emptySwatch());
        box.setMinSize(22, 30);
        box.setPrefSize(22, 30);
        box.setMaxSize(22, 30);
        if (url == null || url.isBlank()) {
            return box;
        }
        Thread worker = new Thread(() -> {
            Image img = IconLoader.load(url, 64);
            if (img == null || img.isError()) {
                return;
            }
            javafx.application.Platform.runLater(() -> {
                ImageView view = new ImageView(img);
                view.setViewport(new Rectangle2D(0, 0, 10, 16));
                view.setFitWidth(22);
                view.setFitHeight(30);
                view.setSmooth(false);
                view.setPreserveRatio(false);
                javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(22, 30);
                clip.setArcWidth(6);
                clip.setArcHeight(6);
                view.setClip(clip);
                box.getChildren().setAll(view);
            });
        }, "cape-swatch");
        worker.setDaemon(true);
        worker.start();
        return box;
    }
}
