# 便携打包：生成 "Aero Craft Launcher" 应用目录（exe + 精简运行时）
# 运行后直接把整个文件夹拷到任意盘，双击 exe 即在同目录生成 ACL-data。
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Definition
$javaHome = 'C:\Program Files\Zulu\zulu-21'
$jpackage = Join-Path $javaHome 'bin\jpackage.exe'
$dist = Join-Path $root 'build\install\MinecraftLauncher'
$staging = Join-Path $root 'build\package-staging'
$out = Join-Path $root 'build\package'
if (Test-Path $staging) { Remove-Item $staging -Recurse -Force }
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Path $staging | Out-Null
Copy-Item "$dist\lib\*" $staging -Recurse -Force
& $jpackage --type app-image `
  --name 'AeroCraftLauncher' `
  --app-version '1.0.0' `
  --vendor 'Aero Craft' `
  --input $staging `
  --main-jar 'ACL-1.0.0.jar' `
  --main-class 'com.mclauncher.LauncherApplication' `
  --java-options '--module-path $APPDIR\javafx --add-modules javafx.controls' `
  --java-options '-Dfile.encoding=UTF-8' `
  --dest $out
Write-Host "完成：$out\AeroCraftLauncher"
