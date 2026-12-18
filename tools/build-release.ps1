[CmdletBinding()]
param(
    [switch]$CreateKey,
    [switch]$Verify
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$signingDirectory = Join-Path $env:LOCALAPPDATA 'RepForge/signing'
$keystore = Join-Path $signingDirectory 'repforge-release.p12'
$passwordFile = Join-Path $signingDirectory 'password.dpapi'
$oldStore = $env:REPFORGE_SIGNING_STORE
$oldPassword = $env:REPFORGE_SIGNING_PASSWORD

try {
    if (!(Test-Path -LiteralPath $passwordFile)) {
        if (!$CreateKey -or (Test-Path -LiteralPath $keystore)) {
            throw 'Release credentials are unavailable. Restore the existing release credentials, or use -CreateKey for the first release.'
        }
        New-Item -ItemType Directory -Path $signingDirectory -Force | Out-Null
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $bytes = New-Object byte[] 36
            $random.GetBytes($bytes)
            $secret = ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force
            $secret | ConvertFrom-SecureString | Set-Content -Encoding ascii -LiteralPath $passwordFile
        } finally {
            $random.Dispose()
        }
    }

    $secret = (Get-Content -Raw -LiteralPath $passwordFile).Trim() | ConvertTo-SecureString
    $env:REPFORGE_SIGNING_STORE = $keystore
    $env:REPFORGE_SIGNING_PASSWORD = [Net.NetworkCredential]::new('', $secret).Password
    if (!(Test-Path -LiteralPath $keystore)) {
        if (!$CreateKey) {
            throw 'The release keystore is missing. Restore it before building an update.'
        }
        $pending = Join-Path $signingDirectory ('new-' + [Guid]::NewGuid() + '.p12')
        & keytool -genkeypair -alias repforge -keyalg RSA -keysize 3072 -validity 10000 `
            -dname 'CN=RepForge' -storetype PKCS12 -keystore $pending -storepass:env REPFORGE_SIGNING_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'Release key generation failed.' }
        Move-Item -LiteralPath $pending -Destination $keystore
    }

    $tasks = @('assembleRelease')
    if ($Verify) { $tasks += @('testDebugUnitTest', 'lintRelease') }
    Push-Location -LiteralPath $project
    try {
        & .\gradlew.bat @tasks --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Release build failed.' }
    } finally {
        Pop-Location
    }
} finally {
    $env:REPFORGE_SIGNING_PASSWORD = $oldPassword
    $env:REPFORGE_SIGNING_STORE = $oldStore
}

