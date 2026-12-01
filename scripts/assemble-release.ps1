# Build the signed release APK. The keystore stays outside this repository.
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

$props = Join-Path $env:USERPROFILE '.android\localcompanion-mini-release.properties'
if (-not (Test-Path -LiteralPath $props)) {
    throw "Release signing file is missing."
}

Write-Host '== test =='
& .\gradlew.bat testDebugUnitTest --quiet
if ($LASTEXITCODE -ne 0) { throw "testDebugUnitTest failed: $LASTEXITCODE" }

$room = & (Join-Path $PSScriptRoot 'build-room.ps1')
$heapMb = 4096
$mode = 'sequential'
foreach ($line in $room) {
    Write-Host $line
    if ($line -like 'HEAP_MB=*') { $heapMb = [int]$line.Substring(8) }
    if ($line -like 'MODE=*') { $mode = $line.Substring(5) }
}
if ($mode -eq 'sequential') {
    Write-Host 'Free memory is tight. Finish this build before starting another heavy one.'
}

Write-Host '== assemble release =='
# An already-running Gradle process keeps its old memory cap. Stop it so the cap below is the one that runs.
$env:GRADLE_OPTS = "-Dorg.gradle.jvmargs=-Xmx${heapMb}m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8"
& .\gradlew.bat --stop | Out-Null
& .\gradlew.bat assembleRelease --quiet
if ($LASTEXITCODE -ne 0) { throw "assembleRelease failed: $LASTEXITCODE" }

$built = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
if (-not (Test-Path -LiteralPath $built)) { throw "APK missing." }

$gradle = Get-Content -LiteralPath (Join-Path $root 'app\build.gradle.kts') -Raw -Encoding UTF8
$version = '0.0.0'
if ($gradle -match 'versionName\s*=\s*"([^"]+)"') { $version = $Matches[1] }

$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$named = Join-Path $dist "LocalCompanionMini-$version.apk"
Copy-Item -LiteralPath $built -Destination $named -Force
Write-Host "Built LocalCompanionMini-$version.apk"
