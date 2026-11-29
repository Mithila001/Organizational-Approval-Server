$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) 'client')
try {
    if (-not (Test-Path -LiteralPath 'node_modules/.bin/vite.cmd')) { throw 'Run scripts/setup.ps1 or run npm ci from client/.' }
    & npm.cmd run dev
    if ($LASTEXITCODE) { throw 'Vite failed. Check the output above and confirm port 5173 is free.' }
} finally { Pop-Location }
