package com.mclauncher.ui;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

import org.jcodec.api.FrameGrab;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.Picture;
import org.jcodec.scale.AWTUtil;

/**
 * 动态壁纸：用纯 Java 的 JCodec 解码 H.264 画面（无音频、无原生库）。
 */
public final class VideoWallpaper {

    private static ImageView view;
    private static javafx.scene.layout.Region scrim;
    private static Thread worker;
    private static volatile boolean running;
    /** 写帧调度：避免每帧都排队，只写最新一帧 */
    private static final java.util.concurrent.atomic.AtomicBoolean frameScheduled =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static Consumer<String> errorListener;
    private static java.net.URLClassLoader codecLoader;

    private VideoWallpaper() {
    }

    public static void setErrorListener(Consumer<String> listener) {
        errorListener = listener;
    }

    public static boolean isPlaying() {
        return running;
    }

    public static void apply(Scene scene, String path, int opacityPercent) {
        remove();
        if (scene == null || path == null || path.isBlank()
                || !Files.isRegularFile(Path.of(path))) {
            return;
        }
        if (!(scene.getRoot() instanceof StackPane root)) {
            return;
        }
        view = new ImageView();
        view.setPreserveRatio(false);
        view.setSmooth(true);
        view.setOpacity(Math.max(0, Math.min(1, opacityPercent / 100.0)));
        view.fitWidthProperty().bind(root.widthProperty());
        view.fitHeightProperty().bind(root.heightProperty());
        root.getChildren().add(0, view);

        scrim = new javafx.scene.layout.Region();
        scrim.getStyleClass().add("video-scrim");
        scrim.setOpacity(Math.max(0.35, 0.95 - 0.0055 * opacityPercent));
        scrim.setMouseTransparent(true);
        root.getChildren().add(1, scrim);

        running = true;
        Path video = Path.of(path);
        worker = new Thread(() -> playLoop(video), "video-wallpaper");
        worker.setDaemon(true);
        worker.start();
    }

    private static void trace(String msg) {
        try {
            java.nio.file.Files.writeString(com.mclauncher.CachePaths.root()
                            .resolve("video.log"),
                    System.currentTimeMillis() + " " + msg + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    private static void playLoop(Path video) {
        if (VideoCodecDownloader.isInstalled()) {
            try {
                playFfmpeg(video);
                return;
            } catch (Throwable t) {
                trace("ffmpeg failed, fallback jcodec: " + t);
            }
        }
        playJcodec(video);
    }

    /** FFmpeg 后端（运行时按需下载的 jar，通过反射调用，避免编译期依赖） */
    private static void playFfmpeg(Path video) throws Exception {
        java.net.URL[] jars = java.nio.file.Files.list(VideoCodecDownloader.dir())
                .filter(p -> p.toString().endsWith(".jar"))
                .map(p -> {
                    try {
                        return p.toUri().toURL();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }).toArray(java.net.URL[]::new);
        codecLoader = new java.net.URLClassLoader(jars,
                VideoWallpaper.class.getClassLoader());
        var loader = codecLoader;
        Class<?> grabberCls = loader.loadClass("org.bytedeco.javacv.FFmpegFrameGrabber");
        Class<?> frameCls = loader.loadClass("org.bytedeco.javacv.Frame");
        Class<?> convCls = loader.loadClass("org.bytedeco.javacv.Java2DFrameConverter");
        Object grabber = grabberCls.getConstructor(java.io.File.class).newInstance(video.toFile());
        Object converter = convCls.getConstructor().newInstance();
        WritableImage target = null;
        int[] argb = null;
        java.awt.image.BufferedImage scaled = null;
        int outW = 0;
        int outH = 0;
        long frameIndex = 0;
        try {
            grabberCls.getMethod("setOption", String.class, String.class)
                    .invoke(grabber, "an", "");
            grabberCls.getMethod("start").invoke(grabber);
            double fps = (double) grabberCls.getMethod("getFrameRate").invoke(grabber);
            if (fps <= 0 || fps > 120) {
                fps = 25;
            }
            double playFps = Math.max(10, Math.min(fps, 30));
            long frameNanos = (long) (1_000_000_000L / playFps);
            long next = System.nanoTime();
            var grabImage = grabberCls.getMethod("grabImage");
            var convert = convCls.getMethod("convert", frameCls);
            while (running) {
                Object frame = grabImage.invoke(grabber);
                if (frame == null) {
                    grabberCls.getMethod("setTimestamp", long.class).invoke(grabber, 0L);
                    next = System.nanoTime();
                    continue;
                }
                java.awt.image.BufferedImage src =
                        (java.awt.image.BufferedImage) convert.invoke(converter, frame);
                if (src == null) {
                    continue;
                }
                int w = src.getWidth();
                int h = src.getHeight();
                // 宽高同时设上限，避免极端宽高比分配超大缓冲区
                double scale = Math.min(1.0, Math.min(960.0 / Math.max(1, w),
                        2160.0 / Math.max(1, h)));
                int tw = Math.max(1, (int) Math.round(w * scale));
                int th = Math.max(1, (int) Math.round(h * scale));
                if (target == null || outW != tw || outH != th) {
                    outW = tw;
                    outH = th;
                    target = new WritableImage(outW, outH);
                    argb = new int[outW * outH];
                    scaled = new java.awt.image.BufferedImage(outW, outH,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    WritableImage image = target;
                    Platform.runLater(() -> view.setImage(image));
                }
                java.awt.Graphics2D g = scaled.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                        java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,
                        java.awt.RenderingHints.VALUE_RENDER_SPEED);
                g.drawImage(src, 0, 0, outW, outH, null);
                g.dispose();
                scaled.getRGB(0, 0, outW, outH, argb, 0, outW);
                if (!frameScheduled.getAndSet(true)) {
                    int[] buffer = argb.clone();
                    int bw = outW;
                    int bh = outH;
                    WritableImage image = target;
                    Platform.runLater(() -> {
                        image.getPixelWriter().setPixels(0, 0, bw, bh,
                                javafx.scene.image.PixelFormat.getIntArgbInstance(),
                                buffer, 0, bw);
                        frameScheduled.set(false);
                    });
                }
                if (frameIndex++ % 120 == 0) {
                    trace("ffmpeg frame " + frameIndex + " out=" + outW + "x" + outH
                            + " fps=" + String.format("%.1f", fps));
                }
                next += frameNanos;
                long now = System.nanoTime();
                long lag = now - next;
                if (lag > frameNanos * 3 / 2) {
                    next = now;
                } else if (lag < 0) {
                    Thread.sleep((-lag) / 1_000_000L, (int) ((-lag) % 1_000_000L));
                }
            }
        } finally {
            try {
                grabberCls.getMethod("stop").invoke(grabber);
            } catch (Exception ignored) {
            }
            try {
                grabberCls.getMethod("close").invoke(grabber);
            } catch (Exception ignored) {
            }
        }
    }

    private static void playJcodec(Path video) {
        try {
            WritableImage target = null;
            int[] argb = null;
            BufferedImage scaled = null;
            int outW = 0;
            int outH = 0;
            long frameIndex = 0;
            double fps = 24;
            while (running) {
                try (SeekableByteChannel channel =
                             NIOUtils.readableChannel(video.toFile())) {
                    FrameGrab grab = FrameGrab.createFrameGrab(channel);
                    var meta = grab.getVideoTrack().getMeta();
                    if (meta.getTotalFrames() > 0) {
                        double seconds = meta.getTotalDuration() / (double) meta.getTotalFrames();
                        if (seconds > 0) {
                            fps = 1.0 / seconds;
                        }
                    }
                    // 按源帧率播放（上限 25fps），避免"25fps 内容按 20fps 播"造成的顿挫
                    double playFps = Math.max(10, Math.min(fps, 25));
                    long frameNanos = (long) (1_000_000_000L / playFps);
                    long next = System.nanoTime();
                    Picture picture;
                    while (running && (picture = grab.getNativeFrame()) != null) {
                        BufferedImage src = AWTUtil.toBufferedImage(picture);
                        if (src == null) {
                            continue;
                        }
                        int w = src.getWidth();
                        int h = src.getHeight();
                        // 宽高同时设上限，避免极端宽高比分配超大缓冲区
                double scale = Math.min(1.0, Math.min(960.0 / Math.max(1, w),
                        2160.0 / Math.max(1, h)));
                        int tw = Math.max(1, (int) Math.round(w * scale));
                        int th = Math.max(1, (int) Math.round(h * scale));
                        if (target == null || outW != tw || outH != th) {
                            outW = tw;
                            outH = th;
                            target = new WritableImage(outW, outH);
                            argb = new int[outW * outH];
                            scaled = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
                            WritableImage image = target;
                            Platform.runLater(() -> view.setImage(image));
                        }
                        java.awt.Graphics2D g = scaled.createGraphics();
                        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                                java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING,
                                java.awt.RenderingHints.VALUE_RENDER_SPEED);
                        g.drawImage(src, 0, 0, outW, outH, null);
                        g.dispose();
                        scaled.getRGB(0, 0, outW, outH, argb, 0, outW);
                        // 逐帧像素写入必须在 FX 线程；只保留最新帧，避免积压导致"重复帧"
                        if (!frameScheduled.getAndSet(true)) {
                            int[] buffer = argb.clone();
                            int bw = outW;
                            int bh = outH;
                            WritableImage image = target;
                            Platform.runLater(() -> {
                                image.getPixelWriter().setPixels(0, 0, bw, bh,
                                        javafx.scene.image.PixelFormat.getIntArgbInstance(),
                                        buffer, 0, bw);
                                frameScheduled.set(false);
                            });
                        }
                        if (frameIndex++ % 120 == 0) {
                            trace("frame " + frameIndex + " out=" + outW + "x" + outH
                                    + " fps=" + String.format("%.1f", fps));
                        }
                        // 以"绝对时间轴"为准：落后超过 1.5 帧就跳帧追上，避免越拖越慢
                        next += frameNanos;
                        long now = System.nanoTime();
                        long lag = now - next;
                        if (lag > frameNanos * 3 / 2) {
                            next = now;
                            grab.getNativeFrame();   // 丢弃一帧，保持时间轴对齐
                        } else if (lag < 0) {
                            Thread.sleep((-lag) / 1_000_000L, (int) ((-lag) % 1_000_000L));
                        }
                    }
                }
                if (!running) {
                    break;
                }
            }
        } catch (Exception ex) {
            trace("ERROR " + ex);
            String message = ex.getClass().getSimpleName()
                    + (ex.getMessage() == null ? "" : "：" + ex.getMessage());
            System.out.println("[video-wallpaper] " + message);
            if (errorListener != null) {
                Platform.runLater(() -> errorListener.accept(message));
            }
        } finally {
            running = false;
        }
    }

    public static void setOpacity(int opacityPercent) {
        if (view != null) {
            view.setOpacity(Math.max(0, Math.min(1, opacityPercent / 100.0)));
        }
        if (scrim != null) {
            scrim.setOpacity(Math.max(0.35, 0.95 - 0.0055 * opacityPercent));
        }
    }

    public static void remove() {
        running = false;
        if (worker != null) {
            try {
                worker.join(1500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            worker = null;
        }
        if (view != null && view.getParent() instanceof StackPane parent) {
            parent.getChildren().remove(view);
        }
        if (scrim != null && scrim.getParent() instanceof StackPane parent) {
            parent.getChildren().remove(scrim);
        }
        view = null;
        scrim = null;
        // 关闭后端的类加载器，否则 jar 被占用无法删除/替换
        if (codecLoader != null) {
            try {
                codecLoader.close();
            } catch (Exception ignored) {
            }
            codecLoader = null;
        }
    }
}
