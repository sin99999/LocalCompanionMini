# Review → test → assembleDebug → copy APK to phone Download.
param(
    [string] $PhoneName = $env:ANDROID_MTP_PHONE_NAME,
    [switch] $SkipCopy,
    [switch] $DiscoverPhone
)

function Get-ChildByName($folder, [string[]] $names) {
    if (-not $folder) { return $null }
    foreach ($item in @($folder.Items())) {
        foreach ($n in $names) {
            if ($item.Name -eq $n) { return $item }
        }
    }
    return $null
}

function Get-ConnectedMtpPhoneNames {
    $shell = New-Object -ComObject Shell.Application
    $computer = $shell.NameSpace(17)
    if (-not $computer) { return @() }
    $found = @()
    foreach ($item in @($computer.Items())) {
        $storage = Get-ChildByName $item.GetFolder @('内部共有ストレージ', 'Internal shared storage', 'Phone')
        if (-not $storage) { continue }
        $download = Get-ChildByName $storage.GetFolder @('Download', 'Downloads', 'ダウンロード')
        if ($download) { $found += $item.Name }
    }
    return $found
}

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

if ($DiscoverPhone) {
    $listed = @(Get-ConnectedMtpPhoneNames)
    if ($listed.Count -eq 0) { Write-Output 'none' } else { $listed | ForEach-Object { Write-Output $_ } }
    exit 0
}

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
    $connected = @(Get-ConnectedMtpPhoneNames)
    if ($connected.Count -eq 1) {
        $PhoneName = $connected[0]
        Write-Host "MTP phone: $PhoneName"
    } elseif ($connected.Count -eq 0) {
        Write-Host "Built $apk. No MTP phone with a Download folder is under This PC. APK was not copied."
        exit 0
    } else {
        Write-Host "Built $apk. More than one MTP phone is under This PC ($($connected -join ', ')). APK was not copied."
        exit 0
    }
}

Write-Host '== copy to phone Download =='
& (Join-Path $PSScriptRoot 'Copy-ApkToPhoneDownload.ps1') -ApkPath $apk -PhoneName $PhoneName -DestFileName $destName
Write-Host "Device review is still manual. Look for Download\$destName then install."
