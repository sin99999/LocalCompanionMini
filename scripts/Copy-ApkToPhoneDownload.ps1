# Copy a local APK into the phone Download folder over MTP (no adb).
param(
    [Parameter(Mandatory = $true)]
    [string] $ApkPath,
    [Parameter(Mandatory = $true)]
    [string] $PhoneName,
    [string] $DestFileName = '',
    [int] $TimeoutSec = 180
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $ApkPath)) {
    throw "APK not found: $ApkPath"
}

$src = (Resolve-Path -LiteralPath $ApkPath).Path
$srcLen = (Get-Item -LiteralPath $src).Length
if ([string]::IsNullOrWhiteSpace($DestFileName)) {
    $DestFileName = [IO.Path]::GetFileName($src)
}

function Get-ChildByName($folder, [string[]] $names) {
    foreach ($item in $folder.Items()) {
        foreach ($n in $names) {
            if ($item.Name -eq $n) { return $item }
        }
    }
    return $null
}

$shell = New-Object -ComObject Shell.Application
$computer = $shell.NameSpace(17)
if (-not $computer) { throw 'This PC namespace missing' }

$phoneItem = Get-ChildByName $computer @($PhoneName)
if (-not $phoneItem) {
    throw "Phone '$PhoneName' is not under This PC. Use USB file transfer (not charging-only)."
}

$storage = Get-ChildByName $phoneItem.GetFolder @('内部共有ストレージ', 'Internal shared storage', 'Phone')
if (-not $storage) { throw 'Internal shared storage folder not found' }

$download = Get-ChildByName $storage.GetFolder @('Download', 'Downloads', 'ダウンロード')
if (-not $download) { throw 'Download folder not found on phone' }

$destFolder = $download.GetFolder

Write-Host "Copying $src ($srcLen bytes) -> ${PhoneName}/Download/$DestFileName"

$copyFrom = $src
$temp = $null
if ((Split-Path -Leaf $src) -ne $DestFileName) {
    $temp = Join-Path $env:TEMP $DestFileName
    Copy-Item -LiteralPath $src -Destination $temp -Force
    $copyFrom = $temp
}

$destFolder.CopyHere($copyFrom, 16 + 4 + 1024)

$deadline = (Get-Date).AddSeconds($TimeoutSec)
$ok = $false
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 1
    $got = $destFolder.ParseName($DestFileName)
    if ($got) {
        $size = $got.ExtendedProperty('System.Size')
        if (-not $size) {
            try { $size = $got.Size } catch { $size = 0 }
        }
        if ($size -eq $srcLen) {
            $ok = $true
            break
        }
        Write-Host "  waiting size=$size / $srcLen"
    }
}

if ($temp -and (Test-Path -LiteralPath $temp)) {
    Remove-Item -LiteralPath $temp -Force -ErrorAction SilentlyContinue
}

if (-not $ok) {
    throw "MTP copy timed out or size mismatch for $DestFileName"
}

Write-Host "Copied OK: Download/$DestFileName ($srcLen bytes)"
