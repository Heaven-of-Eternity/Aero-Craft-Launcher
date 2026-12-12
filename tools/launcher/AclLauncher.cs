using System;
using System.Diagnostics;
using System.IO;
using System.Collections.Generic;
using Microsoft.Win32;

static class AclLauncher
{
    static List<string> Candidates()
    {
        var list = new List<string>();
        // 自包含包：运行时在 <启动器目录>\runtime\bin
        list.Add(Path.Combine(AppDomain.CurrentDomain.BaseDirectory,
            "runtime", "bin", "javaw.exe"));
        foreach (var env in new[] { "JAVA_HOME", "JDK_HOME" })
        {
            var v = Environment.GetEnvironmentVariable(env);
            if (!string.IsNullOrWhiteSpace(v)) list.Add(Path.Combine(v.Trim('"'), "bin", "javaw.exe"));
        }
        var path = Environment.GetEnvironmentVariable("PATH") ?? "";
        foreach (var p in path.Split(';'))
        {
            if (string.IsNullOrWhiteSpace(p)) continue;
            try { list.Add(Path.Combine(p.Trim(), "javaw.exe")); } catch { }
        }
        foreach (var key in new[] {
            @"SOFTWARE\JavaSoft\JDK", @"SOFTWARE\JavaSoft\Java Development Kit",
            @"SOFTWARE\JavaSoft\JRE", @"SOFTWARE\JavaSoft\Java Runtime Environment" })
        {
            try
            {
                using (var root = Registry.LocalMachine.OpenSubKey(key))
                {
                    if (root == null) continue;
                    foreach (var sub in root.GetSubKeyNames())
                    {
                        using (var k = root.OpenSubKey(sub))
                        {
                            var home = k == null ? null : k.GetValue("JavaHome") as string;
                            if (!string.IsNullOrWhiteSpace(home)) list.Add(Path.Combine(home, "bin", "javaw.exe"));
                        }
                    }
                }
            }
            catch { }
        }
        var vendors = new[] { "Java", "Zulu", "Eclipse Adoptium", "Amazon Corretto",
            "Microsoft", "BellSoft", "Semeru", "Eclipse Foundation" };
        var roots = new List<string>();
        foreach (var env in new[] { "ProgramFiles", "ProgramFiles(x86)" })
        {
            var v = Environment.GetEnvironmentVariable(env);
            if (!string.IsNullOrWhiteSpace(v)) roots.Add(v);
        }
        foreach (var d in DriveInfo.GetDrives())
        {
            if (d.DriveType != DriveType.Fixed || !d.IsReady) continue;
            roots.Add(Path.Combine(d.RootDirectory.FullName, "Program Files"));
            roots.Add(Path.Combine(d.RootDirectory.FullName, "Program Files (x86)"));
        }
        foreach (var root in roots)
        {
            foreach (var vendor in vendors)
            {
                try
                {
                    var vd = Path.Combine(root, vendor);
                    if (!Directory.Exists(vd)) continue;
                    foreach (var sub in Directory.GetDirectories(vd))
                        list.Add(Path.Combine(sub, "bin", "javaw.exe"));
                }
                catch { }
            }
        }
        var user = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        try
        {
            var jdks = Path.Combine(user, ".jdks");
            if (Directory.Exists(jdks))
                foreach (var sub in Directory.GetDirectories(jdks))
                    list.Add(Path.Combine(sub, "bin", "javaw.exe"));
        }
        catch { }
        return list;
    }

    static int Major(string javaExe)
    {
        try
        {
            var psi = new ProcessStartInfo(javaExe.Replace("javaw.exe", "java.exe"), "-version")
            {
                UseShellExecute = false,
                RedirectStandardError = true,
                RedirectStandardOutput = true,
                CreateNoWindow = true
            };
            using (var p = Process.Start(psi))
            {
                var text = p.StandardError.ReadToEnd() + p.StandardOutput.ReadToEnd();
                p.WaitForExit(4000);
                var m = System.Text.RegularExpressions.Regex.Match(text,
                    "version \"(\\d+)(?:\\.(\\d+))?");
                if (!m.Success) return -1;
                int major = int.Parse(m.Groups[1].Value);
                if (major == 1 && m.Groups[2].Success) return int.Parse(m.Groups[2].Value);
                return major;
            }
        }
        catch { return -1; }
    }

    static string FindBest()
    {
        string best = null;
        int bestMajor = -1;
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var c in Candidates())
        {
            string exe;
            try { exe = Path.GetFullPath(c); } catch { continue; }
            if (!File.Exists(exe) || !seen.Add(exe)) continue;
            int major = Major(exe);
            if (major < 21) continue;
            if (major == 21) return exe;
            if (major > bestMajor && bestMajor != 21) { best = exe; bestMajor = major; }
        }
        return best;
    }

    [STAThread]
    static void Main(string[] args)
    {
        var dir = AppDomain.CurrentDomain.BaseDirectory;
        // 完整包身份：CI 写入 .bundled；有标记却没有 runtime = 包损坏
        bool isBundled = File.Exists(Path.Combine(dir, ".bundled"));
        bool hasRuntime = File.Exists(Path.Combine(dir, "runtime", "bin", "javaw.exe"));
        if (isBundled && !hasRuntime)
        {
            System.Windows.Forms.MessageBox.Show(
                "安装包不完整：缺少内置 Java 运行时。\n\n"
                + "请删除本目录后重新解压，或重新下载 ACL-*-portable-with-java.zip。",
                "Aero Craft Launcher",
                System.Windows.Forms.MessageBoxButtons.OK,
                System.Windows.Forms.MessageBoxIcon.Error);
            return;
        }
        string java = FindBest();
        if (java == null)
        {
            System.Windows.Forms.MessageBox.Show(
                isBundled
                    ? "安装包不完整：内置 Java 运行时无法使用。\n\n请重新下载 with-java 包。"
                    : "未找到 Java 21 或更高版本。\n\n可安装 JDK 21，"
                      + "或下载 ACL-*-portable-with-java.zip / Setup-with-java.exe。",
                "Aero Craft Launcher",
                System.Windows.Forms.MessageBoxButtons.OK,
                System.Windows.Forms.MessageBoxIcon.Error);
            return;
        }
        var bundledRuntime = Path.Combine(dir, "runtime");
        // 自包含包：lib/* + lib/javafx/*；旧版：app/*（javafx jar 已平铺）
        string classPath;
        if (Directory.Exists(bundledRuntime))
        {
            classPath = Path.Combine(dir, "lib", "*") + ";"
                    + Path.Combine(dir, "lib", "javafx", "*");
        }
        else
        {
            classPath = Path.Combine(dir, "app", "*");
        }
        // 用 java.exe + CREATE_NO_WINDOW：javaw 没有控制台，子进程（浏览器）会启动后立即退出
        var psi = new ProcessStartInfo(java.Replace("javaw.exe", "java.exe"))
        {
            UseShellExecute = false,
            CreateNoWindow = true,
            WorkingDirectory = dir
        };
        // 常驻 GUI：堆给足、开 C2、用 G1；不要用命令行工具那套 256M/SerialGC/C1-only
        var sb = new System.Text.StringBuilder();
        // 小堆 + 少线程：SerialGC 免去 G1 的 RS/GC 线程开销，Xss512k 已用 NBT 512 层验证
        sb.Append("-Xms96M -Xmx512M -XX:MaxMetaspaceSize=128M ");
        sb.Append("-XX:+UseSerialGC -Xss512k -XX:-UsePerfData ");
        sb.Append("-Dprism.vsync=true ");
        sb.Append("-Dacl.home=\"").Append(Path.Combine(dir, "ACL-data")).Append("\" ");
        sb.Append("-cp \"").Append(classPath).Append("\" ");
        sb.Append("com.mclauncher.Main");
        foreach (var a in args) sb.Append(" ").Append(a);
        psi.Arguments = sb.ToString();
        Process.Start(psi);
    }
}
