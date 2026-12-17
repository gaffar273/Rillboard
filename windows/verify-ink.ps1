param([switch]$StorageOnly)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$run = Join-Path $root ('qa\ink-check\' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $run -Force | Out-Null
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$app = Join-Path $run 'Rillboard.exe'
Copy-Item -LiteralPath (Join-Path $root 'dist\Rillboard.exe') -Destination $app
$refs = @('WindowsBase','PresentationCore','PresentationFramework') | ForEach-Object {
    '/reference:' + (Join-Path (Split-Path $compiler) "WPF\$_.dll")
}
$test = Join-Path $run 'InkCheck.exe'
& $compiler /nologo /target:exe /platform:x64 /reference:System.Windows.Forms.dll /reference:System.Drawing.dll /reference:System.Xaml.dll @refs ('/reference:' + $app) ('/win32manifest:' + (Join-Path $PSScriptRoot 'app.manifest')) ('/out:' + $test) (Join-Path $PSScriptRoot 'InkCheck.cs') (Join-Path $PSScriptRoot 'InkStorageCheck.cs')
if ($LASTEXITCODE -ne 0) { throw 'Desktop ink verification compilation failed.' }
if ($StorageOnly) {
    & $test $run storage | Tee-Object -FilePath (Join-Path $run 'checks.txt')
    if ($LASTEXITCODE -ne 0) { throw "Desktop ink storage check failed. Report in $run" }
    return
}
& $test $run | Tee-Object -FilePath (Join-Path $run 'checks.txt')
if ($LASTEXITCODE -ne 0) { throw "Desktop ink check failed. Report in $run" }
foreach ($stage in 'restore','cleared','recovery') {
    if ($stage -eq 'recovery') {
        # Intentionally damage only the disposable profile created by this run.
        $page = Join-Path $run 'profile\DesktopInk\page-000001.isf'
        if (!(Test-Path -LiteralPath "$page.bak")) { throw "Missing ink backup" }
        [IO.File]::WriteAllText($page, 'broken')
    }
    & $test $run $stage | Tee-Object -FilePath (Join-Path $run 'checks.txt') -Append
    if ($LASTEXITCODE -ne 0) { throw "Desktop ink $stage check failed. Report in $run" }
}
