@echo off
set DIR=%~dp0
start "" "%DIR%runtime\bin\javaw.exe" -Dacl.home=%APPDATA%\ACL -Djava.net.preferIPv6Addresses=true ^
  --module-path "%DIR%lib\javafx" --add-modules javafx.controls ^
  -classpath "%DIR%lib\*" com.mclauncher.LauncherApplication
