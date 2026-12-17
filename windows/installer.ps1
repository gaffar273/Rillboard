param([Parameter(Mandatory = $true)][string]$Version)
$ErrorActionPreference = 'Stop'
$appRoot = Split-Path -Parent $PSScriptRoot
# Inno Setup installs per machine or per user; ISCC overrides both.
$candidates = @($env:ISCC,
    (Join-Path ${env:ProgramFiles(x86)} 'Inno Setup 6\ISCC.exe'),
    (Join-Path $env:ProgramFiles 'Inno Setup 6\ISCC.exe'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Inno Setup 6\ISCC.exe')) | Where-Object { $_ }
$compiler = $candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (!$compiler) { throw 'Inno Setup 6 is required to build the Windows installer: winget install JRSoftware.InnoSetup' }
& $compiler '/Q' "/DAppVersion=$Version" (Join-Path $PSScriptRoot 'installer.iss')
if ($LASTEXITCODE -ne 0) { throw "Inno Setup failed with exit code $LASTEXITCODE." }
$setup = Join-Path $appRoot 'dist\Rillboard-Setup.exe'
if (!(Test-Path -LiteralPath $setup -PathType Leaf)) { throw 'Inno Setup did not produce dist\Rillboard-Setup.exe.' }
Copy-Item -LiteralPath $setup -Destination (Join-Path $appRoot 'Rillboard-Setup.exe') -Force
Write-Output "Built Windows setup wizard Rillboard-Setup.exe ($Version)."
