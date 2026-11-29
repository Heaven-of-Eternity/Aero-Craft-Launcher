param([string]$Version = "1.02")
$ErrorActionPreference = "Stop"
$root = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
Set-Location $root
$env:JAVA_HOME = $env:JAVA_HOME
& .\gradlew.bat installDist "-PaclVersion=$Version"
$lib = "build\install\MinecraftLauncher\lib"
$stage = "build\releasestage"
Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$stage\app" | Out-Null
$csc = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
& $csc /nologo /target:winexe "/out:$stage\ACL.exe" /r:System.Windows.Forms.dll tools\launcher\AclLauncher.cs
& $csc /nologo /target:winexe "/out:$stage\SetupRunner.exe" tools\installer\SetupRunner.cs
Copy-Item "$lib\*.jar" "$stage\app"
Copy-Item "$lib\javafx\*.jar" "$stage\app"
Copy-Item tools\installer\install.cmd $stage
$payload = "build\payload"
Remove-Item -Recurse -Force $payload -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $payload | Out-Null
Compress-Archive -Path "$stage\*" -DestinationPath "$payload\ACL.zip" -Force
$sed = @"
[Version]
Class=IEXPRESS
SEDVersion=3
[Options]
PackagePurpose=InstallApp
ShowInstallProgramWindow=0
HideExtractAnimation=1
UseLongFileName=1
InsideCompressed=1
CAB_FixedSize=0
CAB_ResvCodeSigning=0
RebootMode=N
InstallPrompt=
DisplayLicense=
FinishMessage=
TargetName=$root\build\ACL-Setup-$Version.exe
FriendlyName=ACL
AppLaunched=SetupRunner.exe
PostInstallCmd=<None>
AdminQuietInstCmd=
UserQuietInstCmd=
SourceFiles=SourceFiles
[Strings]
FILE0="ACL.zip"
FILE1="install.cmd"
FILE2="SetupRunner.exe"
[SourceFiles]
SourceFiles0=$payload\
[SourceFiles0]
%FILE0%=
%FILE1%=
%FILE2%=
"@
$sed | Set-Content "$payload\acl.sed" -Encoding ascii
& "$env:WINDIR\System32\iexpress.exe" /N /Q "$payload\acl.sed"
Compress-Archive -Path "build\ACL-Setup-$Version.exe" -DestinationPath "build\ACL-$Version-Setup.zip" -Force
Write-Host "Built build\ACL-Setup-$Version.exe"
