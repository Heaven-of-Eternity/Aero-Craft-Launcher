package com.mclauncher.ui;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.StrokeLineCap;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 模组浏览页卡片与翻页区动效工具类。
 * <p>
 * 全部动画仅使用 JavaFX {@link Timeline} / {@link ParallelTransition} / {@link SequentialTransition}，
 * 且只动画化 translateX/Y、scaleX/Y、opacity 与背景 fill（fill 动画通过插值 double 进度逐帧
 * 重算 {@link Background} 实现），保证 60fps；禁止动画化 width/height/padding。
 * <p>
 * 所有方法遵守「减少动效」全局开关：{@link #REDUCED} 为 true 时直接写入终态、不做时间动画。
 * 每个动画对象都存于节点 properties，可由 {@link #cancelListAnimations(Region)} 统一 stop 并清理，
 * 避免 cell 回收 / 列表清空 / 再次查询时旧动画作用到复用节点。
 *
 * <h3>参数常量区</h3>
 * <ul>
 *   <li>入场：{@link #ENTRY_CONTAINER_FADE} 80ms 容器淡入；单卡 220ms EASE_OUT；交错 35ms/张，
 *       最多累加到 8 张，第 9 张起固定 280ms。</li>
 *   <li>hover：进 120ms / 出 160ms，translateY -2，背景 #FFFFFF→#FCFCFD，描边 #E6E8EB→#D8DCE2。</li>
 *   <li>按下：scale 0.985 90ms；释放回弹 1.0 140ms EASE_OUT。</li>
 *   <li>选中：背景 #F2F6FF 220ms；右侧箭头若有则 x +3 后回位。</li>
 *   <li>下载按钮：hover 背景 #F3F5F8 120ms；按下 scale 0.97；进度环 300ms 线性插值；
 *       完成变绿 #16A34A 并 1.05 缩放 160ms 回落。</li>
 *   <li>分类胶囊：指示块 x/宽度 180ms EASE_OUT 滑动（宽度用 scaleX 模拟，避免动画化 width）。</li>
 *   <li>页码 hover：背景淡入 100ms。</li>
 *   <li>滚动：停止 120ms 后仅对可视区新增（未入场）卡片补播一次。</li>
 * </ul>
 */
public final class CardAnimator {

    // ==================== 参数常量区 ====================

    // ---- 列表入场（每次查询返回 / 翻页 / 切分类） ----
    /** 整组容器先淡入的时长 */
    public static final Duration ENTRY_CONTAINER_FADE = Duration.millis(60);
    /** 单卡入场时长 */
    public static final Duration ENTRY_DURATION = Duration.millis(240);
    /** 入场水平起始位移：从右侧滑入 */
    public static final double ENTRY_FROM_X = 22;
    /** 入场起始缩放：由大收小到 1.0（文字在收尾时最清晰） */
    public static final double ENTRY_FROM_SCALE = 1.04;
    /** 单卡入场缓动 */
    public static final Interpolator ENTRY_EASE = Interpolator.EASE_BOTH;
    /** 交错步长：按可见序号每张延迟 */
    public static final Duration ENTRY_STAGGER_STEP = Duration.millis(26);
    /** 交错最多累加的卡片数（第 9 张起固定延迟） */
    public static final int ENTRY_MAX_STAGGERED = 12;
    /** 入场起始透明度 */
    public static final double ENTRY_FROM_OPACITY = 0.0;
    /** 入场起始纵向位移（px） */
    public static final double ENTRY_FROM_Y = 12.0;

    // ---- 卡片 hover ----
    /** hover 进入时长 */
    public static final Duration HOVER_IN = Duration.millis(120);
    /** hover 离开时长 */
    public static final Duration HOVER_OUT = Duration.millis(160);
    /** hover 上浮位移（px，负为向上） */
    public static final double HOVER_DY = -1.0;
    /** 卡片基础背景 */
    public static final Color CARD_BG = Color.web("#FFFFFF");
    /** 卡片 hover 背景 */
    public static final Color CARD_HOVER_BG = Color.web("#FCFCFD");
    /** 卡片基础描边 */
    public static final Color CARD_BORDER = Color.web("#E6E8EB");
    /** 卡片 hover 描边 */
    public static final Color CARD_HOVER_BORDER = Color.web("#D8DCE2");
    /** 卡片圆角 */
    public static final CornerRadii RADIUS_CARD = new CornerRadii(12);
    /** 描边宽度（px） */
    public static final double CARD_BORDER_WIDTH = 1.0;

    // ---- 卡片按下 / 释放 ----
    /** 按下时长 */
    public static final Duration PRESS_DOWN = Duration.millis(90);
    /** 释放回弹时长 */
    public static final Duration PRESS_RELEASE = Duration.millis(140);
    /** 按下缩放 */
    public static final double PRESS_SCALE = 0.98;

    // ---- 卡片选中 ----
    /** 选中背景过渡时长 */
    public static final Duration SELECT_DURATION = Duration.millis(220);
    /** 选中背景 */
    public static final Color CARD_SELECTED_BG = Color.web("#F2F6FF");
    /** 右侧箭头位移（px，+3 后回位） */
    public static final double SELECT_ARROW_SHIFT = 3.0;

    // ---- 下载按钮 ----
    /** 下载按钮 hover 时长 */
    public static final Duration DL_HOVER = Duration.millis(120);
    /** 下载按钮基础背景 */
    public static final Color DL_BG = Color.web("#F0F4F8");
    /** 下载按钮 hover 背景 */
    public static final Color DL_HOVER_BG = Color.web("#F3F5F8");
    /** 下载按钮按下缩放 */
    public static final double DL_PRESS_SCALE = 0.97;
    /** 下载按钮按下时长 */
    public static final Duration DL_PRESS_DOWN = Duration.millis(90);
    /** 下载按钮释放时长 */
    public static final Duration DL_PRESS_RELEASE = Duration.millis(140);
    /** 进度环颜色（跟随主题强调色） */
    public static final Color DL_RING_COLOR = Color.web("#4C8DFF");
    /** 进度环外半径（px） */
    public static final double DL_RING_RADIUS = 7.0;
    /** 进度变化追上真实值的动画时长（线性插值） */
    public static final Duration DL_PROGRESS_STEP = Duration.millis(300);
    /** 完成脉冲缩放时长 */
    public static final Duration DL_DONE_PULSE = Duration.millis(160);
    /** 完成脉冲缩放峰值 */
    public static final double DL_DONE_SCALE = 1.05;
    /** 完成变绿颜色 */
    public static final Color DL_DONE_GREEN = Color.web("#16A34A");
    /** 按钮圆角 */
    public static final CornerRadii RADIUS_BTN = new CornerRadii(8);

    // ---- 分类胶囊 ----
    /** 胶囊指示块滑动时长 */
    public static final Duration CAPSULE_SLIDE = Duration.millis(180);
    /** 胶囊指示块颜色 */
    public static final Color CAPSULE_COLOR = Color.web("#4C8DFF");
    /** 胶囊指示块高度（px） */
    public static final double CAPSULE_HEIGHT = 3.0;

    // ---- 页码 hover ----
    /** 页码按钮 hover 背景淡入时长 */
    public static final Duration PAGE_HOVER = Duration.millis(100);
    /** 页码 hover 背景 */
    public static final Color PAGER_HOVER_BG = Color.rgb(90, 110, 130, 0.08);

    // ---- 滚动 ----
    /** 滚动停止后补播的等待时长 */
    public static final Duration SCROLL_SETTLE = Duration.millis(120);

    // ==================== 内部状态 ====================

    /** 减少动效开关：true 时所有动画直接写终态（时长归零） */
    private static volatile boolean REDUCED = false;

    /** 动画句柄在节点 properties 中的 key */
    private static final Object K_ENTRY = "acl.entry";
    private static final Object K_HOVER_BG = "acl.hoverBg";
    private static final Object K_HOVER_MOVE = "acl.hoverMove";
    private static final Object K_PRESS = "acl.press";
    private static final Object K_SCROLL = "acl.scroll";
    private static final Object K_ARROW = "acl.arrow";
    private static final Object K_DL_BG = "acl.dlBg";
    private static final Object K_RING = "acl.ring";
    private static final Object K_PROGRESS = "acl.progressAnim";

    /** 已入场条目 id（会话级，滚动补播只播一次的判据） */
    private static final Set<String> ENTERED_KEYS =
            Collections.synchronizedSet(new LinkedHashSet<>());

    private CardAnimator() {
    }

    // ==================== 减少动效开关 ====================

    public static void setReducedMotion(boolean reduced) {
        REDUCED = reduced;
    }

    public static boolean isReducedMotion() {
        return REDUCED;
    }

    // ==================== 列表入场（交错） ====================




    /**
     * 逐张弹出：单个 Timeline 驱动所有行（Timeline 不依赖节点是否已进入场景，最稳）。
     * 每行从右侧 56px、缩放 0.9、模糊 8 起，按 70ms 交错落位。
     */
    public static void playStaggered(List<? extends Node> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (REDUCED) {
            return;
        }
        // 规范：入场快起轻收、可打断、逐个错峰（45ms），不再用整段关键帧 Timeline
        int index = 0;
        for (Node row : rows) {
            int i = index++;
            cancelListAnimations(row instanceof Region region ? region : null);
            row.setOpacity(0);
            row.setTranslateY(9);
            javafx.animation.PauseTransition delay = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(Math.min(i, 10) * 55));
            delay.setOnFinished(e -> Motion.fadeInUp(row));
            delay.play();
        }
    }


    /**
     * 整组入场：容器先 80ms 淡入，随后每张卡按可见序号 35ms 交错入场
     * （最多累加到 8 张，第 9 张起固定 280ms），opacity 0→1 + translateY 8→0，220ms EASE_OUT。
     * 动画句柄存于 container properties（K_ENTRY），可由 {@link #cancelListAnimations(Region)} 取消。
     *
     * @return 正在播放的动画（reduced 时返回 null）
     */
    public static Animation playListEntrance(Region container, List<? extends Node> cards) {
        if (container != null) {
            container.setOpacity(1.0);
        }
        Motion.popInRows(cards);
        return null;
    }


    /** 取消列表及其所有子节点的动画并复位终态（列表清空 / 再次查询 / 切源时调用） */
    public static void cancelListAnimations(Region list) {
        Animation entry = (Animation) list.getProperties().remove(K_ENTRY);
        if (entry != null) {
            entry.stop();
        }
        if (list instanceof VBox vb) {
            for (Node n : vb.getChildren()) {
                resetNode(n);
            }
        }
    }

    /** 取消单个节点的全部动效并复位位移 / 缩放 / 透明度（避免旧动画作用到复用节点） */
    public static void resetNode(Node n) {
        for (Object k : new Object[]{K_HOVER_BG, K_HOVER_MOVE, K_PRESS, K_SCROLL, K_ARROW}) {
            Animation a = (Animation) n.getProperties().remove(k);
            if (a != null) {
                a.stop();
            }
        }
        n.setOpacity(1.0);
        n.setTranslateX(0);
        n.setTranslateY(0);
        n.setScaleX(1.0);
        n.setScaleY(1.0);
        if (n instanceof Region r && r.getStyleClass().contains("res-card")) {
            r.setBackground(new Background(new BackgroundFill(CARD_BG, RADIUS_CARD, Insets.EMPTY)));
        }
    }

    // ==================== 卡片 hover ====================

    /** 卡片 hover 进入：translateY 0→-2 + 背景 #FFFFFF→#FCFCFD + 描边 #E6E8EB→#D8DCE2，120ms */
    public static void playCardHoverEnter(Region card) {
        if (REDUCED) {
            card.setTranslateY(HOVER_DY);
            applyBackground(card, CARD_HOVER_BG, CARD_HOVER_BORDER, RADIUS_CARD);
            return;
        }
        cancelPropAnim(card, K_HOVER_BG);
        cancelPropAnim(card, K_HOVER_MOVE);
        animateBackground(card, CARD_BG, CARD_HOVER_BG,
                Color.TRANSPARENT, CARD_HOVER_BORDER,
                HOVER_IN, ENTRY_EASE, K_HOVER_BG);
        Timeline mv = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(card.translateYProperty(), card.getTranslateY(), ENTRY_EASE)),
                new KeyFrame(HOVER_IN,
                        new KeyValue(card.translateYProperty(), HOVER_DY, ENTRY_EASE)));
        mv.setOnFinished(e -> card.getProperties().remove(K_HOVER_MOVE));
        card.getProperties().put(K_HOVER_MOVE, mv);
        mv.play();
    }

    /** 卡片 hover 离开：translateY -2→0 + 背景/描边回基础态，160ms */
    public static void playCardHoverExit(Region card) {
        if (REDUCED) {
            card.setTranslateY(0);
            applyBackground(card, CARD_BG, Color.TRANSPARENT, RADIUS_CARD);
            return;
        }
        cancelPropAnim(card, K_HOVER_BG);
        cancelPropAnim(card, K_HOVER_MOVE);
        animateBackground(card, CARD_HOVER_BG, CARD_BG,
                CARD_HOVER_BORDER, Color.TRANSPARENT,
                HOVER_OUT, ENTRY_EASE, K_HOVER_BG);
        Timeline mv = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(card.translateYProperty(), card.getTranslateY(), ENTRY_EASE)),
                new KeyFrame(HOVER_OUT,
                        new KeyValue(card.translateYProperty(), 0, ENTRY_EASE)));
        mv.setOnFinished(e -> card.getProperties().remove(K_HOVER_MOVE));
        card.getProperties().put(K_HOVER_MOVE, mv);
        mv.play();
    }

    // ==================== 卡片按下 / 释放 ====================

    /** 卡片按下：scale 1→0.985，90ms */
    public static void playCardPress(Node card) {
        scaleTo(card, PRESS_SCALE, PRESS_DOWN, ENTRY_EASE, K_PRESS);
    }

    /** 卡片释放：回弹 scale→1.0，140ms EASE_OUT */
    public static void playCardRelease(Node card) {
        scaleTo(card, 1.0, PRESS_RELEASE, ENTRY_EASE, K_PRESS);
    }

    /** 为卡片绑定 hover 与按下反馈（buildCard 接入点） */
    public static void attachCardFx(Region card) {
        card.hoverProperty().addListener((o, ov, hovering) -> {
            if (hovering) {
                playCardHoverEnter(card);
            } else {
                playCardHoverExit(card);
            }
        });
        card.pressedProperty().addListener((o, ov, pressed) -> {
            if (pressed) {
                playCardPress(card);
            } else {
                playCardRelease(card);
            }
        });
    }

    // ==================== 卡片选中 ====================

    /**
     * 卡片选中：背景过渡 #F2F6FF，220ms；右侧箭头若存在则 x +3 后回位。
     * 模组浏览页当前无选中交互，此方法供有箭头/选中态的列表复用。
     */
    public static void playCardSelected(Region card, Node arrowOrNull) {
        if (REDUCED) {
            applyBackground(card, CARD_SELECTED_BG, Color.TRANSPARENT, RADIUS_CARD);
            if (arrowOrNull != null) {
                arrowOrNull.setTranslateX(0);
            }
            return;
        }
        cancelPropAnim(card, K_HOVER_BG);
        animateBackground(card, CARD_BG, CARD_SELECTED_BG,
                Color.TRANSPARENT, Color.TRANSPARENT,
                SELECT_DURATION, ENTRY_EASE, K_HOVER_BG);
        if (arrowOrNull != null) {
            cancelPropAnim(arrowOrNull, K_ARROW);
            Timeline tl = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(arrowOrNull.translateXProperty(),
                                    arrowOrNull.getTranslateX(), ENTRY_EASE)),
                    new KeyFrame(SELECT_DURATION,
                            new KeyValue(arrowOrNull.translateXProperty(),
                                    SELECT_ARROW_SHIFT, ENTRY_EASE)),
                    new KeyFrame(SELECT_DURATION.add(SELECT_DURATION),
                            new KeyValue(arrowOrNull.translateXProperty(), 0, ENTRY_EASE)));
            tl.setOnFinished(e -> arrowOrNull.getProperties().remove(K_ARROW));
            arrowOrNull.getProperties().put(K_ARROW, tl);
            tl.play();
        }
    }

    // ==================== 下载按钮反馈 ====================

    /** 为下载按钮绑定 hover（背景 #F3F5F8 120ms）与按下（scale 0.97）反馈 */
    public static void attachDownloadFx(Button btn) {
        btn.hoverProperty().addListener((o, ov, hovering) -> {
            if (hovering) {
                animateBackground(btn, DL_BG, DL_HOVER_BG,
                        Color.TRANSPARENT, Color.TRANSPARENT,
                        DL_HOVER, ENTRY_EASE, K_DL_BG);
            } else {
                animateBackground(btn, DL_HOVER_BG, DL_BG,
                        Color.TRANSPARENT, Color.TRANSPARENT,
                        DL_HOVER, ENTRY_EASE, K_DL_BG);
            }
        });
        btn.pressedProperty().addListener((o, ov, pressed) -> {
            if (pressed) {
                scaleTo(btn, DL_PRESS_SCALE, DL_PRESS_DOWN, ENTRY_EASE, K_PRESS);
            } else {
                scaleTo(btn, 1.0, DL_PRESS_RELEASE, ENTRY_EASE, K_PRESS);
            }
        });
    }

    /** 下载中：在按钮左侧显示进度环（Arc 描边），替换原有图标区 */
    public static void showProgressRing(Button btn) {
        Arc ring = new Arc(DL_RING_RADIUS, DL_RING_RADIUS,
                DL_RING_RADIUS - 1.0, DL_RING_RADIUS - 1.0, 90, 0);
        ring.setStroke(DL_RING_COLOR);
        ring.setStrokeWidth(2.5);
        ring.setStrokeLineCap(StrokeLineCap.ROUND);
        ring.setFill(Color.TRANSPARENT);
        StackPane pane = new StackPane(ring);
        pane.setPrefSize(DL_RING_RADIUS * 2, DL_RING_RADIUS * 2);
        btn.setGraphic(pane);
        btn.getProperties().put(K_RING, ring);
    }

    /** 进度变化：以 300ms 线性插值追上真实值（弧角度 = 进度 × 360°） */
    public static void updateDownloadProgress(Button btn, double frac) {
        Arc ring = (Arc) btn.getProperties().get(K_RING);
        if (ring == null) {
            return;
        }
        double target = Math.max(0, Math.min(1, frac)) * 360.0;
        cancelPropAnim(btn, K_PROGRESS);
        if (REDUCED) {
            ring.setLength(target);
            return;
        }
        DoubleProperty p = new SimpleDoubleProperty(ring.getLength());
        p.addListener((o, ov, nv) -> ring.setLength(nv.doubleValue()));
        Timeline tl = new Timeline(new KeyFrame(DL_PROGRESS_STEP,
                new KeyValue(p, target, Interpolator.LINEAR)));
        tl.setOnFinished(e -> btn.getProperties().remove(K_PROGRESS));
        btn.getProperties().put(K_PROGRESS, tl);
        tl.play();
    }

    /** 下载完成：移除进度环、文字变绿、1.05 缩放一次（160ms）再回落 */
    public static void finishDownloadFx(Button btn) {
        btn.setGraphic(null);
        btn.getProperties().remove(K_RING);
        cancelPropAnim(btn, K_PROGRESS);
        btn.setTextFill(DL_DONE_GREEN);
        if (REDUCED) {
            btn.setScaleX(1.0);
            btn.setScaleY(1.0);
            return;
        }
        cancelPropAnim(btn, K_PRESS);
        SequentialTransition st = new SequentialTransition(
                scaleTimeline(btn, DL_DONE_SCALE, DL_DONE_PULSE, ENTRY_EASE),
                scaleTimeline(btn, 1.0, DL_DONE_PULSE, ENTRY_EASE));
        btn.getProperties().put(K_PRESS, st);
        st.play();
    }

    /** 下载失败 / 重试：移除进度环、恢复文字色与缩放 */
    public static void resetDownloadFx(Button btn) {
        btn.setGraphic(null);
        btn.getProperties().remove(K_RING);
        cancelPropAnim(btn, K_PROGRESS);
        cancelPropAnim(btn, K_PRESS);
        btn.setTextFill(null); // 恢复 CSS 文字色
        btn.setScaleX(1.0);
        btn.setScaleY(1.0);
    }

    // ==================== 分类胶囊滑动 ====================

    /**
     * 分类胶囊选中滑动：指示块 translateX 定位 + scaleX 模拟宽度变化，180ms EASE_OUT。
     * 指示块与目标按钮须位于同一 StackPane（均 BOTTOM_LEFT 对齐），baselineWidth 为首个按钮宽度。
     * 布局未就绪（首次显示）时直接定位不做动画。
     */
    public static void slideCapsule(Region indicator, Button target, double baselineWidth) {
        double w = target.getBoundsInParent().getWidth();
        boolean ready = w > 0;
        double toX = target.getBoundsInParent().getMinX() + (w - baselineWidth) / 2.0;
        double toScale = baselineWidth > 0 ? w / baselineWidth : 1.0;
        if (REDUCED || !ready || indicator.getWidth() <= 0) {
            if (ready) {
                if (baselineWidth > 0) {
                    indicator.setPrefWidth(baselineWidth);
                }
                indicator.setOpacity(1.0);
                indicator.setTranslateX(toX);
                indicator.setScaleX(toScale);
            } else {
                // 布局未完成：等下一帧再直接定位（首屏不播滑动）
                Platform.runLater(() -> {
                    double w2 = target.getBoundsInParent().getWidth();
                    if (w2 > 0) {
                        if (baselineWidth > 0) {
                            indicator.setMaxWidth(baselineWidth);
                            indicator.setPrefWidth(baselineWidth);
                        }
                        indicator.setOpacity(1.0);
                        indicator.setTranslateX(target.getBoundsInParent().getMinX()
                                + (w2 - baselineWidth) / 2.0);
                        indicator.setScaleX(baselineWidth > 0 ? w2 / baselineWidth : 1.0);
                    }
                });
            }
            return;
        }
        cancelPropAnim(indicator, K_HOVER_MOVE);
        Timeline tl = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(indicator.translateXProperty(),
                                indicator.getTranslateX(), ENTRY_EASE),
                        new KeyValue(indicator.scaleXProperty(),
                                indicator.getScaleX(), ENTRY_EASE)),
                new KeyFrame(CAPSULE_SLIDE,
                        new KeyValue(indicator.translateXProperty(), toX, ENTRY_EASE),
                        new KeyValue(indicator.scaleXProperty(), toScale, ENTRY_EASE)));
        tl.setOnFinished(e -> indicator.getProperties().remove(K_HOVER_MOVE));
        indicator.getProperties().put(K_HOVER_MOVE, tl);
        tl.play();
    }

    // ==================== 页码 hover ====================

    /** 页码按钮 hover：背景 rgba(90,110,130,0.08) 淡入 100ms */
    public static void attachPagerHoverFx(Button btn) {
        btn.hoverProperty().addListener((o, ov, hovering) -> {
            if (hovering) {
                animateBackground(btn, Color.TRANSPARENT, PAGER_HOVER_BG,
                        Color.TRANSPARENT, Color.TRANSPARENT,
                        PAGE_HOVER, ENTRY_EASE, K_DL_BG);
            } else {
                animateBackground(btn, PAGER_HOVER_BG, Color.TRANSPARENT,
                        Color.TRANSPARENT, Color.TRANSPARENT,
                        PAGE_HOVER, ENTRY_EASE, K_DL_BG);
            }
        });
    }

    // ==================== 滚动只播一次 ====================

    /** 标记条目已入场（会话级，滚动补播不重放） */
    public static void markEntered(String key) {
        if (key != null) {
            ENTERED_KEYS.add(key);
        }
    }

    /** 条目是否已入场 */
    public static boolean isEntered(String key) {
        return key != null && ENTERED_KEYS.contains(key);
    }

    /** 清空已入场记录（新会话 / 需要全部重播时调用） */
    public static void clearEntered() {
        ENTERED_KEYS.clear();
    }

    /** 滚动补播：单卡入场（无交错延迟），220ms EASE_OUT */
    /**
     * 滚动进入视口时的揭示动画：卡片上移淡入 + 图标由模糊转清晰。
     * 模糊只作用在 56px 的小图标上、且动画结束后立刻移除 effect，
     * 不会像整页模糊那样持续占用 GPU。
     */
    public static void revealCard(Node card, ImageView icon, double delayMs) {
        playScrollEntrance(card);
        if (REDUCED || icon == null) {
            return;
        }
        GaussianBlur blur = new GaussianBlur(9);
        icon.setEffect(blur);
        Timeline t = new Timeline(new KeyFrame(Duration.millis(520),
                new KeyValue(blur.radiusProperty(), 0, Interpolator.EASE_BOTH)));
        t.setDelay(Duration.millis(delayMs));
        t.setOnFinished(e -> icon.setEffect(null));
        t.play();
    }

    public static void playScrollEntrance(Node card) {
        if (REDUCED) {
            card.setOpacity(1.0);
            card.setTranslateY(0);
            return;
        }
        cancelPropAnim(card, K_SCROLL);
        card.setOpacity(ENTRY_FROM_OPACITY);
        card.setTranslateY(ENTRY_FROM_Y);
        ParallelTransition pt = new ParallelTransition(card,
                new Timeline(new KeyFrame(ENTRY_DURATION,
                        new KeyValue(card.opacityProperty(), 1.0, ENTRY_EASE))),
                new Timeline(new KeyFrame(ENTRY_DURATION,
                        new KeyValue(card.translateYProperty(), 0, ENTRY_EASE))));
        pt.setOnFinished(e -> card.getProperties().remove(K_SCROLL));
        card.getProperties().put(K_SCROLL, pt);
        pt.play();
    }

    // ==================== 内部工具 ====================

    /** 背景 fill 动画：进度 0→1 逐帧重算 Background（可含描边层），返回并存入节点 properties */
    private static void animateBackground(Region n,
                                          Color fill0, Color fill1,
                                          Color border0, Color border1,
                                          Duration d, Interpolator ip, Object key) {
        cancelPropAnim(n, key);
        DoubleProperty p = new SimpleDoubleProperty(0);
        p.addListener((o, ov, nv) -> {
            double t = nv.doubleValue();
            Color fill = lerp(fill0, fill1, t);
            Color border = border0 == null ? null : lerp(border0, border1, t);
            applyBackground(n, fill, border, n instanceof Button ? RADIUS_BTN : RADIUS_CARD);
        });
        Timeline tl = new Timeline(new KeyFrame(d, new KeyValue(p, 1.0, ip)));
        tl.setOnFinished(e -> n.getProperties().remove(key));
        n.getProperties().put(key, tl);
        tl.play();
    }

    /** 直接写入背景终态（reduced 模式用） */
    private static void applyBackground(Region n, Color fill, Color border, CornerRadii radius) {
        if (border == null || border.getOpacity() <= 0.0) {
            n.setBackground(new Background(new BackgroundFill(fill, radius, Insets.EMPTY)));
        } else {
            double r = Math.max(0, radius.getTopLeftHorizontalRadius() - CARD_BORDER_WIDTH);
            n.setBackground(new Background(
                    new BackgroundFill(border, radius, Insets.EMPTY),
                    new BackgroundFill(fill, new CornerRadii(r), new Insets(CARD_BORDER_WIDTH))));
        }
    }

    /** 线性插值颜色 */
    private static Color lerp(Color a, Color b, double t) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return Color.color(
                a.getRed() + (b.getRed() - a.getRed()) * t,
                a.getGreen() + (b.getGreen() - a.getGreen()) * t,
                a.getBlue() + (b.getBlue() - a.getBlue()) * t,
                a.getOpacity() + (b.getOpacity() - a.getOpacity()) * t);
    }

    /** 缩放动画（用于按下 / 释放 / 完成脉冲） */
    private static void scaleTo(Node n, double to, Duration d, Interpolator ip, Object key) {
        cancelPropAnim(n, key);
        if (REDUCED) {
            n.setScaleX(to);
            n.setScaleY(to);
            return;
        }
        Timeline tl = scaleTimeline(n, to, d, ip);
        tl.setOnFinished(e -> n.getProperties().remove(key));
        n.getProperties().put(key, tl);
        tl.play();
    }

    private static Timeline scaleTimeline(Node n, double to, Duration d, Interpolator ip) {
        return new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(n.scaleXProperty(), n.getScaleX(), ip),
                        new KeyValue(n.scaleYProperty(), n.getScaleY(), ip)),
                new KeyFrame(d,
                        new KeyValue(n.scaleXProperty(), to, ip),
                        new KeyValue(n.scaleYProperty(), to, ip)));
    }

    private static void cancelPropAnim(Node n, Object key) {
        Animation a = (Animation) n.getProperties().get(key);
        if (a != null) {
            a.stop();
            n.getProperties().remove(key);
        }
    }
}
