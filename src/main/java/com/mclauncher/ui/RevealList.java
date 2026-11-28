package com.mclauncher.ui;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;

import java.util.List;

/**
 * 列表通用滚动揭示：所有列表（模组、版本、实例、下载任务）共用同一套行为——
 * 平滑滚动 + 进入视口时逐张上浮淡入 + 图标模糊转清晰。
 */
public final class RevealList {

    private static final String REVEALED = "acl.reveal.done";
    private static final String SCHEDULED = "acl.reveal.scheduled";

    private RevealList() {
    }

    /** 给列表装平滑滚动与揭示监听（每个 ScrollPane 只装一次） */
    public static void install(ScrollPane pane, Pane content) {
        if (pane == null || content == null || Boolean.TRUE.equals(pane.getProperties().get("acl.reveal"))) {
            return;
        }
        pane.getProperties().put("acl.reveal", Boolean.TRUE);
        SmoothScroll.install(pane);
        pane.vvalueProperty().addListener((o, a, b) -> revealNow(pane, content));
        pane.viewportBoundsProperty().addListener((o, a, b) -> revealNow(pane, content));
    }

    /** 新建的卡片先置为待揭示状态（透明 + 下移 12px） */
    public static void markPending(List<? extends Node> nodes) {
        for (Node n : nodes) {
            n.getProperties().remove(REVEALED);
            n.setOpacity(0);
            n.setTranslateY(12);
        }
    }

    /** 立即检查视口并把新进入的节点揭示出来（最多 6 个，55ms 错开） */
    public static void revealNow(ScrollPane pane, Pane content) {
        if (pane == null || content == null || Boolean.TRUE.equals(pane.getProperties().get(SCHEDULED))) {
            return;
        }
        pane.getProperties().put(SCHEDULED, Boolean.TRUE);
        Platform.runLater(() -> {
            try {
                double viewH = pane.getViewportBounds().getHeight();
                List<Node> children = content.getChildrenUnmodifiable();
                if (viewH <= 0 || children.isEmpty()) {
                    revealAll(children);
                    return;
                }
                double contentH = Math.max(content.getHeight(), content.getBoundsInLocal().getHeight());
                double scrollable = Math.max(0, contentH - viewH);
                double top = Math.min(1, Math.max(0, pane.getVvalue())) * scrollable;

                int shown = 0;
                int hidden = 0;
                for (Node card : children) {
                    if (card.getProperties().containsKey(REVEALED)) {
                        continue;
                    }
                    double y = card.getBoundsInParent().getMinY();
                    double h = card.getBoundsInParent().getHeight();
                    // 还没完成布局（高度为 0）时不要判定为“不可见”，否则会永远停在透明状态
                    if (h <= 0) {
                        hidden++;
                        continue;
                    }
                    if (y + h < top - 30 || y > top + viewH + 30) {
                        hidden++;
                        continue;
                    }
                    card.getProperties().put(REVEALED, Boolean.TRUE);
                    CardAnimator.revealCard(card, findIcon(card), shown * 55.0);
                    if (++shown >= 6) {
                        break;
                    }
                }
                // 一个都没揭示出来：说明布局还没稳定，下一帧再试；连续失败则直接全显，避免"隐身"
                if (shown == 0 && hidden > 0) {
                    int retry = (int) pane.getProperties().getOrDefault("acl.reveal.retry", 0);
                    if (retry < 3) {
                        pane.getProperties().put("acl.reveal.retry", retry + 1);
                        Platform.runLater(() -> revealNow(pane, content));
                    } else {
                        pane.getProperties().put("acl.reveal.retry", 0);
                        revealAll(children);
                    }
                } else if (shown > 0) {
                    pane.getProperties().put("acl.reveal.retry", 0);
                }
            } finally {
                pane.getProperties().remove(SCHEDULED);
            }
        });
    }

    /** 直接全部显示（兜底路径：不播动画，只保证可见） */
    private static void revealAll(List<Node> children) {
        for (Node n : children) {
            n.setOpacity(1);
            n.setTranslateY(0);
            n.getProperties().put(REVEALED, Boolean.TRUE);
        }
    }

    /** 递归找出卡片里的第一个 ImageView，作为模糊转清晰的目标 */
    private static ImageView findIcon(Node node) {
        if (node instanceof ImageView iv) {
            return iv;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                ImageView found = findIcon(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
