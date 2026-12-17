# Builds DynamicBar and installs it on the phone connected over USB.
# Usage (from this folder):  .\install.ps1            optimized release build (smooth, what users get)
#                            .\install.ps1 -DebugBuild  debug build (slower, for debugging)
param([switch]$DebugBuild)
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:USERPROFILE\Android\jdk17" }
$adb = "$env:USERPROFILE\Android\sdk\platform-tools\adb.exe"

Push-Location $PSScriptRoot
try {
    # Debug builds run noticeably slower: Android skips most speed optimizations for them.
    $task = if ($DebugBuild) { 'assembleDebug' } else { 'assembleRelease' }
    $apk = if ($DebugBuild) { 'app\build\outputs\apk\debug\app-debug.apk' } else { 'app\build\outputs\apk\release\app-release.apk' }

    .\gradlew.bat $task --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }

    $devices = & $adb devices | Select-String "\tdevice$"
    if (-not $devices) {
        # adb on Windows sometimes loses the phone; restarting it usually finds it again.
        $ErrorActionPreference = 'Continue'
        & $adb kill-server 2>$null | Out-Null
        & $adb start-server 2>$null | Out-Null
        for ($i = 0; $i -lt 15 -and -not $devices; $i++) {
            Start-Sleep -Seconds 1
            $devices = & $adb devices | Select-String "\tdevice$"
        }
        $ErrorActionPreference = 'Stop'
    }
    if (-not $devices) {
        throw "No phone found. Plug it in with USB debugging on, and accept the 'Allow USB debugging' prompt on the phone."
    }

    & $adb install -r $apk
    # Compile the whole app ahead of time, like Play Store installs, so it's smooth right away.
    & $adb shell cmd package compile -m speed -f com.alek.dynamicbar | Out-Null
    # Lets the app turn off Android's own notification pop-ups so they don't appear twice.
    & $adb shell pm grant com.alek.dynamicbar android.permission.WRITE_SECURE_SETTINGS
    # If the app is already open, adb prints a harmless warning; don't let it count as a failure.
    $ErrorActionPreference = 'Continue'
    & $adb shell am start -n com.alek.dynamicbar/.ui.MainActivity 2>$null | Out-Null
    $ErrorActionPreference = 'Stop'
    Write-Output "Installed and opened DynamicBar."
} finally {
    Pop-Location
}
