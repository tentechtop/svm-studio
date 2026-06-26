$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$chainRoot = $env:SVM_CHAIN_HOME
if ([string]::IsNullOrWhiteSpace($chainRoot)) {
    $chainRoot = "F:\workSpace2029\solana_golang"
}

if (-not (Test-Path (Join-Path $chainRoot "cmd\svmasm\main.go"))) {
    throw "svmasm compiler not found. Set SVM_CHAIN_HOME to the solana_golang repository."
}

$nodeCommand = Get-Command node -ErrorAction SilentlyContinue
if ($null -eq $nodeCommand) {
    throw "node is required to check the VSCode extension."
}

node --check (Join-Path $root "vscode\src\extension.js")
node -e "const qrcodeCore=require('./vscode/node_modules/qrcode/lib/core/qrcode'); const renderer=require('./vscode/node_modules/qrcode/lib/renderer/svg-tag'); const svg=renderer.render(qrcodeCore.create('svm-studio-smoke',{errorCorrectionLevel:'M'}),{margin:1,width:128}); if (!svg.includes('<svg')) { throw new Error('QR SVG render failed'); }"

$manifestPath = Join-Path $root "examples\hello.svm.json"
Get-Content -Path $manifestPath -Encoding UTF8 | ConvertFrom-Json | Out-Null

$distPath = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $distPath | Out-Null

$sourcePath = Join-Path $root "examples\hello.svmasm"
$bytecodePath = Join-Path $distPath "hello.svmbin"

Push-Location $chainRoot
try {
    go run ./cmd/svmasm $sourcePath $bytecodePath
} finally {
    Pop-Location
}

$bytecode = [System.IO.File]::ReadAllBytes($bytecodePath)
if ($bytecode.Length -lt 10) {
    throw "compiled bytecode is too short."
}

$magic = [System.Text.Encoding]::UTF8.GetString($bytecode, 0, 4)
if ($magic -ne "SVM1") {
    throw "compiled bytecode magic is invalid: $magic"
}

$format = [System.BitConverter]::ToUInt16($bytecode, 6)
if ($format -ne 2) {
    throw "compiled bytecode format is $format, expected manifest format 2."
}

Write-Host "SVM Studio smoke test passed: $bytecodePath"
