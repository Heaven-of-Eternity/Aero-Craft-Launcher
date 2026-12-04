@echo off
set "TARGET=%LOCALAPPDATA%\Programs\ACL"
if not exist "%TARGET%" mkdir "%TARGET%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%~dp0ACL.zip' -DestinationPath '%TARGET%' -Force"
if errorlevel 1 exit /b 1
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-ChildItem -LiteralPath '%TARGET%' -Recurse -File | Unblock-File" >nul 2>&1
start "" "%TARGET%\ACL.exe"
exit /b 0
