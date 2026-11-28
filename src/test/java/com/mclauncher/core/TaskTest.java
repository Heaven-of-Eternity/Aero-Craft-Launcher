package com.mclauncher.core;

import org.junit.jupiter.api.Test;

import java.io.InterruptedIOException;

import static org.junit.jupiter.api.Assertions.*;

class TaskTest {

    @Test
    void progressIsClampedAndPercentRounded() {
        Task t = new Task("下载", 4);
        assertEquals(0, t.percent());
        t.advance(1);
        assertEquals(25, t.percent());
        t.advance(10);          // 超额完成
        assertEquals(100, t.percent());
        assertEquals(1.0, t.progress(), 1e-9);
    }

    @Test
    void setProgressClampsToZeroAndOne() {
        Task t = new Task("导入", 1);
        t.setProgress(0.42);
        assertEquals(42, t.percent());
        t.setProgress(-5);
        assertEquals(0, t.percent());
        t.setProgress(9);
        assertEquals(100, t.percent());
    }

    @Test
    void cancelStopsCheckpoint() throws Exception {
        Task t = new Task("安装", 2);
        t.checkCancelled();      // 未取消不抛
        t.cancel();
        assertTrue(t.isCancelled());
        assertThrows(InterruptedIOException.class, t::checkCancelled);
    }

    @Test
    void messageDefaultsToTitle() {
        Task t = new Task("测试任务", 1);
        assertEquals("测试任务", t.message());
        t.setMessage("正在解压");
        assertEquals("正在解压", t.message());
    }
}
