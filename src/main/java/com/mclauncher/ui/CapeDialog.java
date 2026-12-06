package com.mclauncher.ui;

import com.mclauncher.auth.CapeService;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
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
import java.util.function.Supplier;

/** 选择披风：账号拥有的披风 + 无披风，带真实披风缩略图与刷新 */
public final class CapeDialog {

    public record Result(boolean confirmed, String capeId) {
    }

    private CapeDialog() {
    }

    public static Result choose(Window owner, List<CapeService.Cape> capes,
                                Supplier<List<CapeService.Cape>> reload) {
        Result[] result = {new Result(false, null)};
        String[] selectedId = {""};
        for (CapeService.Cape cape : capes) {
            if (cape.active()) {
                selectedId[0] = cape.id();
            }
        }
        List<CapeService.Cape> current = new ArrayList<>(capes);

        Stage stage = new Stage();
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
        }

        Label title = new Label("选择披风");
        title.getStyleClass().add("dialog-title");
        HBox.setHgrow(title, Priority.ALWAYS);

        Button refresh = new Button();
        refresh.getStyleClass().addAll("cape-refresh");
        javafx.scene.shape.SVGPath refreshIcon = new javafx.scene.shape.SVGPath();
        // Lucide rotate-cw
        refreshIcon.setContent("M21 12a9 9 0 1 1-2.64-6.36 M21 3v6h-6");
        refreshIcon.setScaleX(0.6);
        refreshIcon.setScaleY(0.6);
        refreshIcon.getStyleClass().add("cape-refresh-glyph");
        refresh.setGraphic(refreshIcon);
        refresh.setTooltip(new Tooltip("刷新披风列表"));
        HBox header = new HBox(10, title, refresh);
        DotsLoader loading = new DotsLoader();
        header.setAlignment(Pos.TOP_LEFT);

        javafx.scene.control.ScrollPane[] scrollRef = new javafx.scene.control.ScrollPane[1];
        VBox list = new VBox(2);
        list.setPadding(new Insets(4, 0, 4, 0));
        List<Runnable>[] refreshRows = new List[]{new ArrayList<>()};

        Runnable rebuild = () -> {
            refreshRows[0] = new ArrayList<>();
            list.getChildren().clear();
            if (selectedId[0].isBlank() || current.stream()
                    .noneMatch(c -> c.id().equals(selectedId[0]))) {
                selectedId[0] = current.stream().filter(CapeService.Cape::active)
                        .map(CapeService.Cape::id).findFirst().orElse("");
            }
            list.getChildren().add(buildRow(null, selectedId, refreshRows[0]));
            for (CapeService.Cape cape : current) {
                list.getChildren().add(buildRow(cape, selectedId, refreshRows[0]));
            }
            for (Runnable r : refreshRows[0]) {
                r.run();
            }
            javafx.application.Platform.runLater(() -> scrollRef[0].setVvalue(0));
        };
        rebuild.run();

        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(list);
        scrollRef[0] = scroll;
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("cape-scroll");
        scroll.setPrefViewportHeight(Math.min(460, (current.size() + 1) * 82 + 8));

        refresh.setOnAction(e -> {
            if (reload == null) {
                return;
            }
            refresh.setDisable(true);
            loading.start();
            Thread worker = new Thread(() -> {
                try {
                    List<CapeService.Cape> fresh = reload.get();
                    Platform.runLater(() -> {
                        current.clear();
                        current.addAll(fresh);
                        rebuild.run();
                        scroll.setPrefViewportHeight(
                                Math.min(430, (current.size() + 1) * 62 + 8));
                        refresh.setDisable(false);
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        loading.stop();
                        Toast.show(stage.getScene() == null ? null
                                : stage.getScene().getRoot(), "刷新失败：" + (ex.getMessage() == null
                                ? ex.toString() : ex.getMessage()));
                        refresh.setDisable(false);
                    });
                }
            }, "cape-refresh");
            worker.setDaemon(true);
            worker.start();
        });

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
        HBox footer = new HBox(10, loading, spacer, cancel, confirm);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.setPadding(new Insets(6, 0, 0, 0));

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
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);

        row.getChildren().addAll(radio, swatch, text);

        if (cape != null && cape.active()) {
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

    private static javafx.scene.Node emptySwatch() {
        Region region = new Region();
        region.getStyleClass().add("cape-swatch-empty");
        region.setMinSize(40, 64);
        region.setPrefSize(40, 64);
        region.setMaxSize(40, 64);
        return region;
    }


    /** 从源图 (sx,sy,sw,sh) 取区域，按最近邻放大到 tw×th */
    private static javafx.scene.image.WritableImage scaleNearest(Image src, int sx, int sy,
                                                                 int sw, int sh, int tw, int th) {
        int iw = (int) src.getWidth();
        int ih = (int) src.getHeight();
        if (sx + sw > iw) {
            sw = Math.max(1, iw - sx);
        }
        if (sy + sh > ih) {
            sh = Math.max(1, ih - sy);
        }
        javafx.scene.image.WritableImage out =
                new javafx.scene.image.WritableImage(tw, th);
        var reader = src.getPixelReader();
        var writer = out.getPixelWriter();
        for (int y = 0; y < th; y++) {
            int syy = sy + y * sh / th;
            if (syy >= ih) {
                syy = ih - 1;
            }
            for (int x = 0; x < tw; x++) {
                int sxx = sx + x * sw / tw;
                if (sxx >= iw) {
                    sxx = iw - 1;
                }
                int argb;
                try {
                    argb = reader.getArgb(sxx, syy);
                } catch (Exception e) {
                    argb = 0;
                }
                writer.setArgb(x, y, argb);
            }
        }
        return out;
    }

    /** 披风贴图 64×32，披风本体在 (0,0,10,16)；按整数 2× 放大，避免插值糊 */
    private static javafx.scene.Node capeSwatch(String url) {
        StackPane box = new StackPane(emptySwatch());
        box.setMinSize(40, 64);
        box.setPrefSize(40, 64);
        box.setMaxSize(40, 64);
        if (url == null || url.isBlank()) {
            return box;
        }
        Thread worker = new Thread(() -> {
            Image img = IconLoader.load(url, 0);   // 原图，避免被 64px 上限二次缩放
            if (img == null || img.isError()) {
                return;
            }
            Platform.runLater(() -> {
                // 自己按最近邻把 10×16 放大到 40×64，不依赖 ImageView 的插值开关
                int iw = (int) img.getWidth();
                int ih = (int) img.getHeight();
                int ox = iw >= 11 && ih >= 17 ? 1 : 0;
                int oy = iw >= 11 && ih >= 17 ? 1 : 0;
                Image crisp = scaleNearest(img, ox, oy, 10, 16, 40, 64);
                ImageView view = new ImageView(crisp);
                view.setSmooth(false);
                javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(40, 64);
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
