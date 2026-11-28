@echo off
REM 一键运行：编译并从 Gradle 启动（需要 JDK 21+，首次会联网下载依赖）
cd /d "%~dp0"
call gradlew.bat run --console=plain
if errorlevel 1 (
    echo.
    echo 启动失败：请确认已安装 JDK 21 并配置 JAVA_HOME。
    pause
)
