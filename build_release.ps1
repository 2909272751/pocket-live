# PocketLive - Android APK build script (ASCII only: PS 5.1 reads BOM-less scripts as ANSI)
# Usage: powershell -ExecutionPolicy Bypass -File .\build_release.ps1 [-Debug] [-Offline]
param([switch]$Debug, [switch]$Offline)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$workspace = $null
$probe = Get-Item $root
while ($probe) {
    if (Test-Path (Join-Path $probe.FullName ".android_build_tools")) { $workspace = $probe.FullName; break }
    $probe = $probe.Parent
}
if (-not $workspace) { throw "missing .android_build_tools junction" }
$bt = Join-Path $workspace ".android_build_tools"

$wsRoot = Split-Path -Parent (Split-Path -Parent $workspace)
$jdkDir = Get-ChildItem -Path (Join-Path $bt "jdk17") -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
$gradleDir = Get-ChildItem -Path (Join-Path $bt "gradle") -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
if (-not $jdkDir) { throw "JDK17 not found under $bt\jdk17" }
if (-not $gradleDir) { throw "Gradle not found under $bt\gradle" }

$env:JAVA_HOME = $jdkDir.FullName
$env:ANDROID_HOME = Join-Path $bt "android-sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:ANDROID_SDK_HOME = Join-Path $wsRoot ".android-sdk-home"
$env:ANDROID_USER_HOME = Join-Path $wsRoot ".android-sdk-home\.android"
if (-not $env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME = Join-Path $wsRoot ".gradle-home" }
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

$gradle = Join-Path $gradleDir.FullName "bin\gradle.bat"
if (-not (Test-Path $gradle)) { throw "gradle.bat not found: $gradle" }

$shortTmp = Join-Path $wsRoot "_cache\gradle-tmp"
if (-not (Test-Path $shortTmp)) { New-Item -ItemType Directory -Force -Path $shortTmp | Out-Null }

$task = "assembleRelease"
if ($Debug) { $task = "assembleDebug" }
$gradleArgs = @("--no-daemon", "--console=plain", "-Dorg.gradle.java.home=$($env:JAVA_HOME)", "-Djava.io.tmpdir=$shortTmp")
if ($Offline) { $gradleArgs += "--offline" }
$gradleArgs += $task

$log = Join-Path $root "build-release.log"
$argLine = ($gradleArgs | ForEach-Object { if ($_ -match '[\s]') { '"' + $_ + '"' } else { $_ } }) -join ' '
$env:GRADLE_OPTS = "-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"
$proc = Start-Process -FilePath "cmd.exe" -ArgumentList @("/d", "/c", "`"`"$gradle`" $argLine > `"$log`" 2>&1`"") -WorkingDirectory $root -NoNewWindow -Wait -PassThru
$gradleExit = $proc.ExitCode
if (Test-Path $log) { Get-Content -Path $log -Encoding UTF8 -Tail 30 | ForEach-Object { Write-Host $_ } }
if ($gradleExit -ne 0) { throw "Gradle failed (exit $gradleExit), see $log" }

$version = (Select-String -Path (Join-Path $root "app\build.gradle") -Pattern 'versionName\s+"([^"]+)"').Matches[0].Groups[1].Value
if ($Debug) {
    $apk = Join-Path $root "app\build\outputs\apk\debug\app-debug.apk"
    $final = Join-Path $root "dist\pocket-live-v$version-debug.apk"
} else {
    $apk = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
    $final = Join-Path $root "dist\pocket-live-v$version.apk"
}
if (-not (Test-Path $apk)) { throw "build succeeded but APK missing: $apk" }
$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $dist | Out-Null
Copy-Item -LiteralPath $apk -Destination $final -Force
$sizeMb = [math]::Round((Get-Item $final).Length / 1MB, 2)
Write-Host "APK: $final ($sizeMb MB)" -ForegroundColor Green
