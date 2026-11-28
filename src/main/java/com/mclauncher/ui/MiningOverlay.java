package com.mclauncher.ui;

import javafx.animation.AnimationTimer;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;

/**
 * 启动过场（PCL 式 2D 简笔画）：用黑曜石一块块搭出下界传送门，
 * 启动完成时传送门被点燃。
 */
public final class MiningOverlay extends StackPane {

    /** 传送门：宽 4 块、高 5 块，共 14 块黑曜石 */
    /** 4×5 传送门框：按"左右对称成对"的顺序出现，保证任何进度下都视觉居中 */
    private static final int[][] FRAME = {
            {1, 4}, {2, 4}, {0, 4}, {3, 4},          // 底：先中间两块，再两侧
            {0, 3}, {3, 3},                          // 左/右（下）
            {0, 2}, {3, 2},                          // 左/右（中）
            {0, 1}, {3, 1},                          // 左/右（上）
            {0, 0}, {3, 0},                          // 顶角
            {1, 0}, {2, 0}                           // 顶边
    };

    private final Canvas canvas = new Canvas(900, 560);
    private final Label title = new Label("正在启动游戏…");
    private final Label percent = new Label("0%");
    private final Button cancel = new Button("取消启动");
    private final List<Spark> sparks = new ArrayList<>();
    /** 底部文字块：与门框共用同一垂直轴线 */
    private VBox textBlock;
    private Runnable onCancel;
    private AnimationTimer timer;
    private long startedAt;
    private double elapsed;
    private double progress;
    private boolean running;
    private boolean finishing;

    /** 点燃时飞散的火花 */
    private static final class Spark {
        double x, y, vx, vy, life, maxLife, size;
        Color color;
    }

    public MiningOverlay(java.nio.file.Path gameDir) {
        getStyleClass().add("mining-overlay");
        setVisible(false);

        canvas.setManaged(false);
        widthProperty().addListener((o, a, b) -> canvas.setWidth(b.doubleValue()));
        heightProperty().addListener((o, a, b) -> canvas.setHeight(b.doubleValue()));

        title.getStyleClass().add("mining-title");
        percent.getStyleClass().add("mining-percent");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> {
            if (onCancel != null) {
                onCancel.run();
            }
        });
        VBox bottom = new VBox(8, title, percent, cancel);
        bottom.setAlignment(javafx.geometry.Pos.CENTER);
        bottom.setMaxHeight(VBox.USE_PREF_SIZE);
        StackPane.setAlignment(bottom, javafx.geometry.Pos.TOP_CENTER);
        StackPane.setMargin(bottom, new javafx.geometry.Insets(0, 0, 0, 0));
        this.textBlock = bottom;
        getChildren().addAll(canvas, bottom);
    }

    public void setOnCancel(Runnable action) {
        this.onCancel = action;
    }

    public boolean isRunning() {
        return running;
    }

    public void start() {
        setVisible(true);
        setManaged(true);
        // 整页缓入：淡入 + 轻微放大 + 高斯模糊收敛
        setOpacity(0);
        setScaleX(0.97);
        setScaleY(0.97);
        javafx.scene.effect.GaussianBlur blur = new javafx.scene.effect.GaussianBlur(8);
        setEffect(blur);
        Timeline enter = new Timeline(
                new KeyFrame(Duration.millis(340),
                        new KeyValue(opacityProperty(), 1,
                                Interpolator.SPLINE(0.16, 0.86, 0.24, 1)),
                        new KeyValue(scaleXProperty(), 1,
                                Interpolator.SPLINE(0.16, 0.86, 0.24, 1)),
                        new KeyValue(scaleYProperty(), 1,
                                Interpolator.SPLINE(0.16, 0.86, 0.24, 1))),
                new KeyFrame(Duration.millis(260),
                        new KeyValue(blur.radiusProperty(), 0,
                                Interpolator.SPLINE(0.22, 0.72, 0.18, 1))));
        enter.setOnFinished(e -> setEffect(null));
        enter.play();
        running = true;
        finishing = false;
        progress = 0;
        elapsed = 0;
        sparks.clear();
        startedAt = System.nanoTime();
        if (timer != null) {
            timer.stop();
        }
        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (!running) {
                    return;
                }
                double t = (now - startedAt) / 1_000_000_000.0;
                elapsed = t;
                double natural = 0.94 * (1 - Math.exp(-t / 26.0));
                if (finishing) {
                    natural = Math.min(1, progress + 0.07);
                }
                progress = Math.max(progress, natural);
                progress = Math.min(progress, finishing ? 1.0 : 0.94);
                updateSparks();
                render();
                int pct = (int) Math.round(progress * 100);
                if (!percent.getText().equals(pct + "%")) {
                    percent.setText(pct + "%");
                }
            }
        };
        timer.start();
    }

    /** 游戏就绪：点亮传送门后再淡出 */
    public void finish() {
        if (!running) {
            return;
        }
        finishing = true;
        percent.setText("100%");
        for (int i = 0; i < 26; i++) {
            spawnSpark();
        }
        PauseTransition hold = new PauseTransition(Duration.millis(520));
        hold.setOnFinished(e -> {
            running = false;
            if (timer != null) {
                timer.stop();
            }
            FadeTransition fade = new FadeTransition(Duration.millis(220), this);
            fade.setToValue(0);
            fade.setOnFinished(ev -> {
                setVisible(false);
                        finishing = false;
                sparks.clear();
            });
            fade.play();
        });
        hold.play();
    }

    public void cancel() {
        running = false;
        finishing = false;
        if (timer != null) {
            timer.stop();
        }
        setVisible(false);
        sparks.clear();
    }

    private void spawnSpark() {
        Spark s = new Spark();
        double cx = canvas.getWidth() / 2;
        double cy = canvas.getHeight() / 2;
        s.x = cx + (Math.random() - 0.5) * 120;
        s.y = cy + (Math.random() - 0.5) * 130;
        s.vx = (Math.random() - 0.5) * 120;
        s.vy = -40 - Math.random() * 120;
        s.maxLife = 0.6 + Math.random() * 0.6;
        s.life = s.maxLife;
        s.size = 2 + Math.random() * 3;
        s.color = Math.random() > 0.4
                ? Color.web("#8B4DD8") : Color.web("#F2C7FF");
        sparks.add(s);
    }

    private void updateSparks() {
        double dt = 1 / 60.0;
        for (Spark s : sparks) {
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.vy += 260 * dt;
            s.life -= dt;
        }
        sparks.removeIf(s -> s.life <= 0);
    }

    private void render() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        g.clearRect(0, 0, w, h);

        // 单块黑曜石尺寸：传送门 4×5 块
        double cell = Math.min(34, Math.min(w, h) / 16);
        double pw = cell * 4;
        double ph = cell * 5;
        // 整组高度 = 门框 + 间距 + 进度条 + 间距 + 文字块（约 120）
        double textH = 118;
        double groupH = ph + 34 + textH;
        double ox = w / 2 - pw / 2;
        double oy = Math.max(24, (h - groupH) / 2);

        double stage = progress * FRAME.length;
        for (int i = 0; i < FRAME.length; i++) {
            int[] pos = FRAME[i];
            double bx = ox + pos[0] * cell;
            double by = oy + pos[1] * cell;
            double appear = Math.max(0, Math.min(1, (stage - i) / 0.75));
            if (appear <= 0) {
                g.setStroke(Color.web("#D9D1C2"));
                g.setLineWidth(1);
                g.strokeRect(bx + 1, by + 1, cell - 2, cell - 2);
                continue;
            }
            // 缓入曲线：先快后慢，带一点上浮
            double eased = 1 - Math.pow(1 - appear, 3);
            g.save();
            g.setGlobalAlpha(eased);
            double scale = 0.9 + 0.1 * eased;
            g.translate(bx + cell / 2, by + cell / 2 + (1 - eased) * 4);
            g.scale(scale, scale);
            drawObsidian(g, -cell / 2, -cell / 2, cell);
            g.restore();
        }

        // 传送门内部
        double ix = ox + cell;
        double iy = oy + cell;
        double iw = cell * 2;
        double ih = cell * 3;
        if (finishing) {
            drawPortal(g, ix, iy, iw, ih, elapsed);
        } else {
            // 未点燃时内部留空（透出主题底色），不再画一块写死的米白
            g.clearRect(ix, iy, iw, ih);
        }

        for (Spark s : sparks) {
            g.setGlobalAlpha(Math.max(0, s.life / s.maxLife));
            g.setFill(s.color);
            g.fillRect(s.x, s.y, s.size, s.size);
        }
        g.setGlobalAlpha(1);

        double barY = oy + ph + 26;
        drawProgress(g, w / 2, barY, pw, progress);
        if (textBlock != null) {
            StackPane.setMargin(textBlock, new javafx.geometry.Insets(
                    Math.round(barY + 18), 0, 0, 0));
        }
    }

    /** 黑曜石方块：深紫黑底 + 少量高光像素 */
    private void drawObsidian(GraphicsContext g, double x, double y, double size) {
        g.setFill(new javafx.scene.paint.LinearGradient(0, 0, 0, 1, true,
                javafx.scene.paint.CycleMethod.NO_CYCLE,
                new javafx.scene.paint.Stop(0, Color.web("#2B2340")),
                new javafx.scene.paint.Stop(1, Color.web("#1B1526"))));
        g.fillRect(x, y, size, size);
        g.setFill(new javafx.scene.paint.LinearGradient(0, 0, 0, 1, true,
                javafx.scene.paint.CycleMethod.NO_CYCLE,
                new javafx.scene.paint.Stop(0, Color.web("#3A3153")),
                new javafx.scene.paint.Stop(1, Color.web("#241E36"))));
        g.fillRect(x + 2, y + 2, size - 4, size - 4);
        g.setFill(Color.web("#3A3153"));
        g.fillRect(x + size * 0.18, y + size * 0.18, size * 0.22, size * 0.22);
        g.fillRect(x + size * 0.55, y + size * 0.5, size * 0.16, size * 0.16);
        g.setFill(Color.web("#6E5A93"));
        g.fillRect(x + size * 0.22, y + size * 0.2, size * 0.08, size * 0.08);
        g.setStroke(Color.web("#191423"));
        g.setLineWidth(1);
        g.strokeRect(x + 0.5, y + 0.5, size - 1, size - 1);
    }

    /** 点燃后的传送门：紫色渐变 + 缓慢流动的亮带 */
    private void drawPortal(GraphicsContext g, double x, double y,
                            double w, double h, double t) {
        g.setFill(new javafx.scene.paint.LinearGradient(0, 0, 0, 1, true,
                javafx.scene.paint.CycleMethod.NO_CYCLE,
                new javafx.scene.paint.Stop(0, Color.web("#8B4DD8")),
                new javafx.scene.paint.Stop(0.5, Color.web("#6A2FB0")),
                new javafx.scene.paint.Stop(1, Color.web("#4A1E86"))));
        g.fillRect(x, y, w, h);
        for (int i = 0; i < 4; i++) {
            double off = ((t * 26 + i * 34) % (h + 30)) - 15;
            g.setGlobalAlpha(0.24);
            g.setFill(Color.web("#E4C7FF"));
            g.fillRect(x + 3, y + off, w - 6, 5);
            g.setGlobalAlpha(1);
        }
        g.setStroke(Color.web("#8B4DD8", 0.85));
        g.setLineWidth(1.6);
        g.strokeRect(x + 0.5, y + 0.5, w - 1, h - 1);
    }

    private void drawProgress(GraphicsContext g, double cx, double y,
                              double width, double progress) {
        double bx = cx - width / 2;
        g.setFill(Color.web("#E3D9C7"));
        g.fillRoundRect(bx, y, width, 5, 2.5, 2.5);
        g.setFill(Color.web("#8B4DD8"));
        g.fillRoundRect(bx, y, width * Math.min(1, progress), 5, 2.5, 2.5);
    }
}
