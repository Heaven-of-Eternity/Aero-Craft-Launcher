@echo off
set "LOG=%TEMP%\acl-install.log"
echo [%DATE% %TIME%] start > "%LOG%"
set "TARGET=%LOCALAPPDATA%\Programs\ACL"
if not exist "%TARGET%" mkdir "%TARGET%"
echo [%DATE% %TIME%] stop old >> "%LOG%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-Process -Name 'Aero Craft Launcher','ACL' -ErrorAction SilentlyContinue | Stop-Process -Force" >> "%LOG%" 2>&1
echo [%DATE% %TIME%] expand >> "%LOG%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%~dp0ACL.zip' -DestinationPath '%TARGET%' -Force" >> "%LOG%" 2>&1
echo [%DATE% %TIME%] expand-rc=%errorlevel% >> "%LOG%"
if exist "%TARGET%\runtime" rmdir /s /q "%TARGET%\runtime" >> "%LOG%" 2>&1
if exist "%TARGET%\Aero Craft Launcher.exe" del /q "%TARGET%\Aero Craft Launcher.exe" >> "%LOG%" 2>&1
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-ChildItem -LiteralPath '%TARGET%' -Recurse -File | Unblock-File" >> "%LOG%" 2>&1
echo [%DATE% %TIME%] launch >> "%LOG%"
start "" "%TARGET%\ACL.exe"
echo [%DATE% %TIME%] done >> "%LOG%"
exit /b 0
