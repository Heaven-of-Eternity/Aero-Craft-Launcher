@echo off
rem Build portable zip (~15MB): ACL.exe + app jars + install.bat
setlocal
set ROOT=%~dp0..
set STAGE=%ROOT%\build\portable
if exist "%STAGE%" rmdir /s /q "%STAGE%"
mkdir "%STAGE%\app"
copy /y "%ROOT%\tools\launcher\ACL.exe" "%STAGE%\" >nul
copy /y "%ROOT%\build\install\MinecraftLauncher\lib\*.jar" "%STAGE%\app\" >nul
copy /y "%ROOT%\build\install\MinecraftLauncher\lib\javafx\*.jar" "%STAGE%\app\" >nul
copy /y "%ROOT%\tools\installer\install.bat" "%STAGE%\" >nul
powershell -NoProfile -Command "Compress-Archive -Path '%STAGE%\*' -DestinationPath '%ROOT%\build\AeroCraftLauncher-1.03-beta5.2-portable.zip' -Force"
echo output: build\AeroCraftLauncher-1.03-beta5.2-portable.zip
