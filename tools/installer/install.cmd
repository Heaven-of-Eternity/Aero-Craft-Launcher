@echo off
set "TARGET=%LOCALAPPDATA%\Programs\ACL"
if not exist "%TARGET%" mkdir "%TARGET%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-Process -Name 'Aero Craft Launcher','ACL' -ErrorAction SilentlyContinue | Stop-Process -Force" >nul 2>&1
powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%~dp0ACL.zip' -DestinationPath '%TARGET%' -Force"
if errorlevel 1 exit /b 1
if exist "%TARGET%\runtime" rmdir /s /q "%TARGET%\runtime"
if exist "%TARGET%\Aero Craft Launcher.exe" del /q "%TARGET%\Aero Craft Launcher.exe"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-ChildItem -LiteralPath '%TARGET%' -Recurse -File | Unblock-File" >nul 2>&1
start "" "%TARGET%\ACL.exe"
exit /b 0
