param(
    [int]$Port = 18795,
    [string]$HostAddr = "0.0.0.0",
    [switch]$OpenAdmin
)
$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$env:ATY_GO_ROOT = $ProjectRoot
$env:ATY_GO_PORT = "$Port"
$env:ATY_GO_HOST = $HostAddr

$venvPy = Join-Path $ProjectRoot ".venv\Scripts\python.exe"
if (-not (Test-Path $venvPy)) {
    throw "Python venv not found at $venvPy. Run scripts\setup-venv.ps1 first."
}

if ($OpenAdmin) {
    $stateFile = Join-Path $ProjectRoot "runtime\hub-state.json"
    Start-Job -ScriptBlock {
        param($sf)
        Start-Sleep -Seconds 2
        if (Test-Path $sf) {
            $st = Get-Content $sf -Raw | ConvertFrom-Json
            Start-Process "$($st.local_url)/admin?token=$($st.local_ipc_token)"
        }
    } -ArgumentList $stateFile | Out-Null
}

Write-Host "[ATY-Go] Starting Hub on ${HostAddr}:${Port} ..."
& $venvPy -u -X utf8 (Join-Path $ProjectRoot "hub\main.py")
