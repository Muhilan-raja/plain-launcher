# Builds plain-launcher.apk. No Gradle: just a JDK, Android build-tools and android.jar.
# Expects them unpacked in .\tools (any folder depth). Add -Install to put it on a connected phone.
param([switch]$Install)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$out = Join-Path $root 'build'

function Find-Tool($name) {
    $hit = Get-ChildItem (Join-Path $root 'tools') -Recurse -File -Filter $name -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if (-not $hit) { throw "$name not found under .\tools" }
    $hit.FullName
}
function Invoke-Step($exe, $arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path $exe -Leaf) failed with exit code $LASTEXITCODE" }
}

$jdk = Split-Path (Find-Tool 'javac.exe')
$java = Join-Path $jdk 'java.exe'
$buildTools = Split-Path (Find-Tool 'aapt2.exe')
$androidJar = Find-Tool 'android.jar'

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory "$out\classes", "$out\gen", "$out\dex" | Out-Null

# Resources and manifest
Invoke-Step "$buildTools\aapt2.exe" @('compile', '--dir', "$root\res", '-o', "$out\res.zip")
Invoke-Step "$buildTools\aapt2.exe" @('link', '-I', $androidJar, '--manifest', "$root\AndroidManifest.xml",
    '--min-sdk-version', '26', '--target-sdk-version', '35', '--version-code', '10', '--version-name', '6.4', '--java', "$out\gen",
    '-o', "$out\unsigned.apk", "$out\res.zip")

# Java -> class files -> Android bytecode
$sources = @(Get-ChildItem "$root\src", "$out\gen" -Recurse -Filter *.java | ForEach-Object FullName)
Invoke-Step "$jdk\javac.exe" (@('-nowarn', '-Xlint:-options', '-encoding', 'UTF-8', '-source', '8', '-target', '8',
    '-bootclasspath', "$androidJar;$buildTools\core-lambda-stubs.jar", '-d', "$out\classes") + $sources)
Invoke-Step "$jdk\jar.exe" @('cf', "$out\classes.jar", '-C', "$out\classes", '.')
Invoke-Step $java @('-cp', "$buildTools\lib\d8.jar", 'com.android.tools.r8.D8', '--release', '--min-api', '26',
    '--lib', $androidJar, '--output', "$out\dex", "$out\classes.jar")
Invoke-Step "$jdk\jar.exe" @('ufM', "$out\unsigned.apk", '-C', "$out\dex", 'classes.dex')

# Sign. Keep signing.keystore: updates only install over an app signed with the same key.
$key = Join-Path $root 'signing.keystore'
if (-not (Test-Path $key)) {
    Invoke-Step "$jdk\keytool.exe" @('-genkeypair', '-keystore', $key, '-storepass', 'android', '-keypass', 'android',
        '-alias', 'plain', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=Plain Launcher')
}
$apk = Join-Path $root 'plain-launcher.apk'
Invoke-Step "$buildTools\zipalign.exe" @('-f', '-p', '4', "$out\unsigned.apk", "$out\aligned.apk")
Invoke-Step $java @('-jar', "$buildTools\lib\apksigner.jar", 'sign', '--ks', $key, '--ks-pass', 'pass:android',
    '--out', $apk, "$out\aligned.apk")
Invoke-Step $java @('-jar', "$buildTools\lib\apksigner.jar", 'verify', $apk)
Write-Host "Built $apk ($([math]::Round((Get-Item $apk).Length / 1KB)) KB)"

if ($Install) { Invoke-Step 'adb' @('install', '-r', $apk) }
