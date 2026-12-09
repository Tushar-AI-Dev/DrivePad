$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$WinDir = Split-Path -Parent $ScriptDir
$DistDir = Join-Path $WinDir "dist"

Push-Location $WinDir
try {
    Write-Host "Running DrivePad Windows unit tests..." -ForegroundColor Cyan
    dotnet test DrivePadWin.sln -c Release

    Write-Host "Publishing self-contained single-file DrivePadCompanion.exe (win-x64)..." -ForegroundColor Cyan
    if (Test-Path $DistDir) { Remove-Item -Recurse -Force $DistDir }
    New-Item -ItemType Directory -Path $DistDir | Out-Null

    dotnet publish "src\DrivePad.WinApp\DrivePad.WinApp.csproj" `
        -c Release `
        -r win-x64 `
        --self-contained true `
        -p:PublishSingleFile=true `
        -p:IncludeNativeLibrariesForSelfExtract=true `
        -p:EnableCompressionInSingleFile=true `
        -o $DistDir

    Write-Host "Published Windows Companion to: $DistDir\DrivePadCompanion.exe" -ForegroundColor Green
}
finally {
    Pop-Location
}
