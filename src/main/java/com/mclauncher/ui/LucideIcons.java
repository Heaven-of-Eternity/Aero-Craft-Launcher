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
    public static final String PLUS = "M5 12h14 M12 5v14";
    public static final String SERVER =
            "M4 3h16a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1Z "
                    + "M4 15h16a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1Z "
                    + "M7 6h.01 M7 18h.01";
    public static final String USER =
            "M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2 "
                    + "M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z";

    /** 生成指定尺寸的 Lucide 图标节点（描边样式由 CSS 控制） */
    public static final String MAP =
            "M14.106 5.553a2 2 0 0 0 1.788 0l3.659-1.83A1 1 0 0 1 21 4.619v12.764a1 1 0 0 1-.553.894"
                    + "l-4.553 2.277a2 2 0 0 1-1.788 0l-4.212-2.106a2 2 0 0 0-1.788 0l-3.659 1.83"
                    + "A1 1 0 0 1 3 19.381V6.618a1 1 0 0 1 .553-.894l4.553-2.277a2 2 0 0 1 1.788 0z "
                    + "M15 5.764v15 M9 3.236v15";
    public static final String MAP_PIN =
            "M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10"
                    + "a8 8 0 0 1 16 0 M12 13a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z";
    public static final String MOUNTAIN = "M8 3l4 8 5-5 5 15H2L8 3z";
    public static final String HOME =
            "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8 "
                    + "M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9"
                    + "a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z";
    public static final String COPY =
            "M8 8h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-8a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2Z "
                    + "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2";
    public static final String CHECK = "M20 6 9 17l-5-5";
    public static final String CHECK_SQUARE =
            "M9 11l3 3L22 4 M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11";
    public static final String FILE_TEXT =
            "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z M14 2v4a2 2 0 0 0 2 2h4 "
                    + "M10 9H8 M16 13H8 M16 17H8";
    public static final String SHIELD =
            "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1"
                    + "c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z "
                    + "M9 12l2 2 4-4";
    public static final String LOG_IN =
            "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4 M10 17l5-5-5-5 M15 12H3";
    public static final String SCRIPT =
            "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6 "
                    + "M10 13l2 2 2-2";
    public static final String PEN =
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352"
                    + "a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z";

    /** 按菜单文案挑一个 Lucide 图标；匹配不到返回 null */
    public static String forLabel(String text) {
        if (text == null) {
            return null;
        }
        if (text.contains("删除")) {
            return TRASH;
        }
        if (text.contains("启动") || text.contains("测试游戏")) {
            return PLAY;
        }
        if (text.contains("模组")) {
            return PACKAGE;
        }
        if (text.contains("存档") || text.contains("备份")) {
            return ARCHIVE;
        }
        if (text.contains("详情")) {
            return INFO;
        }
        if (text.contains("图标")) {
            return IMAGE;
        }
        if (text.contains("文件夹") || text.contains("目录")) {
            return FOLDER;
        }
        if (text.contains("日志")) {
            return LIST;
        }
        if (text.contains("崩溃")) {
            return FILE_TEXT;
        }
        if (text.contains("种子")) {
            return MAP_PIN;
        }
        if (text.contains("要塞")) {
            return MAP;
        }
        if (text.contains("下界")) {
            return MOUNTAIN;
        }
        if (text.contains("末地")) {
            return HOME;
        }
        if (text.contains("脚本")) {
            return SCRIPT;
        }
        if (text.contains("进入世界") || text.contains("进入")) {
            return LOG_IN;
        }
        if (text.contains("复制")) {
            return COPY;
        }
        if (text.contains("重命名") || text.contains("改名") || text.contains("管理此世界")) {
            return PEN;
        }
        if (text.contains("选择")) {
            return CHECK_SQUARE;
        }
        if (text.contains("校验") || text.contains("修复")) {
            return SHIELD;
        }
        if (text.contains("下载") || text.contains("OptiFine") || text.contains("导出")) {
            return DOWNLOAD;
        }
        return null;
    }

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
