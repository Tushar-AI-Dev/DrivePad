$ErrorActionPreference = "Stop"

Write-Host "Installing Nefarius ViGEmBus driver for Virtual Xbox 360 Controller support..." -ForegroundColor Cyan

if (Get-Command winget -ErrorAction SilentlyContinue) {
    winget install --id Nefarius.ViGEmBus --exact --accept-package-agreements --accept-source-agreements
    Write-Host "ViGEmBus installation completed. Restart DrivePad Companion (or reboot if prompted)." -ForegroundColor Green
}
else {
    Write-Host "winget not found. Opening official ViGEmBus GitHub Releases page..." -ForegroundColor Yellow
    Start-Process "https://github.com/nefarius/ViGEmBus/releases"
}
