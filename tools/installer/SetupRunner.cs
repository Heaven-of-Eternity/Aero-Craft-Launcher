using System;
using System.Diagnostics;
using System.IO;
class SetupRunner {
  static void Main() {
    string dir = Path.GetDirectoryName(typeof(SetupRunner).Assembly.Location);
    var psi = new ProcessStartInfo("cmd.exe", "/c \"" + Path.Combine(dir, "install.cmd") + "\"");
    psi.UseShellExecute = false;
    psi.CreateNoWindow = true;
    psi.WorkingDirectory = dir;
    Process.Start(psi).WaitForExit();
  }
}
