package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 拖入整合包安装（HMCL 式）：把 .zip / .mrpack 拖到页面任意位置即可导入，
 * 拖动过程中右下角出现一个下载图标作为投放提示。
 */
public final class ModpackDropZone {

    private ModpackDropZone() {
    }

    public static void install(Pane page, Path gameDir, Consumer<Path> onImported) {
        if (page == null || Boolean.TRUE.equals(page.getProperties().get("acl.dropzone"))) {
            return;
        }
        page.getProperties().put("acl.dropzone", Boolean.TRUE);

        StackPane hint = buildHint();
        hint.setVisible(false);
        hint.setManaged(false);
        StackPane.setAlignment(hint, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(hint, new Insets(0, 24, 24, 0));
        page.getChildren().add(hint);

        page.setOnDragOver(e -> {
            if (hasPack(e.getDragboard())) {
                e.acceptTransferModes(TransferMode.COPY);
                hint.setVisible(true);
                hint.setManaged(true);
            }
            e.consume();
        });
        page.setOnDragExited(e -> {
            hint.setVisible(false);
            hint.setManaged(false);
            e.consume();
        });
        page.setOnDragDropped(e -> {
            hint.setVisible(false);
            hint.setManaged(false);
            boolean ok = false;
            if (hasPack(e.getDragboard())) {
                Path file = e.getDragboard().getFiles().get(0).toPath();
                startImport(file, gameDir, onImported);
                ok = true;
            }
            e.setDropCompleted(ok);
            e.consume();
        });
    }

    private static boolean hasPack(Dragboard board) {
        if (board == null || !board.hasFiles()) {
            return false;
        }
        List<java.io.File> files = board.getFiles();
        if (files.isEmpty()) {
            return false;
        }
        String n = files.get(0).getName().toLowerCase(Locale.ROOT);
        return files.size() == 1 && (n.endsWith(".zip") || n.endsWith(".mrpack"));
    }

    private static StackPane buildHint() {
        StackPane box = new StackPane();
        box.getStyleClass().add("drop-hint");
        box.setPickOnBounds(false);
        box.setMouseTransparent(true);
        box.setMinSize(64, 64);
        box.setPrefSize(64, 64);
        box.setMaxSize(64, 64);

        SVGPath arrow = new SVGPath();
        arrow.setContent("M 12 3 L 12 20 M 5 13 L 12 21 L 19 13 M 4 25 L 20 25");
        arrow.getStyleClass().add("drop-hint-icon");
        Label text = new Label("拖入安装");
        text.getStyleClass().add("drop-hint-text");
        javafx.scene.layout.VBox col = new javafx.scene.layout.VBox(4, arrow, text);
        col.setAlignment(Pos.CENTER);
        box.getChildren().add(col);
        return box;
    }

    /** 先弹导入向导确认实例名，再在下载中心里执行 */
    private static void startImport(Path file, Path gameDir, Consumer<Path> onImported) {
        ImportWizard.show(null, file, name -> {
            var task = com.mclauncher.download.DownloadCenter.start(
                    "导入整合包 " + file.getFileName(), "准备中…", t -> {
                        com.mclauncher.core.Task core = new com.mclauncher.core.Task(
                                "导入整合包 " + file.getFileName(), 1);
                        var result = com.mclauncher.mod.ModpackImporter.importZip(file, gameDir,
                                (msg, pct) -> {
                                    core.setMessage(msg);
                                    if (pct >= 0) {
                                        core.setProgress(pct);
                                    }
                                    javafx.application.Platform.runLater(() -> {
                                        t.setSubtitle(core.message());
                                        t.setProgress(core.progress());
                                    });
                                }, name);
                        t.setSubtitle("已导入：" + result.instanceId());
                    });
            task.stateProperty().addListener((obs, o, now) -> {
                if (now == com.mclauncher.download.DownloadCenter.State.DONE
                        && onImported != null) {
                    javafx.application.Platform.runLater(() -> onImported.accept(file));
                }
            });
        });
    }

    /** 给一个节点挂上同样的拖放（用在不是 Pane 的容器上） */
    public static void installNode(Node node, Pane overlayHost, Path gameDir,
                                   Consumer<Path> onImported) {
        install(overlayHost, gameDir, onImported);
        if (node != overlayHost) {
            node.setOnDragOver(overlayHost.getOnDragOver());
            node.setOnDragExited(overlayHost.getOnDragExited());
            node.setOnDragDropped(overlayHost.getOnDragDropped());
        }
    }
}
