param([Parameter(Mandatory=$true)][string]$Installer)
# Use the same .NET Framework as Setup.exe. Stop before network or registration.
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.IO.Compression
[void][Reflection.Assembly]::LoadFrom((Resolve-Path $Installer).Path)
foreach($case in @(@(0,'0 B'),@(137362,'137.4 KB'),@(490667752,'490.67 MB'),@(2489909760L,'2.49 GB'))){
    if ([Package]::Size($case[0]).Replace(',','.') -ne $case[1]){throw "Wrong byte display: $case"}
}
$testRoot=Join-Path $PSScriptRoot "..\build\install-start-$([guid]::NewGuid())"
$settings=Join-Path $testRoot 'screenko.properties'
foreach($mode in 'fresh','retry'){
    if($mode -eq 'retry'){Set-Content -LiteralPath $settings -Value 'keep'}
    $cancel=[Threading.CancellationTokenSource]::new()
    $progress=[Action[int,string]]{param($n,$label) $cancel.Cancel()}
    $package=[Package]::new($testRoot,$progress,$cancel.Token)
    try {
        $package.InstallFiles()
        throw 'Expected cancellation'
    } catch {
        if($_.Exception.GetBaseException() -isnot [OperationCanceledException]){throw}
    } finally {$cancel.Dispose()}
    if(!(Test-Path "$testRoot\ScreenKo-setup.log")){throw 'Missing setup log'}
    if(!(Test-Path "$testRoot\licenses\downloads.lock")){throw 'Extraction did not complete'}
    if($mode -eq 'fresh'){
        # Recreate the incomplete 1.1.0 state with only a manifest and settings.
        $retryRoot="$testRoot-retry"
        New-Item -ItemType Directory $retryRoot | Out-Null
        Get-Content "$testRoot\ScreenKo.files" -TotalCount 8 | Set-Content "$retryRoot\ScreenKo.files"
        $testRoot=$retryRoot
        $settings=Join-Path $testRoot 'screenko.properties'
    } elseif((Get-Content $settings) -ne 'keep'){throw 'Settings changed'}
    Write-Output "$mode reached first download"
}
