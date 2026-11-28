package com.mclauncher.ui;

import javafx.scene.Parent;
import javafx.scene.paint.Color;

/**
 * 主题管理器：动态切换整站主色。
 * theme.css 中所有主色派生均用 derive(-mc-primary, xx%)，
 * 因此运行时只需覆盖 -mc-primary 一个变量，hover/pressed/浅底/边框自动联动。
 */
public final class ThemeManager {

    private static Parent root;
    /** 背景图不同不透明度版本的缓存：key = 路径 + 5% 步进 */
    private static final java.util.Map<String, javafx.scene.image.Image> ALPHA_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static javafx.stage.Stage stage;
    private static com.mclauncher.config.LauncherConfig lastConfig;

    /** 启动时挂载主窗口，供不透明度 / 字体等外观项实时生效 */
    public static void attachStage(javafx.stage.Stage s) {
        stage = s;
    }

    /** 立即应用外观设置（不透明度、透明、字体、抗锯齿标记） */
    public static void applyAppearance(com.mclauncher.config.LauncherConfig config) {
        lastConfig = config;
        if (stage != null) {
            double opacity = Math.max(0.3, Math.min(1.0, config.getWindowOpacity() / 100.0));
            stage.setOpacity(opacity);
        }
        if (root != null) {
            StringBuilder style = new StringBuilder();
            if (config.getLauncherFont() != null && !config.getLauncherFont().isBlank()) {
                style.append("-fx-font-family: \"").append(config.getLauncherFont()).append("\";");
            }
            boolean videoWallpaper = config.getBackgroundVideo() != null
                    && !config.getBackgroundVideo().isBlank();
            style.append(palette(javafx.scene.paint.Color.web(config.getAccentHex())));
            applyBackground(config);
            if (videoWallpaper && root instanceof javafx.scene.layout.Region region) {
                region.setBackground(null);
            }
            if (root != null && root.getScene() != null) {
                VideoWallpaper.apply(root.getScene(), config.getBackgroundVideo(),
                        config.getVideoOpacity());
            }
            if (!videoWallpaper) {
                // 内联背景引用同一 style 内的 -mc-bg：浅色/深色都正确，
                // 且不会像 setBackground 那样把 CSS 背景永久压掉
                style.append("-fx-background-color: -mc-bg;");
            }
            // 色彩模式：柔和 = 轻微降饱和 + 抬一点亮度（整站生效）
            boolean smallWindow = stage == null || stage.getWidth() <= 1600;
            if ("soft".equals(config.getColorMode()) && smallWindow) {
                javafx.scene.effect.ColorAdjust soft = new javafx.scene.effect.ColorAdjust();
                soft.setSaturation(-0.22);
                soft.setBrightness(0.02);
                soft.setContrast(-0.04);
                root.setEffect(soft);
            } else {
                root.setEffect(null);
            }
            root.setStyle(videoWallpaper
                    ? style + "-fx-background-color: transparent;"
                    : style.toString());
            // Scene 根节点才是 CSS .root 的命中目标，必须同步一份，否则 .root 背景取不到变量
            if (root.getScene() != null && root.getScene().getRoot() != null) {
                javafx.scene.Parent sceneRoot = root.getScene().getRoot();
                sceneRoot.setStyle(style.toString());
                if (!sceneRoot.getStyleClass().contains("root")) {
                    sceneRoot.getStyleClass().add("root");
                }
            }

        }
    }

    /** 当前主题色（用于代码里必须用 Color 的场景） */
    public static String accentHex() {
        String a = lastConfig == null ? null : lastConfig.getAccentHex();
        return a == null || a.isBlank() ? "#E8A548" : a;
    }

    public static javafx.stage.Stage stage() {
        return stage;
    }

    public static com.mclauncher.config.LauncherConfig config() {
        return lastConfig;
    }

    /** 启动时挂载根节点（通常在 start() 里调用一次） */
    public static void attach(Parent rootNode) {
        root = rootNode;
    }

    /**
     * 用户选择一个颜色后调用，整站主色立即跟随。
     * 示例：ThemeManager.setAccent(Color.web("#8B5CF6"));
     */
    public static void setAccent(Color accent) {
        String hex = toHex(accent);
        if (lastConfig != null) {
            lastConfig.setAccentHex(hex);
        }
        if (root == null) {
            return;
        }
        String style = palette(accent);
        root.setStyle(style);
        if (root.getScene() != null && root.getScene().getRoot() != null) {
            root.getScene().getRoot().setStyle(style);
        }
    }

    /** 恢复默认主色（清掉 inline 覆盖，回到 theme.css 的 #3B82F6） */
    public static void resetAccent() {
        if (root == null) {
            return;
        }
        root.setStyle("");
    }

    /** 由主色生成整份色板（内联到 root，子节点通过 looked-up color 继承） */
    /** 应用自定义背景图（cover 铺满窗口）；未设置时恢复纯色底 */
    public static void applyBackground(com.mclauncher.config.LauncherConfig config) {
        if (!(root instanceof javafx.scene.layout.Region region)) {
            return;
        }
        String path = config.getBackgroundImage();
        if (path == null || path.isBlank() || !java.nio.file.Files.isRegularFile(
                java.nio.file.Path.of(path))) {
            region.setBackground(null);
            return;
        }
        try {
            javafx.scene.image.Image image = new javafx.scene.image.Image(
                    java.nio.file.Path.of(path).toUri().toString(), 0, 0, true, true);
            if (image.isError()) {
                region.setBackground(null);
                return;
            }
            // 拖动时按 5% 粒度取值并复用缓存，避免每个拖动事件都重算几十万像素
            int alphaPercent = Math.max(0,
                    Math.min(100, (int) Math.round(config.getBackgroundOpacity() / 5.0) * 5));
            String cacheKey = path + "|" + alphaPercent;
            javafx.scene.image.Image cachedAlpha = ALPHA_CACHE.get(cacheKey);
            javafx.scene.image.Image effective = image;
            if (cachedAlpha != null) {
                effective = cachedAlpha;
            } else if (alphaPercent < 100) {
                javafx.scene.image.WritableImage faded = new javafx.scene.image.WritableImage(
                        (int) image.getWidth(), (int) image.getHeight());
                var reader = image.getPixelReader();
                var writer = faded.getPixelWriter();
                int a = (int) Math.round(255 * alphaPercent / 100.0);
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int argb = reader.getArgb(x, y);
                        int srcA = (argb >>> 24) & 0xFF;
                        writer.setArgb(x, y, ((int) (srcA * a / 255.0) << 24) | (argb & 0xFFFFFF));
                    }
                }
                effective = faded;
                ALPHA_CACHE.put(cacheKey, faded);
                if (ALPHA_CACHE.size() > 40) {
                    ALPHA_CACHE.clear();
                }
            }
            javafx.scene.layout.BackgroundImage bgImage =
                    new javafx.scene.layout.BackgroundImage(effective,
                            javafx.scene.layout.BackgroundRepeat.NO_REPEAT,
                            javafx.scene.layout.BackgroundRepeat.NO_REPEAT,
                            javafx.scene.layout.BackgroundPosition.CENTER,
                            new javafx.scene.layout.BackgroundSize(1, 1, true, true, false, true));
            region.setBackground(new javafx.scene.layout.Background(bgImage));
        } catch (Exception ignored) {
            region.setBackground(null);
        }
    }

    /**
     * 把当前主题色应用到任意独立场景（弹窗、子窗口）。
     * 主窗口是在 root 上写 inline style 覆盖 -mc-primary，弹窗有自己的 Scene，
     * 不调用这里就会一直用 theme.css 里的默认琥珀色。
     */
    public static void applyTo(javafx.scene.Parent node) {
        if (node == null) {
            return;
        }
        String accent = lastConfig == null ? "#E8A548" : lastConfig.getAccentHex();
        StringBuilder style = new StringBuilder(palette(Color.web(accent)));
        node.setStyle(style.toString());
    }

    /** system 模式：读 Windows 个性化设置判断深浅色（0 = 深色） */

    /** 仅保留浅色主题：深色模式已移除 */

    /** 深色主题的语义色覆盖（内联到根节点，优先级高于 theme.css 的浅色默认值） */

    public static String palette(Color accent) {
        StringBuilder sb = new StringBuilder();
        // 极浅/极深的主色会让控件「看不见」，先夹到可用区间
        Color control = accent;
        // 只处理真正「看不清」的极端值：接近纯白（低饱和高亮）或接近纯黑
        if (control.getBrightness() > 0.95 && control.getSaturation() < 0.32) {
            control = mix(accent, Color.BLACK, 0.40);
        } else if (control.getBrightness() < 0.08) {
            control = mix(accent, Color.WHITE, 0.28);
        }
        sb.append(var("mc-primary", control));
        sb.append(var("mc-primary-hover", mix(control, Color.WHITE, 0.12)));
        sb.append(var("mc-primary-pressed", mix(control, Color.BLACK, 0.18)));
        sb.append(var("mc-primary-deep", mix(control, Color.BLACK, 0.25)));
        sb.append(var("mc-primary-tint", mix(control, Color.WHITE, 0.88)));
        sb.append(var("mc-primary-tint-2", mix(control, Color.WHITE, 0.78)));
        sb.append(var("mc-bg", mix(control, Color.WHITE, 0.90)));
        sb.append(var("mc-page-bg", mix(control, Color.WHITE, 0.90)));
        sb.append(var("mc-surface", mix(control, Color.WHITE, 0.955)));
        sb.append(var("mc-surface-2", mix(control, Color.WHITE, 0.90)));
        sb.append(var("mc-surface-3", mix(control, Color.WHITE, 0.78)));
        sb.append(var("mc-nav-bg", mix(control, Color.WHITE, 0.82)));
        sb.append(var("mc-nav-selected-bg", mix(accent, Color.BLACK, 0.42)));
        sb.append(var("mc-text", mix(accent, Color.BLACK, 0.78)));
        sb.append(var("mc-text-2", mix(accent, Color.BLACK, 0.64)));
        sb.append(var("mc-text-sub", mix(accent, Color.BLACK, 0.5)));
        sb.append(var("mc-text-muted", mix(accent, Color.BLACK, 0.2)));
        sb.append(var("mc-border", mix(control, Color.WHITE, 0.80)));
        sb.append(var("mc-border-2", mix(control, Color.WHITE, 0.72)));
        sb.append(var("mc-border-hover", mix(accent, Color.WHITE, 0.45)));
        sb.append(var("mc-field-border", mix(control, Color.WHITE, 0.74)));
        sb.append(var("mc-btn-disabled", mix(accent, Color.WHITE, 0.93)));
        sb.append(var("mc-btn-disabled-text", mix(accent, Color.WHITE, 0.55)));
        sb.append(var("mc-log-bg", mix(accent, Color.WHITE, 0.985)));
        // 用字面值直接给根背景，避免 CSS 中 -fx-background-color: -mc-bg 形成 lookup 环
        sb.append("-fx-background-color: ").append(toHex(mix(control, Color.WHITE, 0.90)))
                .append(";");
        // 侧栏：与内容区同一浅色阶，仅深 3-4 个百分点（不再是黑色）
        Color sidebar = mix(control, Color.WHITE, 0.86);
        sb.append(var("mc-sidebar", sidebar));
        sb.append(var("mc-sidebar-2", mix(control, Color.WHITE, 0.82)));
        sb.append(var("mc-sidebar-active", mix(control, Color.WHITE, 0.74)));
        sb.append(var("mc-sidebar-text", mix(control, Color.BLACK, 0.72)));
        sb.append(var("mc-sidebar-muted", mix(control, Color.BLACK, 0.45)));
        return sb.toString();
    }

    /** 降低饱和度：0 = 原样，1 = 完全灰度 */
    private static Color desaturate(Color c, double amount) {
        double sat = Math.max(0, c.getSaturation() * (1 - amount));
        return Color.hsb(c.getHue(), sat, c.getBrightness());
    }

    private static String var(String name, Color color) {
        return "-" + name + ": " + toHex(color) + ";";
    }

    private static Color mix(Color base, Color target, double t) {
        double k = Math.max(0, Math.min(1, t));
        return new Color(
                base.getRed() + (target.getRed() - base.getRed()) * k,
                base.getGreen() + (target.getGreen() - base.getGreen()) * k,
                base.getBlue() + (target.getBlue() - base.getBlue()) * k,
                1);
    }

    private static String toHex(Color c) {
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }
}
