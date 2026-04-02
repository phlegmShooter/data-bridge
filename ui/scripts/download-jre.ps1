$ErrorActionPreference = "Stop"
$jreDir = Join-Path $PSScriptRoot "..\bundled-jre"
$javaExe = Join-Path $jreDir "bin\java.exe"

if (Test-Path $javaExe) {
    Write-Host "JRE already downloaded and extracted at $jreDir. Skipping."
    exit 0
}

Write-Host "Downloading Eclipse Temurin JRE 17..."
# Fetch the binary directly from Adoptium V3 API
$zipUrl = "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jre/hotspot/normal/eclipse?project=jdk"
$zipFile = Join-Path $PSScriptRoot "jre17.zip"

Invoke-WebRequest -Uri $zipUrl -OutFile $zipFile

Write-Host "Extracting JRE to $jreDir..."
if (Test-Path $jreDir) { Remove-Item -Recurse -Force $jreDir }
New-Item -ItemType Directory -Force -Path $jreDir | Out-Null

$tempDir = Join-Path $jreDir "_temp"
Expand-Archive -Path $zipFile -DestinationPath $tempDir -Force

# The zip contains a nested folder (e.g., jdk-17.0.x+y-jre). We need to move its contents up.
$extractedBaseDir = Get-ChildItem -Path $tempDir -Directory | Select-Object -First 1

Write-Host "Moving extracted JRE contents from $($extractedBaseDir.FullName) up..."
Get-ChildItem -Path $extractedBaseDir.FullName | Move-Item -Destination $jreDir -Force

# Cleanup
Remove-Item -Recurse -Force $tempDir
Remove-Item -Force $zipFile

Write-Host "✅ Bundled JRE 17 successfully installed to $jreDir"
