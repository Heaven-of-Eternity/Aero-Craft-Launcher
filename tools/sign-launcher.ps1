# 为 Aero Craft Launcher 生成/使用自签名代码签名证书并签名 exe
# 用法（管理员 PowerShell）：
#   powershell -ExecutionPolicy Bypass -File tools\sign-launcher.ps1
# 说明：
#   - 证书只对本机有效（已加入“受信任的根”和“受信任的发布者”）；
#   - 分发给别人时，对方需要导入 tools\launcher\ACL-CodeSigning.cer 才会显示发布者；
#   - 要面向公众彻底消除“未知发布者”，需要购买正式的代码签名证书。

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$subject = "CN=Aero Craft Launcher, O=ACL"
$cerPath = Join-Path $root "tools\launcher\ACL-CodeSigning.cer"

$cert = Get-ChildItem Cert:\CurrentUser\My |
    Where-Object { $_.Subject -eq $subject -and $_.HasPrivateKey } |
    Select-Object -First 1
if (-not $cert) {
    $cert = New-SelfSignedCertificate -Type CodeSigningCert -Subject $subject `
        -KeyUsage DigitalSignature -FriendlyName "ACL Code Signing" `
        -CertStoreLocation Cert:\CurrentUser\My -NotAfter (Get-Date).AddYears(5)
    Write-Host "已创建证书: $($cert.Thumbprint)"
} else {
    Write-Host "使用已有证书: $($cert.Thumbprint)"
}

Export-Certificate -Cert $cert -FilePath $cerPath -Force | Out-Null

foreach ($store in @("Cert:\LocalMachine\Root", "Cert:\LocalMachine\TrustedPublisher")) {
    $existing = Get-ChildItem $store | Where-Object { $_.Thumbprint -eq $cert.Thumbprint }
    if (-not $existing) {
        Import-Certificate -FilePath $cerPath -CertStoreLocation $store | Out-Null
        Write-Host "已导入 $store"
    }
}

$targets = @(
    (Join-Path $root "build\jpackage\Aero Craft Launcher\Aero Craft Launcher.exe"),
    "$env:LOCALAPPDATA\Programs\ACL\Aero Craft Launcher.exe"
)
foreach ($exe in $targets) {
    if (-not (Test-Path $exe)) { continue }
    (Get-Item $exe).Attributes = "Normal"
    $sig = Set-AuthenticodeSignature -FilePath $exe -Certificate $cert -HashAlgorithm SHA256
    $check = Get-AuthenticodeSignature $exe
    Write-Host ("签名 " + $exe + " -> " + $check.Status)
}
