# Builds DynamicBar and installs it on the phone connected over USB.
# Usage (from this folder):  .\install.ps1
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:USERPROFILE\Android\jdk17" }
$adb = "$env:USERPROFILE\Android\sdk\platform-tools\adb.exe"

Push-Location $PSScriptRoot
try {
    .\gradlew.bat assembleDebug --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }

    $devices = & $adb devices | Select-String "\tdevice$"
    if (-not $devices) {
        throw "No phone found. Plug it in with USB debugging on, and accept the 'Allow USB debugging' prompt on the phone."
    }

    & $adb install -r "app\build\outputs\apk\debug\app-debug.apk"
    # Lets the app turn off Android's own notification pop-ups so they don't appear twice.
    & $adb shell pm grant com.alek.dynamicbar android.permission.WRITE_SECURE_SETTINGS
    & $adb shell am start -n com.alek.dynamicbar/.ui.MainActivity | Out-Null
    Write-Output "Installed and opened DynamicBar."
} finally {
    Pop-Location
}
