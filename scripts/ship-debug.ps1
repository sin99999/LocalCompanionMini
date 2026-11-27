# Review → test → assembleDebug → copy APK to phone Download.
param(
    [string] $PhoneName = $env:ANDROID_MTP_PHONE_NAME,
    [switch] $SkipCopy
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    $defaultJbr = 'C:\Program Files\Android\Android Studio\jbr'
    if (Test-Path -LiteralPath $defaultJbr) {
        $env:JAVA_HOME = $defaultJbr
    }
}
if ([string]::IsNullOrWhiteSpace($env:ANDROID_HOME)) {
    if (-not [string]::IsNullOrWhiteSpace($env:ANDROID_SDK_ROOT)) {
        $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
    } elseif (-not [string]::IsNullOrWhiteSpace($env:LOCALAPPDATA)) {
        $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    }
}

Write-Host '== verify public ready =='
& (Join-Path $PSScriptRoot 'verify-public-ready.ps1')
if ($LASTEXITCODE -ne 0) { throw "verify-public-ready failed: $LASTEXITCODE" }

Write-Host '== test =='
& .\gradlew.bat testDebugUnitTest --quiet
if ($LASTEXITCODE -ne 0) { throw "testDebugUnitTest failed: $LASTEXITCODE" }

Write-Host '== assemble =='
& .\gradlew.bat assembleDebug --quiet
if ($LASTEXITCODE -ne 0) { throw "assembleDebug failed: $LASTEXITCODE" }

$apk = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path -LiteralPath $apk)) { throw "APK missing: $apk" }

$stamp = Get-Date -Format 'HHmm'
$destName = "LocalCompanionMini-$stamp.apk"

if ($SkipCopy) {
    Write-Host "Built $apk (copy skipped). Dest name would be $destName"
    exit 0
}

if ([string]::IsNullOrWhiteSpace($PhoneName)) {
    Write-Host "Built $apk. Pass -PhoneName '<device name>' or set ANDROID_MTP_PHONE_NAME to copy over MTP."
    exit 0
}

Write-Host '== copy to phone Download =='
& (Join-Path $PSScriptRoot 'Copy-ApkToPhoneDownload.ps1') -ApkPath $apk -PhoneName $PhoneName -DestFileName $destName
Write-Host "Device review is still manual. Look for Download\$destName then install."
