package com.mclauncher.core;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** 设置里的「自定义命令」：启动前 / 包装 / 结束后。 */
public final class UserCommands {

    private UserCommands() {
    }

    /** 按空白切分（足够覆盖 optirun / primusrun 这类包装命令） */
    public static List<String> split(String raw) {
        List<String> tokens = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return tokens;
        }
        for (String token : raw.trim().split("\s+")) {
            if (!token.isBlank()) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    /**
     * 执行一条命令，输出逐行写入日志。
     * @return 进程退出码；命令为空时返回 0，异常返回 -1
     */
    public static int run(String raw, String stage, Consumer<String> log) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
            List<String> cmd = windows
                    ? List.of("cmd.exe", "/c", raw)
                    : List.of("sh", "-c", raw);
            log.accept("[ACL] 执行" + stage + "命令: " + raw);
            Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    log.accept("  │ " + line);
                }
            }
            int code = process.waitFor();
            log.accept("[ACL] " + stage + "命令结束（退出码 " + code + "）");
            return code;
        } catch (Exception e) {
            log.accept("[ACL] " + stage + "命令执行失败: " + e.getMessage());
            return -1;
        }
    }
}
