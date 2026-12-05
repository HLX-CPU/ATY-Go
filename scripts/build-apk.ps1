param(
    [string]$AndroidDir = "",
    [string]$DistDir = "",
    [string]$GradleBin = ""
)
$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
if (-not $AndroidDir) { $AndroidDir = Join-Path $ProjectRoot "android" }
if (-not $DistDir) { $DistDir = Join-Path $ProjectRoot "dist" }

# Respect existing JAVA_HOME / ANDROID_HOME or resolve from local.properties
$localPropsFile = Join-Path $AndroidDir "local.properties"
if ((-not $env:ANDROID_HOME) -and (Test-Path $localPropsFile)) {
    $sdkLine = Get-Content $localPropsFile | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    if ($sdkLine) {
        $sdkPath = ($sdkLine -replace '^sdk\.dir=', '').Replace('\:', ':').Replace('\\', '\')
        if (Test-Path $sdkPath) {
            $env:ANDROID_HOME = $sdkPath
            $env:ANDROID_SDK_ROOT = $sdkPath
        }
    }
}

if (-not $GradleBin) {
    $gradlew = Join-Path $AndroidDir "gradlew.bat"
    if (Test-Path $gradlew) {
        $GradleBin = $gradlew
    } else {
        $gradleCmd = Get-Command gradle -ErrorAction SilentlyContinue
        if ($gradleCmd) {
            $GradleBin = $gradleCmd.Source
        } else {
            $cached = Get-ChildItem -Path "$env:USERPROFILE\.gradle\wrapper\dists" -Recurse -Filter "gradle.bat" -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending | Select-Object -First 1
            if ($cached) {
                $GradleBin = $cached.FullName
            }
        }
    }
}
if (-not $GradleBin -or -not (Test-Path $GradleBin)) {
    throw "Gradle not found. Install Gradle 9.x in PATH, add gradlew, or pass -GradleBin <path-to-gradle.bat>."
}

New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

Push-Location $AndroidDir
try {
    Write-Host "[ATY-Go] Running Android JVM unit tests + building Release APK ..."
    & $GradleBin testDebugUnitTest assembleRelease --no-daemon
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}

$builtApk = Join-Path $AndroidDir "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $builtApk)) {
    throw "Release APK not produced at $builtApk"
}

$gradleKts = Get-Content -Raw (Join-Path $AndroidDir "app\build.gradle.kts")
$verMatch = [regex]::Match($gradleKts, 'versionName\s*=\s*"([^"]+)"')
$ver = if ($verMatch.Success) { $verMatch.Groups[1].Value } else { "3.8.0" }

$outApk = Join-Path $DistDir "ATY-Go-$ver.apk"
Copy-Item -Force $builtApk $outApk

if ($env:ANDROID_HOME) {
    $apksigner = Get-ChildItem -Path (Join-Path $env:ANDROID_HOME "build-tools") -Recurse -Filter "apksigner.bat" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($apksigner) {
        Write-Host "[ATY-Go] Verifying APK signature..."
        & $apksigner.FullName verify --verbose --print-certs $outApk
    }
}

$hash = (Get-FileHash -Algorithm SHA256 $outApk).Hash
"$hash  ATY-Go-$ver.apk" | Set-Content -Encoding ascii (Join-Path $DistDir "SHA256SUMS.txt")
Write-Host "[ATY-Go] Build complete: $outApk (SHA256: $hash)"
