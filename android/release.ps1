$ErrorActionPreference = 'Stop'
$tools = Get-ChildItem -Directory -LiteralPath (Join-Path $env:ANDROID_HOME 'build-tools') |
    Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
    Sort-Object { [Version]$_.Name } -Descending | Select-Object -First 1
if (!$tools) { throw 'Install Android SDK Build Tools.' }

Push-Location $PSScriptRoot
try {
    & .\gradlew.bat testDebugUnitTest assembleRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Android build or tests failed.' }

    $dir = Join-Path $env:LOCALAPPDATA 'Rillboard\AndroidSigning'
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $store = Join-Path $dir 'rillboard.p12'
    $protected = Join-Path $dir 'password.dpapi'
    if (!(Test-Path -LiteralPath $protected)) {
        if (Test-Path -LiteralPath $store) { throw 'Restore the matching key password before continuing.' }
        $random = New-Object byte[] 36
        $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $generator.GetBytes($random) } finally { $generator.Dispose() }
        $secret = ConvertTo-SecureString ([Convert]::ToBase64String($random)) -AsPlainText -Force
        $secret | ConvertFrom-SecureString | Set-Content -LiteralPath $protected -Encoding ascii
    }
    $secret = Get-Content -LiteralPath $protected | ConvertTo-SecureString
    $env:RILLBOARD_SIGNING_PASS = [System.Net.NetworkCredential]::new('', $secret).Password
    if (!(Test-Path -LiteralPath $store)) {
        & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $store -storetype PKCS12 -alias rillboard -storepass:env RILLBOARD_SIGNING_PASS -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=Rillboard Android"
        if ($LASTEXITCODE -ne 0) { throw 'Could not create the local Android key.' }
    }
    $folder = Join-Path $PSScriptRoot 'app\build\outputs\apk\release'
    $apk = Join-Path $folder 'Rillboard.apk'
    $unsigned = Join-Path $folder 'app-release-unsigned.apk'
    & (Join-Path $tools.FullName 'apksigner.bat') sign --ks $store --ks-key-alias rillboard --ks-pass env:RILLBOARD_SIGNING_PASS --out $apk $unsigned
    if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
    & (Join-Path $tools.FullName 'apksigner.bat') verify --verbose $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK verification failed.' }
    Get-FileHash -LiteralPath $apk -Algorithm SHA256
} finally {
    Remove-Item Env:\RILLBOARD_SIGNING_PASS -ErrorAction SilentlyContinue
    Pop-Location
}
