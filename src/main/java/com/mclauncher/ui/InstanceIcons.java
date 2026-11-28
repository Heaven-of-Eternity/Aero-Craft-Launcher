package com.mclauncher.ui;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

import java.nio.file.Files;
import java.nio.file.Path;

/** 实例图标：优先 versions/&lt;id&gt;/icon.png，否则用首字母 + 哈希底色。 */
public final class InstanceIcons {

    public static final String ICON_FILE = "icon.png";

    private InstanceIcons() {
    }

    public static StackPane create(Path versionDir, String id, double size) {
        StackPane box = new StackPane();
        box.getStyleClass().add("instance-icon");
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);

        Path iconFile = versionDir.resolve(ICON_FILE);
        if (Files.isRegularFile(iconFile)) {
            Image img = new Image(iconFile.toUri().toString(), size, size, true, true, false);
            if (!img.isError()) {
                ImageView view = new ImageView(img);
                view.setFitWidth(size);
                view.setFitHeight(size);
                view.setPreserveRatio(true);
                Rectangle clip = new Rectangle(size, size);
                clip.setArcWidth(size * 0.52);
                clip.setArcHeight(size * 0.52);
                view.setClip(clip);
                box.getChildren().add(view);
                return box;
            }
        }

        // 没有自定义图标：用统一的 Minecraft 泥土 logo 作为默认封面
        var defUrl = InstanceIcons.class.getResource("/images/version-thumb.png");
        if (defUrl != null) {
            Image def = new Image(defUrl.toExternalForm(), size, size, true, true);
            if (!def.isError()) {
                ImageView view = new ImageView(def);
                view.setFitWidth(size);
                view.setFitHeight(size);
                view.setPreserveRatio(true);
                Rectangle clip = new Rectangle(size, size);
                clip.setArcWidth(size * 0.52);
                clip.setArcHeight(size * 0.52);
                view.setClip(clip);
                box.getChildren().add(view);
                return box;
            }
        }

        // 纯版本号（26.2 / 1.21.8）不是整合包：显示 MC 而不是"2"，避免误读
        boolean vanillaVersion = id.matches("[0-9]+([.][0-9]+)*");
        // 首字母取第一个字母/数字；若 id 以标点（如 "."）开头则回退 MC，避免出现"一个点"
        char mark = 0;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                mark = Character.toUpperCase(c);
                break;
            }
        }
        boolean noMark = mark == 0;
        int hue = Math.abs(id.hashCode()) % 360;
        box.setBackground(new Background(new BackgroundFill(
                Color.hsb(hue, 0.10, 0.985),
                new CornerRadii(size * 0.28), Insets.EMPTY)));
        // 极淡内描边：让图标在浅色卡片上有轮廓，不靠阴影
        box.setBorder(new javafx.scene.layout.Border(new javafx.scene.layout.BorderStroke(
                Color.hsb(hue, 0.16, 0.90), javafx.scene.layout.BorderStrokeStyle.SOLID,
                new CornerRadii(size * 0.28), new javafx.scene.layout.BorderWidths(1))));
        if (noMark) {
            // 没有可用字母：画一个带箭头的环形线条（循环/占位语义），而不是一个点
            javafx.scene.shape.SVGPath ring = new javafx.scene.shape.SVGPath();
            ring.setContent("M 17 10 A 7 7 0 1 1 10 3 M 10 3 L 7.4 3.2 M 10 3 L 10.2 5.6");
            ring.setFill(javafx.scene.paint.Color.TRANSPARENT);
            ring.setStroke(Color.hsb(hue, 0.34, 0.46));
            ring.setStrokeWidth(size * 0.085);
            ring.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
            ring.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
            ring.setScaleX(size / 22.0);
            ring.setScaleY(size / 22.0);
            box.getChildren().add(ring);
            return box;
        }
        String text = vanillaVersion ? "MC" : String.valueOf(mark);
        Label letter = new Label(text);
        letter.setStyle("-fx-font-size: " + Math.round(size * (text.length() > 1 ? 0.34 : 0.44))
                + "px; -fx-font-weight: bold;"
                + " -fx-text-fill: " + toHex(Color.hsb(hue, 0.38, 0.42)) + ";");
        box.getChildren().add(letter);
        return box;
    }

    public static String toHex(Color c) {
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    /**
     * 兜底补图标：实例目录没有 icon.png 时，尝试从未删除的整合包归档
     * （gameDir/modpacks/*.mrpack|zip）里按实例名/元数据匹配并抽取封面。
     */
    public static void ensureIcon(Path versionDir, Path gameDir, String instanceId) {
        if (Files.isRegularFile(versionDir.resolve(ICON_FILE))) {
            return;
        }
        Path modpacks = gameDir.resolve("modpacks");
        if (!Files.isDirectory(modpacks)) {
            return;
        }
        String target = normalize(instanceId);
        try (var stream = Files.list(modpacks)) {
            for (Path pack : stream.toList()) {
                String name = pack.getFileName().toString();
                if (!name.toLowerCase().endsWith(".mrpack") && !name.toLowerCase().endsWith(".zip")) {
                    continue;
                }
                String base = normalize(name.replaceAll("(?i)\\.(mrpack|zip)$", ""));
                if (!base.equals(target) && !target.startsWith(base) && !base.startsWith(target)) {
                    continue;
                }
                if (extractIconFrom(pack, versionDir)) {
                    return;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String normalize(String value) {
        return value.toLowerCase()
                .replaceAll("(?i)\\.(mrpack|zip)$", "")
                .replaceAll("[^0-9a-z\\u4e00-\\u9fa5]", "");
    }

    /** 从 zip/mrpack 中抽取 icon.png 并写入实例目录 */
    private static boolean extractIconFrom(Path archive, Path versionDir) {
        try (var zip = new java.util.zip.ZipFile(archive.toFile())) {
            for (String candidate : new String[]{"icon.png", "pack.png", "logo.png",
                    "overrides/icon.png", "overrides/pack.png"}) {
                var entry = zip.getEntry(candidate);
                if (entry == null || entry.isDirectory()) {
                    continue;
                }
                try (var in = zip.getInputStream(entry)) {
                    Files.copy(in, versionDir.resolve(ICON_FILE),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}