# Usage: .\release.ps1 -Version 0.2 [-Notes "what changed"]
# Bumps versionName/versionCode, builds the release APK, commits, tags, pushes,
# and publishes a GitHub Release. The app's "Check for updates" button picks it up.
param(
    [Parameter(Mandatory)][string]$Version,
    [string]$Notes = "ReelGuard $Version"
)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
Set-Location $root
# Uses JAVA_HOME / ANDROID_HOME from your environment (or local.properties for the SDK).

$gradleFile = Join-Path $root 'app\build.gradle.kts'
$text = Get-Content $gradleFile -Raw
$code = [int]([regex]::Match($text, 'versionCode = (\d+)').Groups[1].Value) + 1
$text = $text -replace 'versionCode = \d+', "versionCode = $code" -replace 'versionName = "[^"]*"', "versionName = `"$Version`""
Set-Content $gradleFile $text -NoNewline

& .\gradlew.bat assembleRelease --no-daemon
if ($LASTEXITCODE) { throw 'Build failed' }

New-Item -ItemType Directory -Force dist | Out-Null
$apk = "dist\ReelGuard-$Version.apk"
Copy-Item app\build\outputs\apk\release\app-release.apk $apk -Force

$ErrorActionPreference = 'Continue'
git add -A
git commit -m "Release v$Version"
git tag "v$Version"
git push origin HEAD --tags
if ($LASTEXITCODE) { throw 'Push failed' }
$ErrorActionPreference = 'Stop'
gh release create "v$Version" $apk --title "ReelGuard $Version" --notes $Notes
Write-Host "Released v$Version (versionCode $code)"
