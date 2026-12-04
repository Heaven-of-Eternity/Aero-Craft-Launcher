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
    public static final String FOLDER =
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z";
    public static final String REFRESH =
            "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8 M21 3v5h-5 "
                    + "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16 M8 16H3v5";
    public static final String LIST =
            "M8 6h13 M8 12h13 M8 18h13 M3 6h.01 M3 12h.01 M3 18h.01";
    public static final String PACKAGE =
            "M11 21.73a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73Z "
                    + "M12 22V12 M3.3 7l7.7 4.4 7.7-4.4 M7.7 4.5l8.6 5";
    public static final String IMAGE =
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2Z "
                    + "M8.5 8.5a1.5 1.5 0 1 1-3 0 1.5 1.5 0 0 1 3 0Z M21 15l-5-5L5 21";
    public static final String ARCHIVE =
            "M3 4h18v4H3z M5 8v11a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8 M10 12h4";
    public static final String SUN =
            "M12 2v2 M12 20v2 M4.93 4.93l1.41 1.41 M17.66 17.66l1.41 1.41 M2 12h2 M20 12h2 "
                    + "M6.34 17.66l-1.41 1.41 M19.07 4.93l-1.41 1.41 "
                    + "M16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0Z";
    public static final String SEARCH =
            "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16Z M21 21l-4.34-4.34";
    public static final String TRASH =
            "M3 6h18 M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6 M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2";
    public static final String SLIDERS =
            "M10 5H3 M12 19H3 M14 3v4 M16 17v4 M21 12h-9 M21 19h-5 M21 5h-7 M8 10v4 M8 12H3";
    public static final String GAMEPAD =
            "M6 11h4 M8 9v4 M15 12h.01 M18 10h.01 "
                    + "M17.32 5H6.68a4 4 0 0 0-3.978 3.59l-.017.152C2.604 9.416 2 14.456 2 16a3 3 0 0 0 3 3"
                    + "c1 0 1.5-.5 2-1l1.414-1.414A2 2 0 0 1 9.828 16h4.344a2 2 0 0 1 1.414.586L17 18"
                    + "c.5.5 1 1 2 1a3 3 0 0 0 3-3c0-1.545-.604-6.584-.685-7.258q-.01-.075-.017-.151"
                    + "A4 4 0 0 0 17.32 5";
    public static final String SUN_MOON =
            "M12 2v2 M14.837 16.385a6 6 0 1 1-7.223-7.222c.624-.147.97.66.715 1.248"
                    + "a4 4 0 0 0 5.26 5.259c.589-.255 1.396.09 1.248.715 "
                    + "M16 12a4 4 0 0 0-4-4 M19 5l-1.256 1.256 M20 12h2 "
                    + "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Z M12 16v-4 M12 8h.01";
    public static final String INFO =
            "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20Z M12 16v-4 M12 8h.01";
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
