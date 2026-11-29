@echo off
set "TARGET=%LOCALAPPDATA%\Programs\ACL"
if not exist "%TARGET%" mkdir "%TARGET%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%~dp0ACL.zip' -DestinationPath '%TARGET%' -Force"
if errorlevel 1 exit /b 1
start "" "%TARGET%\ACL.exe"
exit /b 0
