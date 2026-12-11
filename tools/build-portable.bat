@echo off
rem Build portable zip: ACL.exe + app jars + install.bat
rem Usage: tools\build-portable.bat [version]
rem   version omitted: derived from build/install/.../ACL-<version>.jar
setlocal
set ROOT=%~dp0..
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe

set LIB=%ROOT%\build\install\MinecraftLauncher\lib
if not exist "%LIB%" (
    echo build\install not found, run: gradlew installDist -PaclVersion=X.Y.Z
    exit /b 1
)

set VERSION=%~1
if "%VERSION%"=="" (
    for %%f in ("%LIB%\ACL-*.jar") do set JARNAME=%%~nf
    set VERSION=%JARNAME:ACL-=%
)
if "%VERSION%"=="" set VERSION=dev

set STAGE=%ROOT%\build\portable
if exist "%STAGE%" rmdir /s /q "%STAGE%"
mkdir "%STAGE%\app"

pushd "%ROOT%\tools\launcher"
"%CSC%" /nologo /target:winexe /out:"%ROOT%\tools\launcher\ACL.exe" /win32icon:"%ROOT%\tools\launcher\acl.ico" /r:System.Windows.Forms.dll AclLauncher.cs
popd
if errorlevel 1 exit /b 1

copy /y "%ROOT%\tools\launcher\ACL.exe" "%STAGE%\" >nul
copy /y "%LIB%\*.jar" "%STAGE%\app\" >nul
copy /y "%LIB%\javafx\*.jar" "%STAGE%\app\" >nul
copy /y "%ROOT%\tools\installer\install.bat" "%STAGE%\" >nul

powershell -NoProfile -Command "Compress-Archive -Path '%STAGE%\*' -DestinationPath '%ROOT%\build\ACL-%VERSION%-portable.zip' -Force"
if errorlevel 1 exit /b 1
echo output: build\ACL-%VERSION%-portable.zip
