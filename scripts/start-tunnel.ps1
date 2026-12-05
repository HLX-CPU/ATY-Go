param(
    [int]$Port = 18795,
    [ValidateSet("cloudflare", "natapp", "serveo")]
    [string]$Mode = "cloudflare"
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$RuntimeDir = Join-Path $ProjectRoot "runtime"

if ($Mode -eq "natapp") {
    $exe = Join-Path $RuntimeDir "bin\aty-natapp.exe"
    $cfg = Join-Path $RuntimeDir "natapp-config.ini"
    if (-not (Test-Path $exe)) { throw "Not found: $exe" }
    if (-not (Test-Path $cfg)) { throw "Not found: $cfg" }
    Write-Host "[ATY-Go] Starting NATAPP Tunnel..."
    & $exe "-config=$cfg"
} elseif ($Mode -eq "cloudflare") {
    $exe = Join-Path $RuntimeDir "bin\cloudflared.exe"
    if (-not (Test-Path $exe)) {
        $cfCmd = Get-Command cloudflared -ErrorAction SilentlyContinue
        if ($cfCmd) { $exe = $cfCmd.Source } else { throw "cloudflared not found in PATH or $exe" }
    }
    $tokenFile = Join-Path $RuntimeDir "cf-tunnel.token"
    $logFile = Join-Path $RuntimeDir "cloudflared.log"
    if (Test-Path $tokenFile) {
        $token = (Get-Content -Raw -Path $tokenFile).Trim()
        & $exe tunnel --protocol http2 --no-autoupdate --logfile $logFile run --token $token
    } else {
        & $exe tunnel --url "http://127.0.0.1:$Port" --protocol http2 --no-autoupdate --logfile $logFile
    }
} else {
    $key = Join-Path $RuntimeDir "serveo_ed25519"
    if (-not (Test-Path $key)) {
        ssh-keygen -t ed25519 -f $key -N '""' -q
    }
    ssh -i $key -o StrictHostKeyChecking=no -o UserKnownHostsFile=NUL -o ServerAliveInterval=30 -o ServerAliveCountMax=3 -T -R "80:127.0.0.1:$Port" serveo.net
}
