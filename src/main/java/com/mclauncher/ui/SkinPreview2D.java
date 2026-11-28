package com.mclauncher.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;

/**
 * 皮肤 2D 预览：直接按皮肤文件里的正面/侧面/背面贴图拼出角色，可切换视角。
 *
 * <p>不做任何透视或立体化，像素与皮肤文件一一对应，观感与游戏内正视图一致。
 */
public class SkinPreview2D extends Canvas {

    /** 视角：正面 / 右侧面 / 背面 */
    public enum View {
        FRONT, SIDE, BACK
    }

    private PixelReader skin;
    private PixelReader cape;
    private boolean showCape = true;
    private View view = View.FRONT;

    public SkinPreview2D(double size) {
        super(size, size);
    }

    public void setSkin(Image image) {
        if (image == null || image.isError() || image.getWidth() < 64
                || image.getHeight() < 64) {
            return;
        }
        skin = image.getPixelReader();
        render();
    }

    public void setCape(Image image) {
        cape = image == null || image.isError() || image.getWidth() < 64
                ? null : image.getPixelReader();
        render();
    }

    public void setShowCape(boolean show) {
        showCape = show;
        render();
    }

    public boolean hasCape() {
        return cape != null;
    }

    public void setView(View view) {
        this.view = view;
        render();
    }

    public View getView() {
        return view;
    }

    public void resetView() {
        view = View.FRONT;
        render();
    }

    private void render() {
        GraphicsContext g = getGraphicsContext2D();
        double w = getWidth();
        double h = getHeight();
        g.clearRect(0, 0, w, h);
        if (skin == null) {
            return;
        }
        double scale = Math.min(w, h) / 36.0;
        double cx = w / 2.0;
        double top = (h - 32 * scale) / 2.0;

        drawFront(g, scale, cx, top);
    }

    /** 正面：头/身体/双臂/双腿的 front 面，披风在身后（仅露边缘） */
    private void drawFront(GraphicsContext g, double scale, double cx, double top) {
        blit(g, skin, 4, 20, 4, 12, cx - 4 * scale, top + 20 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 20, 52, 4, 12, cx, top + 20 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 20, 20, 8, 12, cx - 4 * scale, top + 8 * scale, 8 * scale, 12 * scale);
        blit(g, skin, 44, 20, 4, 12, cx - 8 * scale, top + 8 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 36, 52, 4, 12, cx + 4 * scale, top + 8 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 8, 8, 8, 8, cx - 4 * scale, top, 8 * scale, 8 * scale);
        blit(g, skin, 40, 8, 8, 8, cx - 4 * scale, top, 8 * scale, 8 * scale);
    }

    /** 背面：各部件 back 面 + 完整披风 */
    private void drawBack(GraphicsContext g, double scale, double cx, double top) {
        if (showCape && cape != null) {
            double cw = 10 * scale;
            blit(g, cape, 1, 1, 10, 16, cx - cw / 2, top + 7 * scale,
                    cw, 16 * scale);
        }
        blit(g, skin, 4, 20, 4, 12, cx - 4 * scale, top + 20 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 20, 52, 4, 12, cx, top + 20 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 32, 20, 8, 12, cx - 4 * scale, top + 8 * scale, 8 * scale, 12 * scale);
        blit(g, skin, 44, 52, 4, 12, cx - 8 * scale, top + 8 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 52, 20, 4, 12, cx + 4 * scale, top + 8 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 24, 8, 8, 8, cx - 4 * scale, top, 8 * scale, 8 * scale);
        blit(g, skin, 56, 8, 8, 8, cx - 4 * scale, top, 8 * scale, 8 * scale);
    }

    /** 右侧面：各部件 right 面 */
    private void drawSide(GraphicsContext g, double scale, double cx, double top) {
        blit(g, skin, 0, 20, 4, 12, cx - 2 * scale, top + 20 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 16, 20, 4, 12, cx - 2 * scale, top + 8 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 40, 20, 4, 12, cx + 2 * scale, top + 8 * scale, 4 * scale, 12 * scale);
        blit(g, skin, 0, 8, 8, 8, cx - 4 * scale, top, 8 * scale, 8 * scale);
        blit(g, skin, 32, 8, 8, 8, cx - 4 * scale, top, 8 * scale, 8 * scale);
    }

    /** 把一个贴图矩形按 alpha 叠到画布上（最近邻放大） */
    private void blit(GraphicsContext g, PixelReader src, int sx, int sy, int sw, int sh,
                      double dx, double dy, double dw, double dh) {
        int outW = Math.max(1, (int) Math.round(dw));
        int outH = Math.max(1, (int) Math.round(dh));
        WritableImage tile = new WritableImage(outW, outH);
        var writer = tile.getPixelWriter();
        for (int y = 0; y < outH; y++) {
            int py = sy + y * sh / outH;
            for (int x = 0; x < outW; x++) {
                int px = sx + x * sw / outW;
                int argb = src.getArgb(px, py);
                if (((argb >>> 24) & 0xFF) == 0) {
                    continue;
                }
                writer.setArgb(x, y, argb);
            }
        }
        g.setImageSmoothing(false);
        g.drawImage(tile, Math.round(dx), Math.round(dy));
    }
}
