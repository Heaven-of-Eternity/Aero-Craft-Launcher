package com.mclauncher;

/**
 * 启动器对外名称单一事实来源（Single Source of Truth）。
 * 全项目对外显示名称、数据目录、日志、User-Agent、构建产物等一律引用本类常量，
 * 禁止散落硬编码旧名称。
 */
public final class AppInfo {

    /** 对外简称 */
    public static final String SHORT = "ACL";

    /** 对外全称 */
    public static final String FULL = "Aero Craft Launcher";

    /** 游戏日志/命令行里展示的产品名 */
    public static final String BRAND = FULL;

    /** 小写标识：数据目录/日志文件名/User-Agent 使用 */
    public static final String ID = "acl";

    /** 版本号 */
    public static final String VERSION = resolveVersion();

    /** 构建对应的 git 提交短哈希（dev 表示本地未打包） */
    public static final String COMMIT = resolveCommit();

    private static String resolveCommit() {
        try (var in = AppInfo.class.getResourceAsStream("/version.properties")) {
            if (in != null) {
                var props = new java.util.Properties();
                props.load(in);
                return props.getProperty("commit", "").trim();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String resolveVersion() {
        String override = System.getProperty("acl.version");
        if (override != null && !override.isBlank()) {
            return override;
        }
        try (var in = AppInfo.class.getResourceAsStream("/version.properties")) {
            if (in != null) {
                var props = new java.util.Properties();
                props.load(in);
                String v = props.getProperty("version", "").trim();
                if (!v.isBlank() && !v.contains("${")) {
                    return v;
                }
            }
        } catch (Exception ignored) {
        }
        return "1.0.2";
    }

    private AppInfo() {
    }

    /** 窗口标题：Aero Craft Launcher — 1.0.0（对外显示全称，版本号走常量） */
    public static String title() {
        return FULL + " — " + VERSION;
    }
}
