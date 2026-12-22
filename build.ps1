param([switch]$Installer)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$jdk = @("$env:USERPROFILE\.jdks\ms-21.0.10", $env:JAVA_HOME, (Split-Path (Split-Path (Get-Command javac).Source))) |
    Where-Object { $_ -and (Test-Path "$_\bin\jpackage.exe") } | Select-Object -First 1
if (!$jdk) { throw 'Set JAVA_HOME to JDK 21.' }
$stage = "build\$([guid]::NewGuid())"
New-Item -ItemType Directory -Path "$stage\classes","$stage\input" | Out-Null
& "$jdk\bin\javac.exe" --release 21 -encoding UTF-8 -Xlint:all -d "$stage\classes" (Get-ChildItem src\*.java).FullName
if ($LASTEXITCODE) { throw 'Compilation failed' }
& "$jdk\bin\jar.exe" --create --file "$stage\input\screen.jar" -C "$stage\classes" .
if ($LASTEXITCODE) { throw 'JAR failed' }
& .\native.cmd $jdk "$stage\input"
if ($LASTEXITCODE) { throw 'Windows click-through module build failed' }
if ($Installer -or !(Test-Path -LiteralPath 'Setup.cmd')) {
    & .\installer\build.ps1 -Image "$PSScriptRoot\$stage\input"
    return
}
& "$jdk\bin\jpackage.exe" --type app-image --name ScreenKo --dest $stage --input "$stage\input" --main-jar screen.jar --main-class ScreenKo --add-modules java.desktop --java-options "-Dfile.encoding=UTF-8"
if ($LASTEXITCODE) { throw 'Packaging failed' }
New-Item -ItemType Directory -Force dist | Out-Null
Copy-Item "$stage\ScreenKo" dist -Recurse -Force
Copy-Item engine.py,setup.ps1,Setup.cmd,README.md dist\ScreenKo -Force
Write-Output 'Built dist\ScreenKo\ScreenKo.exe'
