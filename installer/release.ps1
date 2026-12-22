# Build from the same allowlisted sources that will be published.
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot
Set-Location $root
Add-Type -AssemblyName System.IO.Compression.FileSystem
$stage=Join-Path $root "build\release-$([guid]::NewGuid())"
New-Item -ItemType Directory -Path $stage -Force | Out-Null
$files=@('.gitignore','LICENSE','THIRD_PARTY.md','README.md','build.ps1','native.cmd','engine.py',
    'installer\Setup.cs','installer\Uninstall.cs','installer\Launcher.cs','installer\build.ps1',
    'installer\release.ps1','installer\downloads.lock','src\WinClick.c','tests\InstallStart.ps1')
foreach($pattern in 'src\*.java','tests\*.java','tests\*.py','installer\licenses\*.txt'){
    foreach($file in Get-ChildItem -File $pattern){$files+=$file.FullName.Substring($root.Length+1)}
}
foreach($path in $files){
    $source=Get-Item -LiteralPath $path
    if(($source.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $source.Length -gt 512KB){throw "Unexpected release file: $path"}
    $text=[IO.File]::ReadAllText($source.FullName)
    if($text -match 'C:\\Use[r]s\\|codex-clipboar[d]-|gh[pousr]_[a-z0-9]{30,}|hf_[a-z0-9]{25,}|-----BEGI[N] [A-Z ]*PRIVATE KEY-----'){throw "Review private material: $path"}
    New-Item -ItemType Directory -Force (Split-Path "$stage\$path") | Out-Null
    Copy-Item -LiteralPath $source.FullName -Destination "$stage\$path"
}
$archive="$stage.zip"
[IO.Compression.ZipFile]::CreateFromDirectory($stage,$archive)
try { & "$stage\build.ps1" -Installer } finally { Set-Location $root }
$exe="$stage\dist\ScreenKo-Setup.exe"
$assembly=[Reflection.Assembly]::LoadFrom($exe)
Add-Type -AssemblyName System.IO.Compression
$zip=[IO.Compression.ZipArchive]::new($assembly.GetManifestResourceStream('payload'),[IO.Compression.ZipArchiveMode]::Read)
try {
    if($zip.Entries.Count -ne 15 -or (Get-Item $exe).Length -gt 1MB){throw 'Unexpected installer size or file count'}
    foreach($item in $zip.Entries){
        if($item.FullName -notmatch '^(ScreenKo\.exe|Uninstall\.exe|app/(screen\.jar|ScreenKoWindow\.dll)|engine\.py|README\.md|LICENSE|THIRD_PARTY\.md|licenses/(downloads\.lock|(CTranslate2|Gemma-policy|Gemma-terms|llama\.cpp|Notice|PaddleOCR)\.txt))$'){throw $item.FullName}
    }
} finally { $zip.Dispose() }
& powershell.exe -NoProfile -NonInteractive -File "$stage\tests\InstallStart.ps1" -Installer $exe
if ($LASTEXITCODE) { throw 'Fresh install or retry test failed' }
New-Item -ItemType Directory -Force "$root\dist" | Out-Null
Copy-Item -LiteralPath $archive -Destination "$root\dist\ScreenKo-source.zip" -Force
Copy-Item -LiteralPath $exe -Destination "$root\dist\ScreenKo-Setup.exe" -Force
Write-Output "Verified $($files.Count) source files and 15 installer entries."
