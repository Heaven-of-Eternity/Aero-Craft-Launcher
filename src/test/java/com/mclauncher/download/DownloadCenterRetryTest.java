package com.mclauncher.download;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DownloadCenterRetryTest {

    @Test
    void failedTaskCanBeRetried() throws Exception {
        // JavaFX 工具包只启动一次
        try {
            javafx.application.Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // 已启动
        } catch (Throwable noFx) {
            // CI 无图形环境：Platform.startup 会抛 UnsupportedOperationException
            Assumptions.assumeTrue(false, "当前环境无法启动 JavaFX（headless）");
        }
        AtomicInteger attempts = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(1);
        var task = DownloadCenter.start("retry-test", "test", t -> {
            if (attempts.incrementAndGet() == 1) {
                throw new java.io.IOException("第一次失败");
            }
            done.countDown();
        });
        // 第一次失败
        long deadline = System.currentTimeMillis() + 5000;
        while (task.state() != DownloadCenter.State.FAILED
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(DownloadCenter.State.FAILED, task.state(), "第一次应失败");

        DownloadCenter.retry(task);
        assertTrue(done.await(5, TimeUnit.SECONDS), "重试后应成功完成");
        assertEquals(2, attempts.get());
    }
}
