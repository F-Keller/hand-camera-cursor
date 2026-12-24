# Gera o APK do app de VR em work\hand-camera-ar-debug.apk.
#
# Precisa de JDK 17+, Android SDK (platform 36, NDK 28.2, CMake 3.22.1) e Gradle 8.13+. O script
# procura cada um nos lugares de costume; se nao achar, informe o caminho:
#   .\build-apk.ps1 -Jdk C:\jdk17 -Sdk C:\android-sdk -Gradle C:\gradle\bin\gradle.bat
param(
  [string]$Jdk,
  [string]$Sdk,
  [string]$Gradle,
  # Inclui a versao web antiga (mobile-ar) dentro do APK. Precisa de Node e deixa o arquivo maior.
  [switch]$WithWebBundle,
  [switch]$SkipTests
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$mobileDir = Join-Path $root "mobile-ar"
$androidDir = Join-Path $root "android-webview"
$assetDir = Join-Path $androidDir "app\src\main\assets\web"
$apkOutDir = Join-Path $root "work"
$apkSource = Join-Path $androidDir "app\build\outputs\apk\debug\app-debug.apk"
$apkTarget = Join-Path $apkOutDir "hand-camera-ar-debug.apk"
$tools = Join-Path $env:USERPROFILE "hcc-tools"

function Assert-NativeCommandSucceeded($label) {
  if ($LASTEXITCODE -ne 0) {
    throw "$label falhou com codigo $LASTEXITCODE"
  }
}

function Find-Tool($label, $option, $candidates, $inside) {
  foreach ($candidate in $candidates) {
    if ($candidate -and (Test-Path (Join-Path $candidate $inside))) { return $candidate }
  }
  throw "$label nao encontrado. Informe o caminho com $option."
}

# O codigo nativo repete o caminho do projeto duas vezes e o Windows costuma parar em 260 letras.
if ($root.Length -gt 38) {
  Write-Warning "Caminho longo ($($root.Length) letras). Se a compilacao nativa falhar, copie o projeto para uma pasta curta, como C:\hcc."
}

$jdkPath = Find-Tool "JDK 17" "-Jdk" @(
  $Jdk, $env:JAVA_HOME, "$env:ProgramFiles\Android\Android Studio\jbr", (Join-Path $tools "jdk17")
) "bin\java.exe"
$sdkPath = Find-Tool "Android SDK" "-Sdk" @(
  $Sdk, $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk", (Join-Path $tools "sdk")
) "platforms"

if (-not $Gradle) {
  $onPath = Get-Command gradle -ErrorAction SilentlyContinue
  $wrappers = Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.1[3-9]*\*\gradle-*\bin\gradle.bat" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending
  if ($wrappers) { $Gradle = $wrappers[0].FullName }
  elseif (Test-Path (Join-Path $tools "gradle\bin\gradle.bat")) { $Gradle = Join-Path $tools "gradle\bin\gradle.bat" }
  elseif ($onPath) { $Gradle = $onPath.Source }
}
if (-not $Gradle -or -not (Test-Path $Gradle)) {
  throw "Gradle nao encontrado. Informe o caminho com -Gradle."
}

$env:JAVA_HOME = $jdkPath
$env:ANDROID_HOME = $sdkPath
$env:ANDROID_SDK_ROOT = $sdkPath

if ($WithWebBundle) {
  Push-Location $mobileDir
  try {
    npm run build
    Assert-NativeCommandSucceeded "npm run build"
  } finally {
    Pop-Location
  }
  if (Test-Path $assetDir) {
    Remove-Item $assetDir -Recurse -Force
  }
  New-Item -ItemType Directory -Force -Path $assetDir | Out-Null
  Copy-Item -Path (Join-Path $mobileDir "dist\*") -Destination $assetDir -Recurse -Force
}

$tasks = @("assembleDebug")
if (-not $SkipTests) { $tasks = @(":app:testDebugUnitTest") + $tasks }
Push-Location $androidDir
try {
  & $Gradle --no-daemon @tasks
  Assert-NativeCommandSucceeded "Gradle $tasks"
} finally {
  Pop-Location
}

New-Item -ItemType Directory -Force -Path $apkOutDir | Out-Null
if (!(Test-Path $apkSource)) {
  throw "APK fonte nao encontrado em $apkSource"
}
Copy-Item -Path $apkSource -Destination $apkTarget -Force
Write-Host "APK gerado em: $apkTarget"
