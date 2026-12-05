param(
    [int]$Port = 18795,
    [switch]$Remove
)
$ErrorActionPreference = "Stop"
$ruleName = "ATY-Go Hub LAN (TCP $Port)"

if ($Remove) {
    Remove-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
    Write-Host "[ATY-Go] Removed firewall rule: $ruleName"
    exit 0
}

$existing = Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
if ($existing) {
    Write-Host "[ATY-Go] Firewall rule already exists: $ruleName"
} else {
    New-NetFirewallRule -DisplayName $ruleName `
        -Direction Inbound `
        -Action Allow `
        -Protocol TCP `
        -LocalPort $Port `
        -Profile Private `
        -Description "Allow ATY-Go Android client to connect to local Antigravity Hub on private LAN" | Out-Null
    Write-Host "[ATY-Go] Added Private-network inbound rule for TCP $Port"
}
