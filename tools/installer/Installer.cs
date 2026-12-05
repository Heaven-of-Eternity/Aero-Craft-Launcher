using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Management;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;

// Aero Craft Launcher 单文件安装器：
// 内嵌 payload.zip（app\ + runtime\ + Aero Craft Launcher.exe），解压到
// %LOCALAPPDATA%\Programs\ACL，保留 ACL-data 用户数据，创建快捷方式并启动。
internal static class Installer
{
    private const string AppName = "Aero Craft Launcher";

    private static readonly string LogPath =
        Path.Combine(Path.GetTempPath(), "acl-installer.log");

    private static void Log(string message)
    {
        try
        {
            File.AppendAllText(LogPath, DateTime.Now.ToString("HH:mm:ss") + " " + message + Environment.NewLine);
        }
        catch
        {
        }
    }

    private static void KillRunningInstances(string target)
    {
        try
        {
            using (ManagementObjectSearcher searcher = new ManagementObjectSearcher(
                "SELECT ProcessId, CommandLine FROM Win32_Process WHERE Name='java.exe' OR Name='javaw.exe' OR Name='Aero Craft Launcher.exe' OR Name='ACL.exe'"))
            {
                foreach (ManagementObject mo in searcher.Get())
                {
                    string cmd = Convert.ToString(mo["CommandLine"]);
                    if (cmd == null) { continue; }
                    if (cmd.IndexOf(target, StringComparison.OrdinalIgnoreCase) < 0) { continue; }
                    try
                    {
                        int pid = Convert.ToInt32(mo["ProcessId"]);
                        Process.GetProcessById(pid).Kill();
                        Log("killed pid=" + pid);
                    }
                    catch
                    {
                    }
                }
            }
        }
        catch (Exception ex)
        {
            Log("kill failed: " + ex.Message);
        }
    }

    [STAThread]
    private static void Main()
    {
        Log("start");
        Log("user=" + Environment.UserName + " targetBase=" + Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData));
        bool hasAclLauncher = false;
        try
        {
            string target = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "Programs", "ACL");
            Directory.CreateDirectory(target);
            Log("target=" + target);

            // 先结束正在运行的启动器，否则 jar/exe 被占用会“访问被拒绝”
            KillRunningInstances(target);
            Thread.Sleep(1200);

            // 直接从内嵌资源解压，不写临时文件（临时目录可能被安全软件拦截）
            using (Stream res = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
            {
                if (res == null)
                {
                    Log("resource missing");
                    MessageBox.Show("安装包损坏：找不到内嵌数据。", AppName, MessageBoxButtons.OK, MessageBoxIcon.Error);
                    return;
                }
                Log("resource found");
                using (ZipArchive zip = new ZipArchive(res, ZipArchiveMode.Read))
                {
                    Log("entries=" + zip.Entries.Count);
                    foreach (ZipArchiveEntry entry in zip.Entries)
                    {
                        string dest = Path.Combine(target, entry.FullName);
                        if (entry.FullName.EndsWith("/") || entry.FullName.EndsWith("\\"))
                        {
                            Directory.CreateDirectory(dest);
                            continue;
                        }
                        Directory.CreateDirectory(Path.GetDirectoryName(dest));
                        for (int i = 0; i < 5; i++)
                        {
                            try
                            {
                                entry.ExtractToFile(dest, true);
                                break;
                            }
                            catch (IOException)
                            {
                                if (i == 4)
                                {
                                    Log("denied: " + entry.FullName);
                                    throw;
                                }
                                Thread.Sleep(400);
                            }
                        }
                        if (string.Equals(entry.FullName, "ACL.exe", StringComparison.OrdinalIgnoreCase))
                        {
                            hasAclLauncher = true;
                        }
                    }
                }
            }

            // 精简版 payload 里有 ACL.exe；完整版才有 Aero Craft Launcher.exe
            string exe = hasAclLauncher
                ? Path.Combine(target, "ACL.exe")
                : Path.Combine(target, "Aero Craft Launcher.exe");
            if (!File.Exists(exe))
            {
                exe = Path.Combine(target, "Aero Craft Launcher.exe");
            }
            Log("extract done, exe exists=" + File.Exists(exe));

            // 精简版：清掉之前完整版留下的 runtime 和 Aero 启动器，省磁盘
            if (hasAclLauncher)
            {
                try
                {
                    string oldExe = Path.Combine(target, "Aero Craft Launcher.exe");
                    if (File.Exists(oldExe)) File.Delete(oldExe);
                    string oldRuntime = Path.Combine(target, "runtime");
                    if (Directory.Exists(oldRuntime)) Directory.Delete(oldRuntime, true);
                }
                catch
                {
                }
            }

            CreateShortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Desktop), AppName + ".lnk"), exe, target);
            CreateShortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), AppName + ".lnk"), exe, target);

            // 清掉旧实例锁，避免安装器启动时被“启动器已在运行”拦下
            try
            {
                File.Delete(Path.Combine(target, "ACL-data", "launcher.lock"));
            }
            catch
            {
            }

            if (File.Exists(exe))
            {
                Process.Start(new ProcessStartInfo(exe) { WorkingDirectory = target });
            }
        }
        catch (Exception ex)
        {
            Log("ERROR " + ex);
            MessageBox.Show("安装失败：" + ex.Message, AppName, MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }

    private static void CreateShortcut(string lnkPath, string exe, string workingDir)
    {
        try
        {
            Type shellType = Type.GetTypeFromProgID("WScript.Shell");
            object shell = Activator.CreateInstance(shellType);
            object shortcut = shellType.InvokeMember("CreateShortcut",
                BindingFlags.InvokeMethod, null, shell, new object[] { lnkPath });
            Type sc = shortcut.GetType();
            sc.InvokeMember("TargetPath", BindingFlags.SetProperty, null, shortcut, new object[] { exe });
            sc.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, shortcut, new object[] { workingDir });
            sc.InvokeMember("IconLocation", BindingFlags.SetProperty, null, shortcut, new object[] { exe + ",0" });
            sc.InvokeMember("Description", BindingFlags.SetProperty, null, shortcut, new object[] { AppName });
            sc.InvokeMember("Save", BindingFlags.InvokeMethod, null, shortcut, null);
        }
        catch
        {
            // 快捷方式失败不影响安装
        }
    }
}
