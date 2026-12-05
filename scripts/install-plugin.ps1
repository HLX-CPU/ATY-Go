param(
    [string]$ProjectRoot = "",
    [string]$PluginTargetDir = ""
)
$ErrorActionPreference = "Stop"

if (-not $ProjectRoot) {
    $ProjectRoot = Split-Path -Parent $PSScriptRoot
}
$ProjectRoot = (Resolve-Path $ProjectRoot).Path

if (-not $PluginTargetDir) {
    $PluginTargetDir = Join-Path $env:USERPROFILE ".gemini\config\plugins\aty-go"
}

$venvPy = Join-Path $ProjectRoot ".venv\Scripts\python.exe"
if (-not (Test-Path $venvPy)) {
    Write-Warning "Python venv not found at $venvPy. Run scripts\setup-venv.ps1 before enabling the plugin."
}

$pluginSrc = Join-Path $ProjectRoot "plugin"
New-Item -ItemType Directory -Force -Path `
    $PluginTargetDir,
    (Join-Path $PluginTargetDir "assets"),
    (Join-Path $PluginTargetDir "rules"),
    (Join-Path $PluginTargetDir "sidecars\hub"),
    (Join-Path $PluginTargetDir "skills\aty-go") | Out-Null

Copy-Item -Force (Join-Path $pluginSrc "plugin.json") (Join-Path $PluginTargetDir "plugin.json")
Copy-Item -Force (Join-Path $pluginSrc "assets\logo.svg") (Join-Path $PluginTargetDir "assets\logo.svg")
Copy-Item -Force (Join-Path $pluginSrc "rules\AGENTS.md") (Join-Path $PluginTargetDir "rules\AGENTS.md")
Copy-Item -Force (Join-Path $pluginSrc "skills\aty-go\SKILL.md") (Join-Path $PluginTargetDir "skills\aty-go\SKILL.md")

$escapedRoot = $ProjectRoot.Replace('\', '\\')
$mcpJson = (Get-Content -Raw -Encoding UTF8 (Join-Path $pluginSrc "mcp_config.example.json")).Replace("{{ATY_GO_ROOT}}", $escapedRoot)
[System.IO.File]::WriteAllText((Join-Path $PluginTargetDir "mcp_config.json"), $mcpJson, [System.Text.UTF8Encoding]::new($false))

$sidecarJson = (Get-Content -Raw -Encoding UTF8 (Join-Path $pluginSrc "sidecars\hub\sidecar.example.json")).Replace("{{ATY_GO_ROOT}}", $escapedRoot)
[System.IO.File]::WriteAllText((Join-Path $PluginTargetDir "sidecars\hub\sidecar.json"), $sidecarJson, [System.Text.UTF8Encoding]::new($false))

Write-Host "[ATY-Go] Installed Antigravity plugin to: $PluginTargetDir"
Write-Host "[ATY-Go] Restart Antigravity or reload plugins, then enable 'aty-go' and the 'aty-go/hub' sidecar."
