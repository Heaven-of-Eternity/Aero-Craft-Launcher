package com.mclauncher.ui;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;

/** 生成二维码图片（微软设备码页的 otc 链接）。 */
public final class QrImages {

    private QrImages() {
    }

    public static WritableImage of(String text, int size) {
        try {
            var hints = new java.util.EnumMap<EncodeHintType, Object>(EncodeHintType.class);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new QRCodeWriter().encode(
                    text, BarcodeFormat.QR_CODE, size, size, hints);
            WritableImage image = new WritableImage(matrix.getWidth(), matrix.getHeight());
            PixelWriter writer = image.getPixelWriter();
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    writer.setArgb(x, y, matrix.get(x, y) ? 0xFF1F2329 : 0xFFFFFFFF);
                }
            }
            return image;
        } catch (Exception e) {
            return null;
        }
    }
}
