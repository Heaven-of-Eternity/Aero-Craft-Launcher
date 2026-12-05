@echo off
set "TARGET=%LOCALAPPDATA%\Programs\ACL"
if not exist "%TARGET%" mkdir "%TARGET%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-Process -Name 'Aero Craft Launcher','ACL' -ErrorAction SilentlyContinue | Stop-Process -Force" >nul 2>&1
xcopy /E /I /Y "%~dp0app" "%TARGET%\app" >nul
copy /Y "%~dp0ACL.exe" "%TARGET%\ACL.exe" >nul
if exist "%TARGET%\runtime" rmdir /s /q "%TARGET%\runtime"
if exist "%TARGET%\Aero Craft Launcher.exe" del /q "%TARGET%\Aero Craft Launcher.exe"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-ChildItem -LiteralPath '%TARGET%' -Recurse -File | Unblock-File" >nul 2>&1
powershell -NoProfile -ExecutionPolicy Bypass -Command "$s=New-Object -ComObject WScript.Shell; foreach($p in @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs'))){ $l=Join-Path $p 'Aero Craft Launcher.lnk'; $sc=$s.CreateShortcut($l); $sc.TargetPath=Join-Path $env:LOCALAPPDATA 'Programs\ACL\ACL.exe'; $sc.WorkingDirectory=Join-Path $env:LOCALAPPDATA 'Programs\ACL'; $sc.IconLocation=(Join-Path $env:LOCALAPPDATA 'Programs\ACL\ACL.exe')+',0'; $sc.Save() }"
start "" "%TARGET%\ACL.exe"
