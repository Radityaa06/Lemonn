# Universal Windows 10 & 11 Build Script (run on Windows x64, ARM64, or x86)
param(
    [ValidateSet("x64", "arm64", "x86")]
    [string]$Arch = "x64",
    [switch]$InstallDeps
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

if ($InstallDeps) {
    Write-Host "Installing Python dependencies..." -ForegroundColor Cyan
    python -m pip install --upgrade pip
    python -m pip install -r requirements.txt pyinstaller
}

Write-Host "Generating AppIcon.ico..." -ForegroundColor Cyan
python scripts/generate_icon.py

Write-Host "Running unit tests..." -ForegroundColor Cyan
python -m unittest discover -s tests -v

Write-Host "Building Lemonn.exe ($Arch)..." -ForegroundColor Cyan
pyinstaller --clean --noconfirm packaging/lemonn.spec

if (Test-Path "dist/Lemonn.exe") {
    $TargetName = "dist/Lemonn-$Arch.exe"
    Copy-Item "dist/Lemonn.exe" $TargetName -Force
    $SizeMB = [math]::Round((Get-Item $TargetName).Length / 1MB, 1)
    Write-Host "Built $TargetName ($SizeMB MB)" -ForegroundColor Green
}

# Build Inno Setup installer automatically if ISCC is installed
$ISCC = Get-Command iscc.exe -ErrorAction SilentlyContinue
if (-not $ISCC) {
    $Fallback = "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe"
    if (Test-Path $Fallback) { $ISCC = Get-Item $Fallback }
}
if ($ISCC) {
    Write-Host "Building Inno Setup installer for $Arch..." -ForegroundColor Cyan
    & $ISCC "/DAppArch=$Arch" packaging/LemonnInstaller.iss
} else {
    Write-Host "Tip: Install Inno Setup 6 (winget install JRSoftware.InnoSetup) to build LemonnSetup-$Arch.exe" -ForegroundColor Yellow
}
