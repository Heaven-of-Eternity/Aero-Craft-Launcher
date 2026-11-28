package com.mclauncher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * 统一开关控件：30×18 胶囊轨道 + 白色圆钮，取代各处默认 CheckBox。
 *
 * <p>开启：琥珀轨道、圆钮右移；关闭：米灰轨道、圆钮左移。
 * 位移 150ms、ease-out，可随时打断。
 */
public final class ToggleSwitch extends StackPane {

    private static final Interpolator EASE =
            Interpolator.SPLINE(0.22, 0.72, 0.18, 1);

    private final BooleanProperty selected = new SimpleBooleanProperty(false);
    private final Circle knob = new Circle(6.5);
    private final Rectangle track = new Rectangle(30, 18);
    private Runnable onToggle;

    public ToggleSwitch(boolean initial) {
        getStyleClass().add("toggle-switch");
        setMinSize(30, 18);
        setPrefSize(30, 18);
        setMaxSize(30, 18);

        track.setArcWidth(18);
        track.setArcHeight(18);
        track.getStyleClass().add("toggle-track");

        knob.getStyleClass().add("toggle-knob");
        knob.setMouseTransparent(true);
        knob.setTranslateX(initial ? 6 : -6);

        getChildren().addAll(track, knob);
        selected.set(initial);
        getStyleClass().add(initial ? "toggle-on" : "toggle-off");

        setOnMouseClicked(e -> {
            setSelected(!isSelected());
            if (onToggle != null) {
                onToggle.run();
            }
            e.consume();
        });
    }

    public boolean isSelected() {
        return selected.get();
    }

    public void setSelected(boolean value) {
        selected.set(value);
        getStyleClass().removeAll("toggle-on", "toggle-off");
        getStyleClass().add(value ? "toggle-on" : "toggle-off");
        animateKnob(value ? 6 : -6);
    }

    public BooleanProperty selectedProperty() {
        return selected;
    }

    public void setOnToggle(Runnable action) {
        this.onToggle = action;
    }

    private void animateKnob(double target) {
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(150),
                new KeyValue(knob.translateXProperty(), target, EASE)));
        timeline.play();
    }
}
