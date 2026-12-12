package com.mclauncher.download;

import javafx.application.Platform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 真实行为验证：后台线程写 TaskItem 时，值必须通过 FX 线程落到属性上。
 * 无 JavaFX 环境（无显示）时跳过。
 */
class TaskItemThreadingTest {

    private static boolean fxReady;

    @BeforeAll
    static void startFx() {
        try {
            Platform.startup(() -> { });
            fxReady = true;
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit 已由其它测试启动，同样可用
            fxReady = true;
        } catch (Throwable noToolkit) {
            fxReady = false;
            System.err.println("JavaFX toolkit unavailable: " + noToolkit);
        }
    }

    @AfterAll
    static void stopFx() {
        if (fxReady) {
            Platform.exit();
        }
    }

    @Test
    void backgroundWritesLandOnFxThread() throws Exception {
        assumeTrue(fxReady, "JavaFX toolkit unavailable");
        DownloadCenter.TaskItem task = new DownloadCenter.TaskItem();
        CountDownLatch written = new CountDownLatch(1);
        new Thread(() -> {
            task.setTitle("hello");
            task.setSubtitle("sub");
            task.setProgress(0.5);
            written.countDown();
        }, "taskitem-writer").start();
        assertTrue(written.await(3, TimeUnit.SECONDS));

        CountDownLatch read = new CountDownLatch(1);
        AtomicReference<String> title = new AtomicReference<>();
        AtomicReference<String> subtitle = new AtomicReference<>();
        AtomicReference<Double> progress = new AtomicReference<>();
        Platform.runLater(() -> {
            title.set(task.titleProperty().get());
            subtitle.set(task.subtitleProperty().get());
            progress.set(task.progressProperty().get());
            read.countDown();
        });
        assertTrue(read.await(3, TimeUnit.SECONDS), "FX thread did not run");
        assertEquals("hello", title.get());
        assertEquals("sub", subtitle.get());
        assertEquals(0.5, progress.get(), 1e-9);
    }
}
