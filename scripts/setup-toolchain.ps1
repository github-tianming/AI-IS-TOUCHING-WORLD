param(
    [string]$Root = 'F:\ai-touching-toolchains'
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$dl = Join-Path $Root 'downloads'
New-Item -ItemType Directory -Force -Path $dl | Out-Null

function Get-File {
    param([string]$Url, [string]$OutFile)
    if (Test-Path $OutFile) {
        Write-Host "[skip] $OutFile"
        return
    }
    Write-Host "[download] $Url"
    & curl.exe -sS -L --fail --retry 4 --retry-delay 2 --connect-timeout 30 -o $OutFile $Url
    if ($LASTEXITCODE -ne 0) { throw "curl failed ($LASTEXITCODE) for $Url" }
}

function Expand-ZipClean {
    param([string]$Zip, [string]$Dest)
    if (Test-Path $Dest) { Remove-Item -Recurse -Force $Dest }
    New-Item -ItemType Directory -Force -Path $Dest | Out-Null
    Expand-Archive -LiteralPath $Zip -DestinationPath $Dest -Force
}

# --- JDK 17 ---
$jdkZip = Join-Path $dl 'jdk17.zip'
$jdkDir = Join-Path $Root 'jdk-17'
if (-not (Test-Path (Join-Path $jdkDir 'bin\java.exe'))) {
    Get-File -Url 'https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip' -OutFile $jdkZip
    $tmp = Join-Path $Root '_jdk_tmp'
    Expand-ZipClean -Zip $jdkZip -Dest $tmp
    $inner = Get-ChildItem -LiteralPath $tmp -Directory | Where-Object { Test-Path (Join-Path $_.FullName 'bin\java.exe') } | Select-Object -First 1
    if (-not $inner) { throw 'JDK archive layout unexpected' }
    if (Test-Path $jdkDir) { Remove-Item -Recurse -Force $jdkDir }
    Move-Item -LiteralPath $inner.FullName -Destination $jdkDir
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
$env:JAVA_HOME = $jdkDir
$env:Path = (Join-Path $jdkDir 'bin') + ';' + $env:Path
Write-Host "[ok] JDK at $jdkDir"

# --- Android cmdline tools ---
$sdkRoot = Join-Path $Root 'android-sdk'
$cmdZip = Join-Path $dl 'cmdline-tools.zip'
$cmdLatest = Join-Path $sdkRoot 'cmdline-tools\latest'
if (-not (Test-Path (Join-Path $cmdLatest 'bin\sdkmanager.bat'))) {
    Get-File -Url 'https://dl.google.com/android/repository/commandlinetools-win-17093898_latest.zip' -OutFile $cmdZip
    $tmp = Join-Path $sdkRoot '_cmd_tmp'
    Expand-ZipClean -Zip $cmdZip -Dest $tmp
    $src = Join-Path $tmp 'cmdline-tools'
    if (-not (Test-Path $src)) { throw 'cmdline-tools archive layout unexpected' }
    New-Item -ItemType Directory -Force -Path (Split-Path $cmdLatest -Parent) | Out-Null
    if (Test-Path $cmdLatest) { Remove-Item -Recurse -Force $cmdLatest }
    Move-Item -LiteralPath $src -Destination $cmdLatest
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}

$sdkManager = Join-Path $cmdLatest 'bin\sdkmanager.bat'
$sdkArgs = @("--sdk_root=$sdkRoot")
$yes = 1..40 | ForEach-Object { 'y' }
$sdkLog = Join-Path $Root 'sdkmanager.log'
$ErrorActionPreference = 'Continue'
Write-Host '[sdk] accept licenses'
$yes | & $sdkManager @sdkArgs --licenses *>> $sdkLog
Write-Host "[sdk] licenses exit=$LASTEXITCODE"
Write-Host '[sdk] install platform-tools, platforms;android-35, build-tools;35.0.0'
$yes | & $sdkManager @sdkArgs 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0' *>> $sdkLog
$sdkCode = $LASTEXITCODE
Write-Host "[sdk] install exit=$sdkCode"
if ($sdkCode -ne 0) {
    Get-Content $sdkLog -Tail 30
    throw "sdkmanager failed ($sdkCode)"
}
$ErrorActionPreference = 'Stop'

# --- Gradle ---
$gradleZip = Join-Path $dl 'gradle-8.11.1-bin.zip'
$gradleDir = Join-Path $Root 'gradle-8.11.1'
if (-not (Test-Path (Join-Path $gradleDir 'bin\gradle.bat'))) {
    Get-File -Url 'https://services.gradle.org/distributions/gradle-8.11.1-bin.zip' -OutFile $gradleZip
    $tmp = Join-Path $Root '_gradle_tmp'
    Expand-ZipClean -Zip $gradleZip -Dest $tmp
    $inner = Get-ChildItem -LiteralPath $tmp -Directory | Where-Object { Test-Path (Join-Path $_.FullName 'bin\gradle.bat') } | Select-Object -First 1
    if (-not $inner) { throw 'Gradle archive layout unexpected' }
    if (Test-Path $gradleDir) { Remove-Item -Recurse -Force $gradleDir }
    Move-Item -LiteralPath $inner.FullName -Destination $gradleDir
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
Write-Host "[done] JAVA_HOME=$jdkDir"
Write-Host "[done] ANDROID_HOME=$sdkRoot"
Write-Host "[done] GRADLE=$gradleDir"
