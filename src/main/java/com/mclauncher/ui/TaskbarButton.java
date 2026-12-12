package com.mclauncher.ui;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import javafx.stage.Stage;

/**
 * 给 JavaFX 的 TRANSPARENT 窗口补上 WS_EX_APPWINDOW。
 * JavaFX 用 WS_POPUP 且不带 APPWINDOW，Windows 本不给任务栏按钮；
 * 系统临时补出来的按钮拿不到窗口图标，就显示成通用图标。
 */
public final class TaskbarButton {

    private static final int GWL_EXSTYLE = -20;
    private static final long WS_EX_APPWINDOW = 0x00040000L;
    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOZORDER = 0x0004;
    private static final int SWP_FRAMECHANGED = 0x0020;

    private TaskbarButton() {
    }

    interface User32 extends Library {
        User32 INSTANCE = Native.load("user32", User32.class);

        boolean EnumWindows(EnumProc callback, Pointer lParam);

        int GetWindowThreadProcessId(Pointer hWnd, IntByReference pid);

        int GetWindowTextW(Pointer hWnd, char[] text, int max);

        boolean IsWindowVisible(Pointer hWnd);

        long GetWindowLongPtrW(Pointer hWnd, int index);

        long SetWindowLongPtrW(Pointer hWnd, int index, long value);

        boolean SetWindowPos(Pointer hWnd, Pointer insertAfter,
                             int x, int y, int cx, int cy, int flags);

        boolean ShowWindow(Pointer hWnd, int command);

        long SetClassLongPtrW(Pointer hWnd, int index, long value);
    }

    interface Shell32 extends Library {
        Shell32 INSTANCE = Native.load("shell32", Shell32.class);

        int ExtractIconExW(com.sun.jna.WString file, int index,
                           com.sun.jna.ptr.PointerByReference large,
                           com.sun.jna.ptr.PointerByReference small, int count);
    }

    interface EnumProc extends Callback {
        boolean invoke(Pointer hWnd, Pointer lParam);
    }

    private static void applyClassIcon(Pointer hwnd) {
        try {
            java.nio.file.Path exe = null;
            java.nio.file.Path base = com.mclauncher.AppHome.launcherDir();
            for (java.nio.file.Path candidate : new java.nio.file.Path[]{
                    base.resolve("ACL.exe"),
                    base.getParent() == null ? null : base.getParent().resolve("ACL.exe"),
                    java.nio.file.Path.of(System.getProperty("user.dir"), "ACL.exe")}) {
                if (candidate != null && java.nio.file.Files.isRegularFile(candidate)) {
                    exe = candidate;
                    break;
                }
            }
            if (exe == null) {
                com.mclauncher.AuditLog.write("ui", "class icon: ACL.exe not found under " + base);
                return;
            }
            com.sun.jna.ptr.PointerByReference large = new com.sun.jna.ptr.PointerByReference();
            com.sun.jna.ptr.PointerByReference small = new com.sun.jna.ptr.PointerByReference();
            int count = Shell32.INSTANCE.ExtractIconExW(new com.sun.jna.WString(exe.toString()),
                    0, large, small, 1);
            if (count <= 0) {
                com.mclauncher.AuditLog.write("ui", "class icon: ExtractIconEx failed for " + exe);
                return;
            }
            if (large.getValue() != null) {
                User32.INSTANCE.SetClassLongPtrW(hwnd, -14,
                        Pointer.nativeValue(large.getValue()));   // GCLP_HICON
            }
            if (small.getValue() != null) {
                User32.INSTANCE.SetClassLongPtrW(hwnd, -34,
                        Pointer.nativeValue(small.getValue()));  // GCLP_HICONSM
            }
        } catch (Throwable iconFailed) {
            com.mclauncher.AuditLog.write("ui", "class icon failed: " + iconFailed);
        }
    }

    public static void ensure(Stage stage) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
            return;
        }
        try {
            long[] found = {0};
            long pid = ProcessHandle.current().pid();
            User32.INSTANCE.EnumWindows((hWnd, ignored) -> {
                IntByReference owner = new IntByReference();
                User32.INSTANCE.GetWindowThreadProcessId(hWnd, owner);
                if (owner.getValue() != pid || !User32.INSTANCE.IsWindowVisible(hWnd)) {
                    return true;
                }
                char[] title = new char[256];
                User32.INSTANCE.GetWindowTextW(hWnd, title, title.length);
                if (new String(title).trim().isEmpty()) {
                    return true;
                }
                found[0] = Pointer.nativeValue(hWnd);
                return false;
            }, null);
            if (found[0] == 0) {
                return;
            }
            Pointer hwnd = Pointer.createConstant(found[0]);
            long exStyle = User32.INSTANCE.GetWindowLongPtrW(hwnd, GWL_EXSTYLE);
            if ((exStyle & WS_EX_APPWINDOW) != 0) {
                return;
            }
            User32.INSTANCE.SetWindowLongPtrW(hwnd, GWL_EXSTYLE, exStyle | WS_EX_APPWINDOW);
            User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_FRAMECHANGED);
            // 任务栏按钮用的是窗口类图标（GCLP_HICON），JavaFX 从不设置，需自己补
            applyClassIcon(hwnd);
            // Windows 只在窗口重新显示时重建任务栏按钮，补一次 hide/show
            User32.INSTANCE.ShowWindow(hwnd, 0);
            User32.INSTANCE.ShowWindow(hwnd, 5);
        } catch (Throwable t) {
            com.mclauncher.AuditLog.write("ui", "taskbar window style failed: " + t);
        }
    }
}
