@echo off
set "TARGET=%LOCALAPPDATA%\Programs\ACL"
if not exist "%TARGET%" mkdir "%TARGET%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-Process -Name 'Aero Craft Launcher','ACL' -ErrorAction SilentlyContinue | Stop-Process -Force" >nul 2>&1
rem Thin package uses app\, bundled uses lib\; copy whichever exists
if exist "%~dp0app" xcopy /E /I /Y "%~dp0app" "%TARGET%\app" >nul
if exist "%~dp0lib" xcopy /E /I /Y "%~dp0lib" "%TARGET%\lib" >nul
copy /Y "%~dp0ACL.exe" "%TARGET%\ACL.exe" >nul
if exist "%~dp0.bundled" copy /Y "%~dp0.bundled" "%TARGET%\.bundled" >nul
rem Bundled package carries runtime\; thin package has no runtime directory
if exist "%~dp0runtime" (
    if exist "%TARGET%\runtime" rmdir /s /q "%TARGET%\runtime"
    xcopy /E /I /Y "%~dp0runtime" "%TARGET%\runtime" >nul
) else (
    rem Switching from bundled to thin: drop old runtime and identity marker
    if exist "%TARGET%\runtime" rmdir /s /q "%TARGET%\runtime"
    if exist "%TARGET%\.bundled" del /q "%TARGET%\.bundled"
)
if exist "%TARGET%\Aero Craft Launcher.exe" del /q "%TARGET%\Aero Craft Launcher.exe"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-ChildItem -LiteralPath '%TARGET%' -Recurse -File | Unblock-File" >nul 2>&1
powershell -NoProfile -ExecutionPolicy Bypass -Command "$s=New-Object -ComObject WScript.Shell; foreach($p in @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs'))){ $l=Join-Path $p 'Aero Craft Launcher.lnk'; $sc=$s.CreateShortcut($l); $sc.TargetPath=Join-Path $env:LOCALAPPDATA 'Programs\ACL\ACL.exe'; $sc.WorkingDirectory=Join-Path $env:LOCALAPPDATA 'Programs\ACL'; $sc.IconLocation=(Join-Path $env:LOCALAPPDATA 'Programs\ACL\ACL.exe')+',0'; $sc.Save() }"
start "" "%TARGET%\ACL.exe"
