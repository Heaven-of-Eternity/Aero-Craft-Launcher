package com.mclauncher;

/** 极简命令行参数：--version / --help / --launch <实例> */
public final class CliArgs {

    public final String launchId;
    public final boolean showVersion;
    public final boolean showHelp;

    private CliArgs(String launchId, boolean showVersion, boolean showHelp) {
        this.launchId = launchId;
        this.showVersion = showVersion;
        this.showHelp = showHelp;
    }

    public static CliArgs parse(String[] args) {
        String launch = null;
        boolean version = false;
        boolean help = false;
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if ("--version".equals(a) || "-v".equals(a)) {
                    version = true;
                } else if ("--help".equals(a) || "-h".equals(a)) {
                    help = true;
                } else if ("--launch".equals(a) && i + 1 < args.length) {
                    launch = args[++i];
                } else if (a.startsWith("--launch=")) {
                    launch = a.substring("--launch=".length());
                }
            }
        }
        return new CliArgs(launch, version, help);
    }
}
