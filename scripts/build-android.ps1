<#
.SYNOPSIS
    Build the AI-is-touching-world debug APK and run JVM unit tests.

.DESCRIPTION
    Locates JDK 17 and the Android SDK, writes android/local.properties,
    runs :app:testDebugUnitTest and :app:assembleDebug, then copies the APK to
    artifacts/ai-is-touching-world-debug.apk and prints its size and SHA-256.
    ASCII-only so Windows PowerShell 5.1 parses it with or without a BOM.

.PARAMETER JdkHome
    JDK 17 root. Defaults to $env:JAVA_HOME, then F:\ai-touching-toolchains\jdk-17.

.PARAMETER AndroidHome
    Android SDK root. Defaults to $env:ANDROID_HOME, then $env:ANDROID_SDK_ROOT,
    then F:\ai-touching-toolchains\android-sdk.

.PARAMETER GradleUserHome
    Gradle cache directory. Defaults to $env:GRADLE_USER_HOME; when unset and
    F:\ai-touching-toolchains\gradle-home exists, that directory is used.

.PARAMETER SkipTests
    Skip :app:testDebugUnitTest (build the APK only).

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\build-android.ps1 -SkipTests
#>
[CmdletBinding()]
param(
    [string]$JdkHome = '',
    [string]$AndroidHome = '',
    [string]$GradleUserHome = '',
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$androidDir = Join-Path $repoRoot 'android'
$artifactsDir = Join-Path $repoRoot 'artifacts'

function Resolve-FirstDirectory {
    param([string]$Label, [string[]]$Candidates)
    foreach ($candidate in $Candidates) {
        if (-not [string]::IsNullOrWhiteSpace($candidate) -and (Test-Path -LiteralPath $candidate -PathType Container)) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
    }
    throw "Cannot find $Label. Tried: $($Candidates -join '; '). Pass the path as a parameter or environment variable."
}

if (-not $JdkHome) { $JdkHome = $env:JAVA_HOME }
$jdk = Resolve-FirstDirectory -Label 'JDK 17' -Candidates @(
    $JdkHome,
    'F:\ai-touching-toolchains\jdk-17'
)
$javaExe = Join-Path $jdk 'bin\java.exe'
if (-not (Test-Path -LiteralPath $javaExe -PathType Leaf)) {
    throw "JDK directory is missing bin\java.exe: $jdk"
}

if (-not $AndroidHome) {
    $AndroidHome = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
}
$sdk = Resolve-FirstDirectory -Label 'Android SDK' -Candidates @(
    $AndroidHome,
    'F:\ai-touching-toolchains\android-sdk'
)
if (-not (Test-Path -LiteralPath (Join-Path $sdk 'platforms') -PathType Container)) {
    throw "Android SDK directory is missing platforms/: $sdk"
}

if (-not $GradleUserHome) {
    $GradleUserHome = $env:GRADLE_USER_HOME
    if (-not $GradleUserHome -and (Test-Path -LiteralPath 'F:\ai-touching-toolchains\gradle-home' -PathType Container)) {
        $GradleUserHome = 'F:\ai-touching-toolchains\gradle-home'
    }
}

$env:JAVA_HOME = $jdk
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
if ($GradleUserHome) {
    $env:GRADLE_USER_HOME = $GradleUserHome
    if (-not (Test-Path -LiteralPath $GradleUserHome -PathType Container)) {
        New-Item -ItemType Directory -Path $GradleUserHome -Force | Out-Null
    }
}

$gradlew = Join-Path $androidDir 'gradlew.bat'
if (-not (Test-Path -LiteralPath $gradlew -PathType Leaf)) {
    throw "Gradle wrapper is missing: $gradlew"
}

# local.properties uses forward slashes and UTF-8 without BOM; it is git-ignored.
$sdkDirForward = $sdk -replace '\\', '/'
$localProps = Join-Path $androidDir 'local.properties'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($localProps, "sdk.dir=$sdkDirForward`n", $utf8NoBom)

Write-Host "JDK        : $jdk"
Write-Host "Android SDK: $sdk"
if ($GradleUserHome) { Write-Host "Gradle home: $GradleUserHome" }
Write-Host ""

$tasks = @()
if (-not $SkipTests) { $tasks += ':app:testDebugUnitTest' }
$tasks += ':app:assembleDebug'

Push-Location $androidDir
try {
    & $gradlew @tasks '--console=plain'
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}

$apk = Join-Path $androidDir 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) {
    throw "Build succeeded but APK was not found: $apk"
}

if (-not (Test-Path -LiteralPath $artifactsDir -PathType Container)) {
    New-Item -ItemType Directory -Path $artifactsDir -Force | Out-Null
}
$target = Join-Path $artifactsDir 'ai-is-touching-world-debug.apk'
Copy-Item -LiteralPath $apk -Destination $target -Force

$item = Get-Item -LiteralPath $target
$hash = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash
$sizeMb = [Math]::Round($item.Length / 1MB, 2)
Write-Host ""
Write-Host "APK    : $target"
Write-Host "Size   : $($item.Length) bytes (~$sizeMb MB)"
Write-Host "SHA-256: $hash"

if (-not $SkipTests) {
    $resultsDir = Join-Path $androidDir 'app\build\test-results\testDebugUnitTest'
    if (Test-Path -LiteralPath $resultsDir -PathType Container) {
        $total = 0
        $failed = 0
        $suites = 0
        Get-ChildItem -LiteralPath $resultsDir -Filter '*.xml' | ForEach-Object {
            $xml = New-Object System.Xml.XmlDocument
            $xml.Load($_.FullName)
            $total += [int]$xml.testsuite.tests
            $failed += [int]$xml.testsuite.failures + [int]$xml.testsuite.errors
            $suites += 1
        }
        Write-Host "Unit tests: $suites test classes, $total cases, $failed failed"
    }
}
