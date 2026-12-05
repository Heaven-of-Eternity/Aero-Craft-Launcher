@echo off
rem 打包为带图标、进程名为 Aero Craft Launcher 的 app-image
setlocal
set JAVA_HOME=C:\\Program Files\Zulu\zulu-21
set ROOT=%~dp0..
cd /d "%ROOT%"
call gradlew.bat installDist -PaclVersion=1.03-beta5.2 --console=plain || exit /b 1
rmdir /s /q build\jp-input 2>nul
mkdir build\jp-input
copy /y build\install\MinecraftLauncher\lib\*.jar build\jp-input\ >nul
copy /y build\install\MinecraftLauncher\lib\javafx\*.jar build\jp-input\ >nul
rmdir /s /q build\jpackage 2>nul
"%JAVA_HOME%\bin\jpackage.exe" --type app-image --name "Aero Craft Launcher" --app-version 1.03.0 --input build\jp-input --main-jar ACL-1.03-beta5.2.jar --main-class com.mclauncher.Main --icon tools\launcher\acl.ico --dest build\jpackage --java-options "-Dacl.home=$APPDIR/../ACL-data" --java-options "-Dfile.encoding=UTF-8"
echo output: build\jpackage\Aero Craft Launcher
