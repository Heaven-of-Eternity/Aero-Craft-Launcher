package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.paint.Color;

/**
 * 4.3 组合卡片控件之一：统一卡片按钮。
 * 浅色主题：透明底+主蓝描边，hover 变浅蓝底，主操作按钮用强调色（btn-launch 风格）。
 */
public class CardButton extends Button {

    private static final Color WHITE = Color.web("#FFFFFF");
    private static final Color BLUE = Color.web("#3B82F6");
    private static final Color BLUE_LIGHT = Color.web("#EFF6FF");
    private static final Color GREEN = Color.web("#22C55E");
    private static final Color GREEN_DARK = Color.web("#16A34A");
    private static final Color RED = Color.web("#EF4444");
    private static final Color RED_LIGHT = Color.web("#FEE2E2");

    public enum Kind {
        DEFAULT, PRIMARY, SUCCESS, DANGER
    }

    public CardButton(String text) {
        this(text, Kind.DEFAULT);
    }

    public CardButton(String text, Kind kind) {
        super(text);
        getStyleClass().add("card-button");
        if (kind == Kind.DANGER) {
            // 高优先级危险样式类：CSS 中 .card-button.card-button-danger 覆盖 .card-button 的主蓝文字/边框
            getStyleClass().add("card-button-danger");
        }
        setPadding(new Insets(8, 16, 8, 16));
        setBackground(new Background(new BackgroundFill(WHITE, new CornerRadii(8), Insets.EMPTY)));
        setBorder(new javafx.scene.layout.Border(new javafx.scene.layout.BorderStroke(
                kind == Kind.SUCCESS ? GREEN : kind == Kind.DANGER ? RED : BLUE,
                javafx.scene.layout.BorderStrokeStyle.SOLID, new CornerRadii(8),
                new javafx.scene.layout.BorderWidths(1.2))));
        setTextFill(kind == Kind.SUCCESS ? GREEN_DARK : kind == Kind.DANGER ? RED : BLUE);
        setCursor(javafx.scene.Cursor.HAND);

        hoverProperty().addListener((ob, old, hover) -> {
            if (hover) {
                setBackground(new Background(new BackgroundFill(
                        kind == Kind.DANGER ? RED_LIGHT : BLUE_LIGHT,
                        new CornerRadii(8), Insets.EMPTY)));
            } else {
                setBackground(new Background(new BackgroundFill(WHITE, new CornerRadii(8), Insets.EMPTY)));
            }
        });
    }

    /** 绿色主按钮（对应 btn-launch）。 */
    public static CardButton success(String text) {
        CardButton b = new CardButton(text, Kind.SUCCESS);
        b.setBackground(new Background(new BackgroundFill(GREEN, new CornerRadii(8), Insets.EMPTY)));
        b.setTextFill(Color.WHITE);
        return b;
    }
}
