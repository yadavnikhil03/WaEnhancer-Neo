<#
Builds the release APK, signs it with the release key and checks the signature, so it installs
over a published release. Nothing is uploaded.

  powershell -ExecutionPolicy Bypass -File scripts\test-build.ps1 [-Install] [-AskPassword]

The keystore password is asked once and saved next to the keystore, encrypted by Windows for this
user on this PC. Use -AskPassword to type it every time and save nothing.
#>
param(
    [string]$KeyStore = "$HOME\WaEnhancer-Neo-signing\release.jks",
    [switch]$Install,
    [switch]$AskPassword
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$passwordFile = "$KeyStore.password.xml"

if (-not (Test-Path $KeyStore)) { throw "Keystore not found: $KeyStore" }
if ((Resolve-Path $KeyStore).Path.StartsWith("$root\")) { throw 'Keep the keystore outside the repository.' }
if (-not $env:JAVA_HOME) {
    $jdk = Get-ChildItem "$HOME\.jdks" -Directory | Where-Object Name -Match '-21\.' | Select-Object -Last 1
    if (-not $jdk) { throw 'JDK 21 not found. Set JAVA_HOME.' }
    $env:JAVA_HOME = $jdk.FullName
}
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
$tools = Get-ChildItem "$env:ANDROID_HOME\build-tools" -Directory |
    Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1
$apksigner = Join-Path $tools.FullName 'apksigner.bat'

# The published fingerprint is what users compare with, so it is also the reference here.
$match = Select-String -Path "$root\README.md" -Pattern 'SHA-256: ([0-9A-F:]{95})'
$expected = $match.Matches[0].Groups[1].Value.Replace(':', '').ToLower()

# An environment variable, because command lines are visible to other programs.
function Set-PasswordVariable([securestring]$Password) {
    $env:NEO_KS_PASS = (New-Object Management.Automation.PSCredential 'key', $Password).GetNetworkCredential().Password
}

function Test-KeyStorePassword([securestring]$Password) {
    if ($Password.Length -eq 0) { return $false }
    try {
        Set-PasswordVariable $Password
        & "$env:JAVA_HOME\bin\keytool.exe" -list -keystore $KeyStore -storepass:env NEO_KS_PASS | Out-Null
        return $LASTEXITCODE -eq 0
    } finally {
        Remove-Item Env:NEO_KS_PASS -ErrorAction SilentlyContinue
    }
}

$password = $null
if (-not $AskPassword -and (Test-Path $passwordFile)) { $password = Import-Clixml $passwordFile }
if (-not $password -or -not (Test-KeyStorePassword $password)) {
    for ($try = 1; ; $try++) {
        $password = Read-Host 'Keystore password' -AsSecureString
        if (Test-KeyStorePassword $password) { break }
        if ($try -eq 3) { throw 'The password is empty or wrong.' }
        Write-Host 'The password is empty or wrong. Try again.'
    }
    if (-not $AskPassword) { $password | Export-Clixml $passwordFile }
}

Write-Host 'Password accepted. Testing and building, this takes a few minutes...'
Push-Location $root
try {
    & .\gradlew.bat testWhatsappDebugUnitTest assembleWhatsappRelease --console=plain -q
    if ($LASTEXITCODE -ne 0) { throw 'The build or a test failed.' }
    $commit = (git rev-parse HEAD).Substring(0, 8).ToUpper()
} finally { Pop-Location }

$apk = Get-ChildItem "$root\app\build\outputs\apk\whatsapp\release\*.apk" |
    Where-Object { $_.Name.Contains($commit) } | Select-Object -First 1
if (-not $apk) { throw "No APK found for commit $commit." }

$output = "$HOME\Downloads\Neo-test-$commit.apk"
$unverified = "$output.tmp"
try {
    Set-PasswordVariable $password
    & $apksigner sign --ks $KeyStore --ks-pass env:NEO_KS_PASS --v4-signing-enabled false --out $unverified $apk.FullName
    if ($LASTEXITCODE -ne 0) { throw 'Signing failed.' }
} finally {
    Remove-Item Env:NEO_KS_PASS -ErrorAction SilentlyContinue
}

$certificate = & $apksigner verify --print-certs $unverified
if ($LASTEXITCODE -ne 0 -or -not ($certificate -match "SHA-256 digest: $expected")) {
    Remove-Item $unverified
    throw 'The signature does not match the fingerprint in README.md. The APK was deleted.'
}
Move-Item $unverified $output -Force
Write-Host "Signed and verified: $output"

if ($Install) {
    & "$env:ANDROID_HOME\platform-tools\adb.exe" install -r $output
    if ($LASTEXITCODE -ne 0) { throw 'Install failed. Check the USB connection.' }
}
