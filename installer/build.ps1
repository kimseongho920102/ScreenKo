param([Parameter(Mandatory=$true)][string]$Image)
$ErrorActionPreference='Stop'
$work=Split-Path $Image
$root=Split-Path $PSScriptRoot
$csc="$env:windir\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
$opts=@('/nologo','/optimize+','/platform:x64','/target:winexe','/codepage:65001','/r:System.Windows.Forms.dll','/r:System.Drawing.dll','/r:System.IO.Compression.dll','/r:Microsoft.CSharp.dll')
foreach ($program in 'Launcher','Uninstall') {
    & $csc @opts "/out:$work\$program.exe" "$PSScriptRoot\$program.cs"
    if ($LASTEXITCODE) { throw "$program compilation failed" }
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::Open("$work\payload.zip",'Create')
function Add-ScreenKoFile($file,$name) {
    [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$file,$name)
}
try {
    Add-ScreenKoFile "$PSScriptRoot\downloads.lock" 'licenses/downloads.lock'
    Add-ScreenKoFile "$work\Launcher.exe" 'ScreenKo.exe'
    Add-ScreenKoFile "$work\Uninstall.exe" 'Uninstall.exe'
    foreach($name in 'screen.jar','ScreenKoWindow.dll'){Add-ScreenKoFile "$Image\$name" "app/$name"}
    foreach($name in 'engine.py','README.md','LICENSE','THIRD_PARTY.md'){Add-ScreenKoFile "$root\$name" $name}
    foreach($name in 'CTranslate2','Gemma-policy','Gemma-terms','llama.cpp','Notice','PaddleOCR'){
        Add-ScreenKoFile "$PSScriptRoot\licenses\$name.txt" "licenses/$name.txt"
    }
} finally { $zip.Dispose() }
New-Item -ItemType Directory -Force "$root\dist" | Out-Null
& $csc @opts "/resource:$work\payload.zip,payload" "/resource:$PSScriptRoot\downloads.lock,downloads" "/resource:$PSScriptRoot\licenses\Gemma-terms.txt,terms" "/resource:$PSScriptRoot\licenses\Gemma-policy.txt,policy" "/out:$root\dist\ScreenKo-Setup.exe" "$PSScriptRoot\Setup.cs"
if($LASTEXITCODE){throw 'Installer compilation failed'}
Get-Item "$root\dist\ScreenKo-Setup.exe" | Format-List FullName,Length
