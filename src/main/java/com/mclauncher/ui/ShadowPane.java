package com.mclauncher.ui;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * 4.3 组合卡片控件之一：统一圆角卡片容器。
 * 全局取消卡片阴影：仅保留圆角背景 + 内容裁剪层，视觉由 theme.css 白底圆角承担。
 */
public class ShadowPane extends StackPane {

    private static final Color CARD_BG = Color.web("#FFFFFF");
    private static final Color BORDER = Color.web("#E2E8F0");

    public ShadowPane(Node content) {
        getStyleClass().add("shadow-pane");
        setMinSize(0, 0);

        // 全局取消卡片阴影：不再设置任何 effect

        // 内部裁剪层：负责圆角裁剪内容，防止内容溢出圆角；effect 由外层本节点承担，互不干扰
        StackPane body = new StackPane();
        Rectangle clipRect = new Rectangle();
        clipRect.setArcWidth(10);
        clipRect.setArcHeight(10);
        // 裁剪区域必须跟随内部层实际尺寸，否则默认 0x0 会把整张卡片裁掉
        clipRect.widthProperty().bind(body.widthProperty());
        clipRect.heightProperty().bind(body.heightProperty());
        body.setClip(clipRect);

        Rectangle bg = new Rectangle();
        bg.setFill(CARD_BG);
        bg.widthProperty().bind(body.widthProperty());
        bg.heightProperty().bind(body.heightProperty());
        bg.setArcWidth(10);
        bg.setArcHeight(10);
        // 装饰背景不参与布局：避免非 resizable 节点高度绑定父容器后，
        // 在 StackPane pref 计算中形成“高度→pref→高度”每帧 +padding 的自我放大循环
        bg.setManaged(false);

        body.getChildren().addAll(bg, content);
        // 背景在内容之下，内容不可裁剪时保持阴影可见
        bg.toBack();
        if (content != null) {
            content.setStyle("-fx-background-color: transparent;");
        }
        getChildren().add(body);
    }

    /** 返回内部内容层（StackPane，children[0]=圆角背景 Rectangle，children[1]=内容）。 */
    public StackPane getContent() {
        return (StackPane) getChildren().get(0);
    }

    /** 生成带标题的卡片。 */
    public static ShadowPane titled(String title, Node content) {
        Label head = new Label(title);
        head.getStyleClass().add("card-title");
        VBox box = new VBox(8, head, content);
        return new ShadowPane(box);
    }

    /** 边框颜色（供 hover 高亮使用）。 */
    public static Color borderColor() {
        return BORDER;
    }
}
