param(
    [string]$ProjectRoot = "",
    [string]$PythonExe = ""
)
$ErrorActionPreference = "Stop"

if (-not $ProjectRoot) {
    $ProjectRoot = Split-Path -Parent $PSScriptRoot
}
if (-not $PythonExe) {
    $cmd = Get-Command python -ErrorAction SilentlyContinue
    if ($cmd) {
        $PythonExe = $cmd.Source
    } else {
        throw "Python 3.11+ not found in PATH. Pass -PythonExe <path-to-python.exe>."
    }
}

$venvDir = Join-Path $ProjectRoot ".venv"
if (-not (Test-Path $venvDir)) {
    Write-Host "[ATY-Go] Creating Python venv at $venvDir ..."
    & $PythonExe -m venv $venvDir
}

$venvPython = Join-Path $venvDir "Scripts\python.exe"
& $venvPython -m pip install -r (Join-Path $ProjectRoot "requirements.txt")
Write-Host "[ATY-Go] Python environment ready: $venvPython"
