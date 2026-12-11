$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$WinDir = Split-Path -Parent $ScriptDir
$DistDir = Join-Path $WinDir "dist"

Push-Location $WinDir
try {
    Write-Host "Running DrivePad Windows unit tests..." -ForegroundColor Cyan
    dotnet test DrivePadWin.sln -c Release

    Write-Host "Publishing portable folder & single-file DrivePadCompanion.exe (win-x64)..." -ForegroundColor Cyan
    if (Test-Path $DistDir) { Remove-Item -Recurse -Force $DistDir }
    $PortableDir = Join-Path $DistDir "portable"
    $SingleDir = Join-Path $DistDir "single"
    New-Item -ItemType Directory -Path $PortableDir | Out-Null
    New-Item -ItemType Directory -Path $SingleDir | Out-Null

    dotnet publish "src\DrivePad.WinApp\DrivePad.WinApp.csproj" `
        -c Release `
        -r win-x64 `
        --self-contained true `
        -p:PublishSingleFile=false `
        -o $PortableDir

    dotnet publish "src\DrivePad.WinApp\DrivePad.WinApp.csproj" `
        -c Release `
        -r win-x64 `
        --self-contained true `
        -p:PublishSingleFile=true `
        -p:IncludeNativeLibrariesForSelfExtract=true `
        -p:IncludeAllContentForSelfExtract=true `
        -o $SingleDir

    Copy-Item (Join-Path $SingleDir "DrivePadCompanion.exe") (Join-Path $DistDir "DrivePadCompanion.exe")
    Copy-Item (Join-Path $ScriptDir "install_vigembus.ps1") (Join-Path $PortableDir "install_vigembus.ps1")

    Write-Host "Running Windows smoke test..." -ForegroundColor Cyan
    & (Join-Path $DistDir "DrivePadCompanion.exe") --smoke-test
    if ($LASTEXITCODE -ne 0) { throw "Single-file smoke test failed with exit code $LASTEXITCODE" }

    Write-Host "Published Windows Companion to: $DistDir\DrivePadCompanion.exe and $PortableDir" -ForegroundColor Green
}
finally {
    Pop-Location
}
