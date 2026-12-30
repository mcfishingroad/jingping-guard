# Builds JingPing Guard without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Usage:  powershell -ExecutionPolicy Bypass -File build.ps1
$ErrorActionPreference = 'Continue'

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$src = Join-Path $root 'app\src\main'
$build = Join-Path $root 'build'
$dist = Join-Path $root 'dist'
$versionName = '1.0.1'
$versionCode = 2

# Toolchain: set JAVA_HOME (JDK 17 or newer) and ANDROID_HOME, or edit the SDK default.
$jdk = $env:JAVA_HOME
if (-not $jdk) {
    $javacCmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($javacCmd) { $jdk = Split-Path -Parent (Split-Path -Parent $javacCmd.Source) }
}
if (-not $jdk) {
    throw 'JAVA_HOME is not set. Point it at a JDK 17 or newer (javac.exe must exist under its bin directory).'
}
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { 'C:\dsh\Android\Sdk' }
$buildTools = Join-Path $sdk 'build-tools\34.0.0'
$androidJar = Join-Path $sdk 'platforms\android-34\android.jar'
$aapt2 = Join-Path $buildTools 'aapt2.exe'
$d8 = Join-Path $buildTools 'd8.bat'
$zipalign = Join-Path $buildTools 'zipalign.exe'
$apksigner = Join-Path $buildTools 'apksigner.bat'
$javac = Join-Path $jdk 'bin\javac.exe'
$jar = Join-Path $jdk 'bin\jar.exe'
$keystore = $env:JP_KEYSTORE
$keyAlias = if ($env:JP_KEY_ALIAS) { $env:JP_KEY_ALIAS } else { 'jingping' }
$storePass = $env:JP_STORE_PASS
$keyPass = if ($env:JP_KEY_PASS) { $env:JP_KEY_PASS } else { $storePass }

if (-not $keystore -or -not (Test-Path -LiteralPath $keystore)) {
    throw 'Set JP_KEYSTORE to your private release keystore (.jks). The keystore is intentionally not in this repository.'
}
if (-not $storePass) {
    throw 'Set JP_STORE_PASS (and optionally JP_KEY_ALIAS / JP_KEY_PASS) before building.'
}

$env:JAVA_HOME = $jdk
$env:Path = "$(Join-Path $jdk 'bin');$env:Path"

foreach ($tool in @($aapt2, $d8, $zipalign, $apksigner, $androidJar, $javac, $jar)) {
    if (-not (Test-Path -LiteralPath $tool)) { throw "Missing build tool: $tool" }
}

function Invoke-Checked {
    param([string]$Exe, [string[]]$Arguments)
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}

if (Test-Path -LiteralPath $build) { Remove-Item -LiteralPath $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path $build, $dist, (Join-Path $build 'gen'), (Join-Path $build 'classes'), (Join-Path $build 'dex') | Out-Null

Write-Host '== aapt2 compile =='
$resZip = Join-Path $build 'resources.zip'
Invoke-Checked $aapt2 @('compile', '--dir', (Join-Path $src 'res'), '-o', $resZip)

Write-Host '== aapt2 link =='
$baseApk = Join-Path $build 'base.apk'
Invoke-Checked $aapt2 @(
    'link', '-o', $baseApk,
    '-I', $androidJar,
    '--manifest', (Join-Path $src 'AndroidManifest.xml'),
    '-A', (Join-Path $src 'assets'),
    '-R', $resZip,
    '--java', (Join-Path $build 'gen'),
    '--min-sdk-version', '23',
    '--target-sdk-version', '34',
    '--version-code', [string]$versionCode,
    '--version-name', $versionName,
    '--auto-add-overlay'
)

Write-Host '== javac =='
$javaFiles = @(Get-ChildItem -LiteralPath (Join-Path $src 'java') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName })
$generatedR = Join-Path $build 'gen\com\jingping\guard\R.java'
if (Test-Path -LiteralPath $generatedR) { $javaFiles += $generatedR }
$argFile = Join-Path $build 'javac.args'
$lines = @('-encoding', 'UTF-8', '--release', '8', '-parameters', '-Xlint:none', '-classpath', $androidJar, '-d', (Join-Path $build 'classes'))
foreach ($f in $javaFiles) { $lines += '"' + ($f -replace '\\', '/') + '"' }
# javac has no "quoteless" option problem with @argfile; paths use forward slashes.
Set-Content -LiteralPath $argFile -Value $lines -Encoding ascii
& $javac "@$argFile"
if ($LASTEXITCODE -ne 0) {
    # Some JDKs reject --release together with an Android bootclasspath; retry with source/target 8.
    Write-Host '--release 8 failed; retrying with -source/-target 8'
    $lines = @('-encoding', 'UTF-8', '-source', '8', '-target', '8', '-parameters', '-Xlint:none', '-classpath', $androidJar, '-d', (Join-Path $build 'classes'))
    foreach ($f in $javaFiles) { $lines += '"' + ($f -replace '\\', '/') + '"' }
    Set-Content -LiteralPath $argFile -Value $lines -Encoding ascii
    & $javac "@$argFile"
    if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }
}

Write-Host '== d8 =='
# Pass one jar instead of hundreds of class paths: a long command line can exceed
# the Windows CreateProcess limit once javac adds nested/anonymous classes.
$classJar = Join-Path $build 'classes.jar'
Push-Location (Join-Path $build 'classes')
try {
    Invoke-Checked $jar @('cf', $classJar, '.')
} finally {
    Pop-Location
}
$d8Args = @('--lib', $androidJar, '--min-api', '23', '--output', (Join-Path $build 'dex'), $classJar)
Invoke-Checked $d8 $d8Args

Write-Host '== package classes.dex =='
$unsignedApk = Join-Path $build 'unsigned.apk'
Copy-Item -LiteralPath $baseApk -Destination $unsignedApk -Force
$dexDir = Join-Path $build 'dex'
Push-Location $dexDir
try {
    Invoke-Checked $jar @('uf', $unsignedApk, 'classes.dex')
} finally {
    Pop-Location
}
$jarList = & $jar tf $unsignedApk
if ($LASTEXITCODE -ne 0 -or $jarList -notcontains 'classes.dex') {
    throw 'classes.dex was not packaged into the APK'
}

Write-Host '== zipalign =='
$alignedApk = Join-Path $build 'aligned.apk'
Invoke-Checked $zipalign @('-f', '-p', '4', $unsignedApk, $alignedApk)

Write-Host '== sign =='
$outApk = Join-Path $dist ("JingPingGuard-v{0}.apk" -f $versionName)
Invoke-Checked $apksigner @(
    'sign', '--ks', $keystore, '--ks-key-alias', $keyAlias,
    '--ks-pass', ('pass:' + $storePass), '--key-pass', ('pass:' + $keyPass),
    '--out', $outApk, $alignedApk
)
Copy-Item -LiteralPath $outApk -Destination (Join-Path $dist 'JingPingGuard-latest.apk') -Force

Write-Host '== verify =='
& $apksigner verify --verbose --print-certs $outApk
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed' }

$size = (Get-Item -LiteralPath $outApk).Length
Write-Host ("Built: {0} ({1:N0} bytes)" -f $outApk, $size)
