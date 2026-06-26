$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$extensionRoot = Join-Path $root "vscode"
Push-Location $extensionRoot
try {
    npm install
    npm run package
} finally {
    Pop-Location
}

