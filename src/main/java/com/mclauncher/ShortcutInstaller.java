package com.mclauncher;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 安装版首次启动时创建桌面快捷方式。
 * 安装器环境里 cscript/PowerShell 常拿不到桌面路径，这里在用户会话内执行一次。
 */
public final class ShortcutInstaller {

    private ShortcutInstaller() {
    }

    public static void ensure() {
        try {
            Path home = AppHome.home();
            Path exeDir = home.getParent();
            if (exeDir == null || !Files.isRegularFile(exeDir.resolve("ACL.exe"))) {
                return;
            }
            Path marker = home.resolve(".shortcut-created");
            if (Files.isRegularFile(marker)) {
                return;
            }
            String exe = exeDir.resolve("ACL.exe").toAbsolutePath().toString();
            String q = exe.replace("'", "''");
            String wd = exeDir.toAbsolutePath().toString().replace("'", "''");
            Path scriptFile = home.resolve("shortcut.ps1");
            Files.writeString(scriptFile, String.join("\n",
                    "$ErrorActionPreference = 'Stop'",
                    "$ws = New-Object -ComObject WScript.Shell",
                    "$p = Join-Path ([Environment]::GetFolderPath('Desktop')) 'ACL.lnk'",
                    "$s = $ws.CreateShortcut($p)",
                    "$s.TargetPath = '" + q + "'",
                    "$s.WorkingDirectory = '" + wd + "'",
                    "$s.Description = 'Aero Craft Launcher'",
                    "$s.Save()",
                    "if (-not (Test-Path $p)) { throw 'shortcut not created' }"));
            Process p = new ProcessBuilder("powershell", "-NoProfile",
                    "-ExecutionPolicy", "Bypass", "-File", scriptFile.toString())
                    .redirectErrorStream(true).start();
            boolean done = p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS)
                    && p.exitValue() == 0;
            try {
                Files.deleteIfExists(scriptFile);
            } catch (Exception ignored) {
            }
            if (done) {
                Files.writeString(marker, "1");
                AuditLog.write("install", "desktop shortcut created");
            }
        } catch (Exception e) {
            AuditLog.write("install", "shortcut failed: " + e);
        }
    }
}
