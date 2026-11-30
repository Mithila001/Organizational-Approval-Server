param([switch]$Reset)

$ErrorActionPreference = 'Stop'
$server = Split-Path -Parent $PSScriptRoot
$root = Split-Path -Parent $server
$loginPassword = 'LocalDev1234!'
$settings = @{
    SPRING_DATASOURCE_PASSWORD = $env:SPRING_DATASOURCE_PASSWORD
    OAS_BOOTSTRAP_ENABLED = 'true'
    OAS_BOOTSTRAP_USERNAME = 'system'
    OAS_BOOTSTRAP_DISPLAY_NAME = 'Anika Perera'
    OAS_BOOTSTRAP_PASSWORD = "$loginPassword-setup"
    OAS_DEV_SUPER_USER_USERNAME = 'system'
    OAS_DEV_SUPER_USER_NEW_PASSWORD = $loginPassword
    OAS_DEV_EMPLOYEE_PASSWORD = $loginPassword
    OAS_DEV_SHARED_FIXTURE_LOGIN = 'true'
    OAS_DEV_INIT_CONFIG = Join-Path $server 'config/dev-organization.seed.json'
    OAS_MEDIA_ROOT = Join-Path $root 'runtime/seed-media'
}
$settings.OAS_DEV_SUPER_USER_PASSWORD = $settings.OAS_BOOTSTRAP_PASSWORD
if (-not $settings.SPRING_DATASOURCE_PASSWORD) {
    $secret = Join-Path $root 'runtime/oas-dev-db-password'
    if (-not (Test-Path -LiteralPath $secret)) { throw 'Run scripts/setup.ps1 or set SPRING_DATASOURCE_PASSWORD privately.' }
    $settings.SPRING_DATASOURCE_PASSWORD = Get-Content -Raw -LiteralPath $secret
}

function Invoke-SeedDatabaseAdmin([string]$Sql) {
    & docker compose exec -T postgres psql -X -At -v ON_ERROR_STOP=1 -U postgres -d postgres -c $Sql
    if ($LASTEXITCODE) { throw 'Local seed database command failed. Stop any backend using oas_dev_seed before resetting.' }
}

$previous = @{}
Push-Location -LiteralPath $root
try {
    & "$PSScriptRoot/dev.ps1" -Prepare
    & docker compose up -d --no-recreate --wait --wait-timeout 90 --pull never postgres
    if ($LASTEXITCODE) { throw 'Start Docker Desktop and run scripts/setup.ps1 to prepare PostgreSQL.' }
    $owner = Invoke-SeedDatabaseAdmin "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname='oas_dev_seed'"
    if ($owner -and $owner -ne 'oas_dev') { throw 'The seed database must be owned by oas_dev.' }
    if ($Reset -and $owner) {
        Invoke-SeedDatabaseAdmin 'DROP DATABASE oas_dev_seed'
        $owner = $null
    }
    if (-not $owner) { Invoke-SeedDatabaseAdmin 'CREATE DATABASE oas_dev_seed OWNER oas_dev' }

    foreach ($name in $settings.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name)
        [Environment]::SetEnvironmentVariable($name, $settings[$name])
    }
    & "$PSScriptRoot/dev.ps1" -Initialize -FixtureDatabase
} finally {
    foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name, $previous[$name]) }
    Pop-Location
}
