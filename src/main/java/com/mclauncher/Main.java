package com.mclauncher;

/**
 * 非 JavaFX 的入口：供 jpackage 生成的 exe 调用。
 * 主类若不继承 Application，JavaFX 允许从 classpath 加载。
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        LauncherApplication.main(args);
    }
}
