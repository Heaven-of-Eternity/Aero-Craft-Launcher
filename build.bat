@echo off
REM 构建可分发包：产物在 build\install\MinecraftLauncher
cd /d "%~dp0"
call gradlew.bat installDist --console=plain
if errorlevel 1 (
    echo.
    echo 构建失败：请确认已安装 JDK 21 并配置 JAVA_HOME。
    pause
    exit /b 1
)
echo.
echo 构建完成：%~dp0build\install\MinecraftLauncher\bin\MinecraftLauncher.bat
pause
