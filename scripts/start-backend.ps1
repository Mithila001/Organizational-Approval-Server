param([switch]$Seed, [switch]$Initialize)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$previousPassword = $env:SPRING_DATASOURCE_PASSWORD
Push-Location -LiteralPath $root
try {
    if (-not $previousPassword) {
        $secret = Join-Path $root 'runtime/oas-dev-db-password'
        if (-not (Test-Path -LiteralPath $secret)) { throw 'Run scripts/setup.ps1 or set SPRING_DATASOURCE_PASSWORD privately.' }
        $env:SPRING_DATASOURCE_PASSWORD = Get-Content -Raw -LiteralPath $secret
    }
    & docker compose up -d --no-recreate --wait --wait-timeout 90 --pull never postgres
    if ($LASTEXITCODE) { throw 'Start Docker Desktop, check port 5433, and run scripts/setup.ps1 if PostgreSQL is missing.' }
    & "$root/server/scripts/dev.ps1" -Seed:$Seed -Initialize:$Initialize
} finally {
    $env:SPRING_DATASOURCE_PASSWORD = $previousPassword
    Pop-Location
}
