# Public-readiness check for LocalCompanionMini (blocks personal paths, secrets, backup leaks, and hardcoded remote IPs).
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$issues = [System.Collections.Generic.List[string]]::new()

function Add-Issue([string]$Message) {
    [void]$issues.Add($Message)
}

$manifestPath = Join-Path $root 'app\src\main\AndroidManifest.xml'
if (Test-Path -LiteralPath $manifestPath) {
    $manifest = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8
    if ($manifest -match 'android:allowBackup\s*=\s*"true"') {
        Add-Issue 'AndroidManifest.xml has android:allowBackup="true". Set it to false.'
    }
    if ($manifest -match 'android:usesCleartextTraffic\s*=\s*"true"') {
        Add-Issue 'AndroidManifest.xml enables usesCleartextTraffic="true". Keep cleartext disabled by default.'
    }
}

$forbiddenFiles = @('.env', 'keystore.properties', 'AGENTS.md', '.cursorrules')
foreach ($rel in $forbiddenFiles) {
    if (Test-Path -LiteralPath (Join-Path $root $rel)) {
        Add-Issue "Forbidden file present in repo root: $rel"
    }
}

$tracked = @(& git -C $root ls-files 2>$null)
if ($LASTEXITCODE -ne 0 -or $tracked.Count -eq 0) {
    $tracked = @(Get-ChildItem -LiteralPath $root -Recurse -File -Force | ForEach-Object {
        $_.FullName.Substring($root.Length + 1).Replace('\', '/')
    })
}

$textExts = @('.kt', '.java', '.xml', '.kts', '.gradle', '.properties', '.ps1', '.md', '.txt', '.json', '.yml', '.yaml', '.cpp', '.h')
foreach ($rel in $tracked) {
    $norm = $rel.Replace('\', '/')
    if ($norm -like 'third_party/*') { continue }
    if ($norm -like '.git/*') { continue }
    if ($norm -match '\.(jks|keystore)$') { Add-Issue "Keystore tracked: $norm"; continue }
    if ($norm -match '(^|/)\.env(\.[^/]+)?$' -and $norm -notmatch '(^|/)\.env\.(example|sample|template)$') {
        Add-Issue "Env file tracked: $norm"; continue
    }

    $full = Join-Path $root ($norm.Replace('/', '\'))
    if (-not (Test-Path -LiteralPath $full -PathType Leaf)) { continue }
    $ext = [IO.Path]::GetExtension($full).ToLowerInvariant()
    if ($textExts -notcontains $ext) { continue }

    $content = Get-Content -LiteralPath $full -Raw -Encoding UTF8
    if ($content -match '(?i)C:[\\/]Users[\\/][^\\/\r\n]+[\\/]') {
        Add-Issue "User-specific Windows path found in $norm"
    }
    if ($content -match '(?i)[A-Z]:[\\/]pg[\\/]Cursor') {
        Add-Issue "Local workspace path found in $norm"
    }
    if ($norm -notlike 'app/src/test/*') {
        $ipMatches = [regex]::Matches($content, '(?<![0-9.])(\d{1,3}(?:\.\d{1,3}){3})(?![0-9.])')
        foreach ($m in $ipMatches) {
            $ipText = $m.Groups[1].Value
            $parsed = $null
            if (-not [System.Net.IPAddress]::TryParse($ipText, [ref]$parsed)) { continue }
            if ($parsed.AddressFamily -ne [System.Net.Sockets.AddressFamily]::InterNetwork) { continue }
            if ($ipText -eq '127.0.0.1') { continue }
            if (@('100.64.0.0', '192.168.0.0', '10.0.0.0', '172.16.0.0') -contains $ipText) { continue }
            Add-Issue "Hardcoded non-loopback IP ($ipText) found in $norm"
        }
    }
}

if ($issues.Count -gt 0) {
    Write-Host 'Public-readiness check FAILED:' -ForegroundColor Red
    foreach ($i in $issues) { Write-Host "  - $i" -ForegroundColor Red }
    exit 1
}

Write-Host 'Public-readiness check PASSED.' -ForegroundColor Green
exit 0
