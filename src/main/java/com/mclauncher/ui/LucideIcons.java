package com.mclauncher.ui;

import javafx.scene.Group;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

/**
 * Lucide 图标（ISC 许可，morphicons 播放器默认使用的图标集）。
 * 统一 24×24 坐标，使用时按目标尺寸缩放；描边样式由 CSS .lucide-icon 控制。
 */
public final class LucideIcons {

    private LucideIcons() {
    }

    public static final String PLAY =
            "M5 5a2 2 0 0 1 3.008-1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19z";
    public static final String PAUSE =
            "M4 4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z "
                    + "M14 4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1z";
    public static final String MENU = "M4 6h16 M4 12h16 M4 18h16";
    public static final String CHEVRON_DOWN = "M6 9l6 6 6-6";
    public static final String MINUS = "M5 12h14";
    public static final String X = "M18 6 6 18 M6 6l12 12";
    public static final String GRID =
            "M3 4a1 1 0 0 1 1-1h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z "
                    + "M14 4a1 1 0 0 1 1-1h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1z "
                    + "M14 15a1 1 0 0 1 1-1h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1z "
                    + "M3 15a1 1 0 0 1 1-1h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z";
    public static final String DOWNLOAD =
            "M12 15V3 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5";
    public static final String GLOBE =
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Z "
                    + "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20 M2 12h20";
    public static final String SETTINGS =
            "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 "
                    + "2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 "
                    + "2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 "
                    + "2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051"
                    + "a2.34 2.34 0 0 0 3.319-1.915 "
                    + "M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z";
    public static final String USER =
            "M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2 "
                    + "M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z";

    /** 生成指定尺寸的 Lucide 图标节点（描边样式由 CSS 控制） */
    public static StackPane node(String path, double size) {
        SVGPath svg = new SVGPath();
        svg.setContent(path);
        svg.getStyleClass().add("lucide-icon");
        double scale = size / 24.0;
        svg.setScaleX(scale);
        svg.setScaleY(scale);
        Group group = new Group(svg);
        group.setMouseTransparent(true);
        StackPane box = new StackPane(group);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        return box;
    }
}
