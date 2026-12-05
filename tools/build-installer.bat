@echo off
rem Build single-file installer: embeds app/ and runtime/ and unpacks to %LOCALAPPDATA%\Programs\ACL
setlocal
set ROOT=%~dp0..
set INST=%LOCALAPPDATA%\Programs\ACL
set STAGE=%ROOT%\build\installer-stage
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe
set OUT=%ROOT%\build\AeroCraftLauncher-Setup-1.03-beta5.2.exe

if exist "%STAGE%" rmdir /s /q "%STAGE%"
mkdir "%STAGE%"
robocopy "%INST%\app" "%STAGE%\app" /E /NFL /NDL /NJH /NJS >nul
robocopy "%INST%\runtime" "%STAGE%\runtime" /E /NFL /NDL /NJH /NJS >nul
copy /y "%INST%\Aero Craft Launcher.exe" "%STAGE%\" >nul

powershell -NoProfile -Command "Compress-Archive -Path '%STAGE%\*' -DestinationPath '%ROOT%\build\acl-payload.zip' -Force"

"%CSC%" /nologo /target:winexe /out:"%OUT%" /win32icon:"%ROOT%\tools\launcher\acl.ico" /resource:"%ROOT%\build\acl-payload.zip",payload.zip /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Management.dll "%ROOT%\tools\installer\Installer.cs"
if errorlevel 1 exit /b 1

powershell -NoProfile -ExecutionPolicy Bypass -Command "$c=Get-ChildItem Cert:\CurrentUser\My | Where-Object { $_.Subject -eq 'CN=Aero Craft Launcher, O=ACL' -and $_.HasPrivateKey } | Select-Object -First 1; if($c){ (Get-Item '%OUT%').Attributes='Normal'; Set-AuthenticodeSignature -FilePath '%OUT%' -Certificate $c -HashAlgorithm SHA256 | Out-Null }"
echo output: %OUT%
