# Builds a signed, installable APK into the dist folder.
# Usage (from this folder):  .\release.ps1
# Bump versionCode and versionName in app/build.gradle.kts before each new release.
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:USERPROFILE\Android\jdk17" }

Push-Location $PSScriptRoot
try {
    .\gradlew.bat assembleRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }

    $version = (Select-String -Path "app\build.gradle.kts" -Pattern 'versionName = "(.+)"').Matches[0].Groups[1].Value
    New-Item -ItemType Directory -Force dist | Out-Null
    $out = "dist\DynamicBar-$version.apk"
    Copy-Item "app\build\outputs\apk\release\app-release.apk" $out -Force
    Write-Output "APK ready: $((Resolve-Path $out).Path)"
} finally {
    Pop-Location
}
