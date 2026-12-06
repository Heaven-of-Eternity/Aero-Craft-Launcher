package com.mclauncher.ui;

import com.mclauncher.download.DownloadCenter;
import com.mclauncher.download.DownloadCenter.State;
import com.mclauncher.download.DownloadCenter.TaskItem;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.scene.paint.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.util.List;

/**
 * 下载中心页面：所有下载任务以卡片形式从上到下排列，右端进度条 + 百分比 + 取消。
 * 空列表时显示空态，不渲染任何卡片。
 */
public class DownloadCenterPage extends VBox {

    private final VBox list = new VBox(10);
    private final Label countLabel = new Label();
    private final Runnable onBack;
    private final ScrollPane scroll;
    private final VBox historySection = new VBox(0);
    private boolean historyOpen;

    public DownloadCenterPage(Runnable onBack) {
        this.onBack = onBack;
        getStyleClass().add("page");
        setPadding(new Insets(24, 28, 20, 28));
        setSpacing(14);

        getChildren().add(buildHeader());

        historySection.setVisible(false);
        historySection.setManaged(false);
        getChildren().add(historySection);

        list.setFillWidth(true);
        scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("dl-center-scroll");
        SmoothScroll.install(scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().add(scroll);

        DownloadCenter.tasks().addListener((javafx.collections.ListChangeListener<TaskItem>) c -> rebuild());
        rebuild();
    }

    private void toggleHistory() {
        if (historyOpen) {
            historyOpen = false;
            Animator.collapse(historySection, 4, 160, Animator.Easing.EASE_OUT, () -> {
                historySection.setVisible(false);
                historySection.setManaged(false);
            });
            return;
        }
        historyOpen = true;
        rebuildHistoryTable();
        historySection.setVisible(true);
        historySection.setManaged(true);
        Animator.slideUp(historySection, 6, 180, Animator.Easing.EASE_IN_OUT);
    }

    private void rebuildHistoryTable() {
        historySection.getChildren().clear();

        Label title = new Label("下载历史");
        title.getStyleClass().add("history-title");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Button clear = new Button("清空");
        clear.getStyleClass().add("history-clear");
        clear.setOnAction(e -> {
            com.mclauncher.download.DownloadHistory.clear();
            rebuildHistoryTable();
        });
        HBox titleRow = new HBox(10, title, gap, clear);
        titleRow.setPadding(new Insets(12, 4, 6, 4));
        titleRow.setAlignment(Pos.CENTER_LEFT);

        HBox header = new HBox(12,
                column("文件", 0), column("时间", 150),
                column("大小", 76), column("", 28));
        header.setPadding(new Insets(0, 10, 6, 10));
        HBox.setHgrow(header.getChildren().get(0), Priority.ALWAYS);

        VBox rows = new VBox(0);
        var entries = com.mclauncher.download.DownloadHistory.recent(50);
        if (entries.isEmpty()) {
            Label empty = new Label("还没有下载记录");
            empty.getStyleClass().add("hint");
            VBox holder = new VBox(empty);
            holder.setPadding(new Insets(24));
            holder.setAlignment(Pos.CENTER);
            rows.getChildren().add(holder);
        } else {
            for (var entry : entries) {
                rows.getChildren().add(historyRow(entry, this::rebuildHistoryTable));
            }
        }

        ScrollPane scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(Math.min(280, Math.max(90, entries.size() * 52.0)));
        scroll.getStyleClass().add("inst-scroll");

        historySection.getChildren().addAll(titleRow, header, scroll);
    }

    private Label column(String text, double width) {
        Label l = new Label(text);
        l.getStyleClass().add("history-column");
        if (width > 0) {
            l.setMinWidth(width);
            l.setPrefWidth(width);
            l.setMaxWidth(width);
        }
        return l;
    }

    private Node historyRow(
            com.mclauncher.download.DownloadHistory.Entry entry, Runnable onChanged) {
        Path pathOrNull = null;
        try {
            pathOrNull = Path.of(entry.target());
        } catch (Exception ignored) {
        }
        final Path target = pathOrNull;
        com.mclauncher.mod.ModMeta.Info meta = null;
        if (target != null && Files.isRegularFile(target)) {
            try {
                meta = com.mclauncher.mod.ModMeta.read(target);
            } catch (Exception ignored) {
            }
        }
        String nameText = meta != null && meta.name() != null && !meta.name().isBlank()
                ? meta.name() : (entry.title() == null ? "未命名" : entry.title());

        // 头像：读取 jar 内图标，取不到用首字母
        StackPane avatar = new StackPane();
        avatar.getStyleClass().add("history-icon");
        avatar.setMinSize(28, 28);
        avatar.setPrefSize(28, 28);
        avatar.setMaxSize(28, 28);
        Label initial = new Label(nameText.isEmpty() ? "?"
                : nameText.substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        initial.getStyleClass().add("history-initial");
        avatar.getChildren().add(initial);
        byte[] iconBytes = meta != null && meta.icon() != null && meta.icon().length > 0
                ? meta.icon() : decodeIcon(entry.icon());
        if (iconBytes != null) {
            javafx.scene.image.Image img = new javafx.scene.image.Image(
                    new java.io.ByteArrayInputStream(iconBytes), 28, 28, true, true);
            if (!img.isError()) {
                ImageView view = new ImageView(img);
                view.setFitWidth(28);
                view.setFitHeight(28);
                view.setPreserveRatio(true);
                Rectangle clip = new Rectangle(28, 28);
                clip.setArcWidth(8);
                clip.setArcHeight(8);
                view.setClip(clip);
                avatar.getChildren().add(view);
            }
        }

        Label name = new Label(nameText);
        name.getStyleClass().add("history-name");
        HBox nameBox = new HBox(8, avatar, name);
        nameBox.setAlignment(Pos.CENTER_LEFT);
        if (meta != null && meta.loader() != null && !meta.loader().isBlank()) {
            Label loader = new Label(meta.loader());
            loader.getStyleClass().addAll("mod-tag", "mod-tag-mod-tag-loader");
            nameBox.getChildren().add(loader);
        }
        if (meta != null && meta.version() != null && !meta.version().isBlank()) {
            Label version = new Label(meta.version());
            version.getStyleClass().add("history-version");
            nameBox.getChildren().add(version);
        }
        HBox.setHgrow(nameBox, Priority.ALWAYS);

        Label time = column(entry.time() == null ? "" : entry.time(), 150);
        time.getStyleClass().add("history-meta");
        Label size = column(entry.size() > 0 ? formatSize(entry.size()) : "", 76);
        size.getStyleClass().add("history-meta");

        Button kebab = new Button();
        kebab.getStyleClass().add("row-icon-btn");
        javafx.scene.shape.SVGPath dots = new javafx.scene.shape.SVGPath();
        dots.setContent("M 4 10 h 1.6 M 9.2 10 h 1.6 M 14.4 10 h 1.6");
        dots.getStyleClass().add("row-icon-glyph");
        dots.setStrokeWidth(2.4);
        kebab.setGraphic(dots);
        kebab.setMinWidth(28);

        ContextMenu menu = new ContextMenu();
        MenuItem again = new MenuItem("重新下载");
        again.setOnAction(ev -> {
            com.mclauncher.download.DownloadCenter.start(nameText, "重新下载", task ->
                    com.mclauncher.download.DownloadCenter.downloadAuto(
                            entry.url(), entry.url(), target, task, "ACL/1.0.0"));
            com.mclauncher.ui.Toast.show(this, "已加入下载中心");
        });
        MenuItem open = new MenuItem("打开所在目录");
        open.setOnAction(ev -> {
            try {
                java.awt.Desktop.getDesktop().open(target.getParent().toFile());
            } catch (Exception ignored) {
            }
        });
        MenuItem remove = new MenuItem("从历史移除");
        remove.setOnAction(ev -> {
            com.mclauncher.download.DownloadHistory.remove(entry);
            onChanged.run();
        });
        menu.getItems().addAll(again, open, new SeparatorMenuItem(), remove);
        MenuFx.attach(menu);
        kebab.setOnAction(ev -> menu.show(kebab, javafx.geometry.Side.BOTTOM, 0, 0));

        HBox row = new HBox(12, nameBox, time, size, kebab);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(10));
        row.getStyleClass().add("history-row");
        return row;
    }

    private static byte[] decodeIcon(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            return java.util.Base64.getDecoder().decode(base64);
        } catch (Exception e) {
            return null;
        }
    }

    private static String shortPath(String full) {
        if (full == null) {
            return "";
        }
        if (full.length() <= 58) {
            return full;
        }
        return "…" + full.substring(full.length() - 55);
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0) {
            return "";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / 1048576.0);
    }

    private HBox buildHeader() {
        Button back = new Button("返回");
        back.getStyleClass().add("dl-center-back");
        SVGPath arrow = new SVGPath();
        arrow.setContent("M 9 1 L 3 7 L 9 13");
        arrow.getStyleClass().add("dl-center-back-icon");
        back.setGraphic(arrow);
        back.setOnAction(e -> {
            if (onBack != null) {
                onBack.run();
            }
        });

        Label title = new Label("下载任务");
        title.getStyleClass().add("page-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        countLabel.getStyleClass().add("hint");

        javafx.scene.control.Button history = new javafx.scene.control.Button("历史");
        history.getStyleClass().add("dl-center-back");
        history.setOnAction(e -> toggleHistory());
        HBox header = new HBox(12, back, title, spacer, history, countLabel);
        header.setAlignment(Pos.CENTER_LEFT);
        return header;
    }

    /** 任务卡按 id 复用：状态变化只重排，不重建节点、不重复建图标线程 */
    private final java.util.Map<String, HBox> cardCache = new java.util.HashMap<>();

    private void rebuild() {
        List<TaskItem> items = List.copyOf(DownloadCenter.tasks());
        long queued = items.stream().filter(i -> i.state() == State.QUEUED).count();
        countLabel.setText(items.isEmpty() ? "" :
                DownloadCenter.runningCount() + " 个下载中"
                        + (queued > 0 ? " · " + queued + " 个排队" : "")
                        + " · 共 " + items.size() + " 个任务");
        if (items.isEmpty()) {
            cardCache.clear();
            list.getChildren().clear();
            // 空列表保持干净，不放占位文案
            return;
        }
        java.util.Set<String> alive = new java.util.HashSet<>();
        java.util.List<Node> ordered = new java.util.ArrayList<>();
        java.util.List<Node> created = new java.util.ArrayList<>();
        for (TaskItem item : items) {
            alive.add(item.id());
            HBox card = cardCache.get(item.id());
            if (card == null) {
                card = buildCard(item);
                cardCache.put(item.id(), card);
                created.add(card);
            }
            ordered.add(card);
        }
        cardCache.keySet().removeIf(id -> !alive.contains(id));
        list.getChildren().setAll(ordered);
        if (!created.isEmpty()) {
            CardAnimator.playStaggered(created);
        }
    }

    private HBox buildCard(TaskItem task) {
        StackPane icon = new StackPane();
        icon.getStyleClass().add("dl-task-icon");
        icon.setMinSize(38, 38);
        icon.setPrefSize(38, 38);
        icon.setMaxSize(38, 38);
        Label initial = new Label(task.titleProperty().get().isEmpty() ? "?"
                : task.titleProperty().get().substring(0, 1).toUpperCase(java.util.Locale.ROOT));
        initial.getStyleClass().add("dl-task-icon-letter");
        icon.getChildren().add(initial);

        // 有封面就换成真实图标（异步加载；图标后到时也能补上）
        java.util.function.Consumer<String> applyCover = cover -> {
            if (cover == null || cover.isBlank()) {
                return;
            }
            new Thread(() -> {
                javafx.scene.image.Image img = IconLoader.load(cover);
                if (img == null || img.isError()) {
                    return;
                }
                javafx.application.Platform.runLater(() -> {
                    javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(img);
                    view.setFitWidth(38);
                    view.setFitHeight(38);
                    view.setPreserveRatio(true);
                    javafx.scene.shape.Rectangle clip =
                            new javafx.scene.shape.Rectangle(38, 38);
                    clip.setArcWidth(20);
                    clip.setArcHeight(20);
                    view.setClip(clip);
                    icon.getChildren().setAll(view);
                });
            }, "task-icon").start();
        };
        applyCover.accept(task.iconUrl());
        task.iconUrlProperty().addListener((o, ov, nv) -> applyCover.accept(nv));

        Label title = new Label();
        title.textProperty().bind(task.titleProperty());
        title.getStyleClass().add("dl-task-title");
        Label sub = new Label();
        sub.textProperty().bind(task.subtitleProperty());
        sub.getStyleClass().add("dl-task-sub");

        VBox info = new VBox(3, title, sub);
        info.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(info, Priority.ALWAYS);

        ProgressBar bar = new ProgressBar();
        bar.getStyleClass().add("dl-task-bar");
        bar.setPrefWidth(150);
        bar.setMinWidth(150);
        bar.setMaxWidth(150);
        if (task.progress() < 0 || task.state() == State.QUEUED) {
            bar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        }
        Label speed = new Label();
        speed.getStyleClass().add("dl-task-speed");
        speed.setMinWidth(74);
        speed.setAlignment(Pos.CENTER_RIGHT);
        javafx.scene.layout.VBox barBox = new javafx.scene.layout.VBox(2, bar, speed);
        barBox.setAlignment(Pos.CENTER_RIGHT);
        barBox.setMinWidth(150);

        Label pct = new Label();
        pct.getStyleClass().add("dl-task-pct");
        pct.setMinWidth(48);
        pct.setAlignment(Pos.CENTER_RIGHT);
        pct.setText(format(task));

        ChangeListener<Number> progressListener = (o, ov, nv) -> {
            double p = nv.doubleValue();
            bar.setProgress(p < 0 ? ProgressBar.INDETERMINATE_PROGRESS : p);
            pct.setText(format(task));
        };
        task.progressProperty().addListener(progressListener);
        task.subtitleProperty().addListener((o, ov, nv) -> {
            pct.setText(format(task));
            double r = subtitlePercent(nv);
            if (r >= 0) {
                bar.setProgress(r / 100.0);
            }
        });
        task.stateProperty().addListener((o, ov, nv) -> {
            pct.setText(format(task));
            // 状态变化时同时校正进度条，避免"数字 100% 但条子很短"
            double p = task.progress();
            bar.setProgress(p < 0 ? ProgressBar.INDETERMINATE_PROGRESS : p);
        });

        javafx.animation.Timeline speedTicker = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(
                        javafx.util.Duration.millis(500), e -> {
                            boolean runningHere = task.state() == State.RUNNING;
                            if (!runningHere) {
                                speed.setText("");
                                return;
                            }
                            // 任务自带速度（多线程下载）优先，避免显示全局估算
                            if (!task.speedText().isBlank()) {
                                speed.setText(task.speedText());
                                return;
                            }
                            long running = DownloadCenter.tasks().stream()
                                    .filter(t -> t.state() == State.RUNNING).count();
                            double bps = com.mclauncher.download.SpeedMeter.bytesPerSecond()
                                    / Math.max(1, running);
                            speed.setText(com.mclauncher.download.SpeedMeter.format(bps));
                        }));
        speedTicker.setCycleCount(javafx.animation.Animation.INDEFINITE);
        speedTicker.play();

        Label detail = new Label("详情");
        detail.getStyleClass().add("dl-task-detail");
        detail.setVisible(false);
        detail.setManaged(false);
        detail.setOnMouseClicked(e -> {
            String text = task.errorDetail();
            String summary = task.subtitleProperty().get();
            ErrorDetailsDialog.show(detail, "下载失败", summary, text);
        });
        Button action = new Button();
        action.getStyleClass().add("dl-task-cancel");
        // 按钮宽度按文字自适应，避免"移除"被截成 "…"
        action.setMinWidth(Region.USE_PREF_SIZE);
        action.setTextOverrun(javafx.scene.control.OverrunStyle.CLIP);
        SVGPath closeIcon = new SVGPath();
        closeIcon.setContent("M 1 1 L 9 9 M 9 1 L 1 9");
        closeIcon.getStyleClass().add("dl-task-cancel-icon");
        action.setGraphic(closeIcon);
        action.setText(task.state() == State.RUNNING ? "取消" : "移除");
        action.setOnAction(e -> {
            if (task.state() == State.FAILED) {
                DownloadCenter.retry(task);
                return;
            }
            if (task.state() == State.QUEUED) {
                com.mclauncher.download.DownloadCenter.dismiss(task);
                return;
            }
            if (task.state() == State.RUNNING) {
                task.cancel();
                action.setDisable(true);
                action.setText("已取消");
            } else {
                DownloadCenter.dismiss(task);
            }
        });
        task.stateProperty().addListener((o, ov, nv) -> {
            action.setDisable(false);
            if (nv == State.FAILED) {
                action.setText("重试");
                action.setGraphic(null);
                action.setOnAction(e -> DownloadCenter.retry(task));
                detail.setVisible(true);
                detail.setManaged(true);
                return;
            }
            detail.setVisible(false);
            detail.setManaged(false);
            if (task.state() == State.RUNNING || nv == State.QUEUED) {
                action.setText("取消");
            } else {
                action.setText("移除");
            }
            if (nv == State.QUEUED) {
                bar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
            } else if (nv != State.RUNNING) {
                bar.setProgress(1);
            }
        });

        HBox card = new HBox(12, icon, info, barBox, pct, detail, action);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(12, 14, 12, 14));
        card.getStyleClass().add("dl-task-card");

        // 完成/失败/取消：缩小 + 上移 + 淡出，然后从列表移除
        java.util.concurrent.atomic.AtomicBoolean exitStarted = new java.util.concurrent.atomic.AtomicBoolean();
        task.stateProperty().addListener((o, ov, nv) -> {
            if (nv == State.RUNNING || nv == State.QUEUED) {
                return;
            }
            if (nv == State.FAILED) {
                return;   // 失败卡片保留，等用户"重试"或"移除"
            }
            if (!exitStarted.compareAndSet(false, true)) {
                return;
            }
            javafx.animation.PauseTransition hold =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(500));
            hold.setOnFinished(e -> {
                javafx.animation.FadeTransition fade =
                        new javafx.animation.FadeTransition(javafx.util.Duration.millis(220), card);
                fade.setToValue(0);
                javafx.animation.ScaleTransition shrink =
                        new javafx.animation.ScaleTransition(javafx.util.Duration.millis(220), card);
                shrink.setToX(0.94);
                shrink.setToY(0.94);
                javafx.animation.TranslateTransition lift =
                        new javafx.animation.TranslateTransition(javafx.util.Duration.millis(220), card);
                lift.setByY(-14);
                javafx.animation.ParallelTransition out =
                        new javafx.animation.ParallelTransition(fade, shrink, lift);
                out.setInterpolator(javafx.animation.Interpolator.SPLINE(0.4, 0.0, 0.2, 1.0));
                out.setOnFinished(ev -> com.mclauncher.download.DownloadCenter.dismiss(task));
                out.play();
            });
            hold.play();
        });
        return card;
    }

    /** 从状态栏的 "已完成/总数" 解析百分比；解析不到返回 -1 */
    private static double subtitlePercent(String sub) {
        if (sub == null) {
            return -1;
        }
        var m = java.util.regex.Pattern.compile("(\\d+)/(\\d+)").matcher(sub);
        if (!m.find()) {
            return -1;
        }
        try {
            int done = Integer.parseInt(m.group(1));
            int total = Integer.parseInt(m.group(2));
            return total > 0 ? done * 100.0 / total : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private String format(TaskItem task) {
        State s = task.state();
        if (s == State.QUEUED) {
            return "排队中";
        }
        if (s == State.DONE) {
            return "完成";
        }
        if (s == State.CANCELLED) {
            return "已取消";
        }
        if (s == State.FAILED) {
            return "失败";
        }
        double p = task.progress();
        // 以状态栏里的 "已完成/总数" 为准，避免底层把失败也算进 100%
        String sub = task.subtitleProperty().get();
        if (sub != null) {
            var m = java.util.regex.Pattern.compile("(\\d+)/(\\d+)").matcher(sub);
            if (m.find()) {
                try {
                    int done = Integer.parseInt(m.group(1));
                    int total = Integer.parseInt(m.group(2));
                    if (total > 0 && done < total) {
                        return Math.round(done * 100.0 / total) + "%";
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return p < 0 ? "--" : Math.round(p * 100) + "%";
    }
}
