# Look at free physical memory and say whether another heavy build can run.
# parallel: 16 GB or more free. sequential: finish this build before the next heavy one.
$ErrorActionPreference = 'Stop'

$os = Get-CimInstance Win32_OperatingSystem
$freeMb = [int]($os.FreePhysicalMemory / 1024)

$heapMb = 2048
$mode = 'sequential'
if ($freeMb -ge 24576) {
    $heapMb = 6144
    $mode = 'parallel'
} elseif ($freeMb -ge 16384) {
    $heapMb = 4096
    $mode = 'parallel'
} elseif ($freeMb -ge 8192) {
    $heapMb = 3072
}

Write-Output "FREE_MB=$freeMb"
Write-Output "HEAP_MB=$heapMb"
Write-Output "MODE=$mode"
