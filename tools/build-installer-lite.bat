@echo off
rem Build lite installer (~17MB): uses system Java 21, no bundled runtime
setlocal
set ROOT=%~dp0..
set STAGE=%ROOT%\build\lite-stage
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe
set OUT=%ROOT%\build\AeroCraftLauncher-Setup-1.03-beta5.2-lite.exe

if exist "%STAGE%" rmdir /s /q "%STAGE%"
mkdir "%STAGE%\app"
copy /y "%ROOT%\tools\launcher\ACL.exe" "%STAGE%\" >nul
copy /y "%ROOT%\build\install\MinecraftLauncher\lib\*.jar" "%STAGE%\app\" >nul
copy /y "%ROOT%\build\install\MinecraftLauncher\lib\javafx\*.jar" "%STAGE%\app\" >nul

powershell -NoProfile -Command "Compress-Archive -Path '%STAGE%\*' -DestinationPath '%ROOT%\build\acl-payload-lite.zip' -Force"

"%CSC%" /nologo /target:winexe /out:"%OUT%" /win32icon:"%ROOT%\tools\launcher\acl.ico" /resource:"%ROOT%\build\acl-payload-lite.zip",payload.zip /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Management.dll "%ROOT%\tools\installer\Installer.cs"
if errorlevel 1 exit /b 1

powershell -NoProfile -ExecutionPolicy Bypass -Command "$c=Get-ChildItem Cert:\CurrentUser\My | Where-Object { $_.Subject -eq 'CN=Aero Craft Launcher, O=ACL' -and $_.HasPrivateKey } | Select-Object -First 1; if($c){ (Get-Item '%OUT%').Attributes='Normal'; Set-AuthenticodeSignature -FilePath '%OUT%' -Certificate $c -HashAlgorithm SHA256 | Out-Null }"
echo output: %OUT%
