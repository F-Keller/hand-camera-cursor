$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$mobileDir = Join-Path $root "mobile-ar"
$androidDir = Join-Path $root "android-webview"
$assetDir = Join-Path $androidDir "app\src\main\assets\web"
$apkOutDir = Join-Path $root "work"
$apkSource = Join-Path $androidDir "app\build\outputs\apk\debug\app-debug.apk"
$apkTarget = Join-Path $apkOutDir "hand-camera-ar-debug.apk"

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\fabri\AppData\Local\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$gradle = "C:\Users\fabri\.gradle\wrapper\dists\gradle-8.14-all\c2qonpi39x1mddn7hk5gh9iqj\gradle-8.14\bin\gradle.bat"

function Assert-NativeCommandSucceeded($label) {
  if ($LASTEXITCODE -ne 0) {
    throw "$label falhou com codigo $LASTEXITCODE"
  }
}

if (!(Test-Path $gradle)) {
  throw "Gradle nao encontrado em $gradle"
}

Push-Location $mobileDir
npm run build
Assert-NativeCommandSucceeded "npm run build"
Pop-Location

if (Test-Path $assetDir) {
  Remove-Item $assetDir -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $assetDir | Out-Null
Copy-Item -Path (Join-Path $mobileDir "dist\*") -Destination $assetDir -Recurse -Force

Push-Location $androidDir
& $gradle --no-daemon assembleDebug
Assert-NativeCommandSucceeded "Gradle assembleDebug"
Pop-Location

New-Item -ItemType Directory -Force -Path $apkOutDir | Out-Null
if (!(Test-Path $apkSource)) {
  throw "APK fonte nao encontrado em $apkSource"
}
Copy-Item -Path $apkSource -Destination $apkTarget -Force
Write-Host "APK gerado em: $apkTarget"
