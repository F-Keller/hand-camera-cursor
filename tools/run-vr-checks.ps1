param(
    [switch]$SkipBuild,
    [switch]$SkipAdb,
    [string]$ApkPath = "work\hand-camera-ar-debug.apk"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

Write-Host "== VR behavior tests =="
node tools\vr-behavior-tests.mjs
if ($LASTEXITCODE -ne 0) { throw "VR behavior tests failed." }

if (-not $SkipBuild) {
    Write-Host "== APK build =="
    powershell -ExecutionPolicy Bypass -File .\build-apk.ps1
    if ($LASTEXITCODE -ne 0) { throw "APK build failed." }
}

if (-not (Test-Path $ApkPath)) {
    throw "APK not found: $ApkPath"
}

Write-Host "== APK hash =="
Get-FileHash $ApkPath -Algorithm SHA256 | Format-List

if ($SkipAdb) {
    Write-Host "ADB smoke test skipped."
    exit 0
}

$adbDevices = adb devices | Select-String -Pattern "`tdevice$"
if (-not $adbDevices) {
    Write-Host "No ADB device available; smoke test skipped."
    exit 0
}

Write-Host "== ADB install/start smoke test =="
adb install -r $ApkPath
adb shell am start -W -n com.handcamera.ar/.CardboardVrActivity
Start-Sleep -Seconds 5

$errors = adb logcat -d -t 240 |
    Select-String -Pattern "FATAL EXCEPTION|AndroidRuntime|UnsatisfiedLinkError|SecurityException"

if ($errors) {
    $errors | ForEach-Object { Write-Host $_.Line }
    throw "ADB smoke test found runtime errors."
}

Write-Host "VR checks passed."
