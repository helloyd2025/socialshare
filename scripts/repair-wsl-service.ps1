# Run only after reviewing the script and accepting the Windows admin prompt.
# Does not reset/unregister WSL, remove Docker data, or change machine settings.
$ErrorActionPreference = 'Stop'
$resultPath = Join-Path (Split-Path -Parent $PSScriptRoot) '.local\wsl-repair-result.txt'
try {
    $service = Get-CimInstance Win32_Service -Filter "Name='WslService'"
    if ($service.State -eq 'Stop Pending' -and $service.ProcessId -gt 0) {
        $serviceProcess = Get-Process -Id $service.ProcessId
        if ($serviceProcess.ProcessName -ne 'wslservice') { throw 'Unexpected service process; stopped without changes.' }
        Stop-Process -Id $serviceProcess.Id -Force
    }
    Start-Service WslService
    Start-Service com.docker.service
    'WSL and Docker services started.' | Set-Content -LiteralPath $resultPath
} catch {
    $_.Exception.Message | Set-Content -LiteralPath $resultPath
    exit 1
}
