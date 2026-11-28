@echo off
rem Build the tiny native launcher (requires .NET Framework 4)
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
"%CSC%" /nologo /target:winexe /out:ACL.exe /r:System.Windows.Forms.dll AclLauncher.cs
