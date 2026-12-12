package com.mclauncher.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 导航滑块几何保护：NaN/Inf 必须被判为非有限，交给直接吸附路径。 */
class PillGeometryTest {

    @Test
    void finiteValuesAreAccepted() {
        assertTrue(MainView.allFinite(0, 12, 44, 180.5));
    }

    @Test
    void nanIsRejected() {
        assertFalse(MainView.allFinite(12, Double.NaN, 44));
    }

    @Test
    void nanTargetSkipsAnimation() {
        assertFalse(MainView.canAnimate(Double.NaN, 12));
        assertFalse(MainView.canAnimate(12, Double.NaN));
        assertTrue(MainView.canAnimate(12, 44));
    }

    @Test
    void infinityIsRejected() {
        assertFalse(MainView.allFinite(12, 44, Double.POSITIVE_INFINITY));
        assertFalse(MainView.allFinite(Double.NEGATIVE_INFINITY));
    }
}
