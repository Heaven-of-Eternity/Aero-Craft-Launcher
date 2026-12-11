@echo off
setlocal
cd /d "%~dp0"
if not defined JAVA_HOME if exist "C:\Program Files\Zulu\zulu-21\bin\java.exe" set "JAVA_HOME=C:\Program Files\Zulu\zulu-21"
call gradlew.bat installDist --console=plain
if errorlevel 1 (
    echo.
    echo Build failed: install JDK 21 and set JAVA_HOME.
    pause
    exit /b 1
)
echo.
echo Build finished: %~dp0build\install\MinecraftLauncher\bin\MinecraftLauncher.bat
pause
