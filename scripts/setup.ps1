$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$appSecret = Join-Path $root 'runtime/oas-dev-db-password'
foreach ($command in 'git.exe', 'node.exe', 'npm.cmd', 'docker.exe') {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Missing $command. Install Git for Windows, Node.js with npm, and Docker Desktop as described in docs/GETTING_STARTED.md."
    }
}
$nodeVersion = & node.exe -p 'process.versions.node'
if ($LASTEXITCODE -or [version]$nodeVersion -lt [version]'22.12.0') { throw 'Install Node.js 22.12 or later.' }
& npm.cmd --version
if ($LASTEXITCODE) { throw 'Repair the Node.js installation so npm.cmd runs successfully.' }
& docker compose version
if ($LASTEXITCODE) { throw 'Install Docker Desktop with the Compose v2 plugin.' }
& docker info --format '{{.ServerVersion}}'
if ($LASTEXITCODE) { throw 'Start Docker Desktop in Linux containers mode and retry.' }

& "$root/server/scripts/dev.ps1" -Prepare
Push-Location -LiteralPath $root
try {
    if (-not (Test-Path -LiteralPath '.env')) { Copy-Item .env.example .env }
    $dotenv = Get-Content -Raw -LiteralPath '.env'
    if ($dotenv -notmatch '(?m)^[ \t]*POSTGRES_ADMIN_PASSWORD[ \t]*=[ \t]*[^\s#]') {
        $adminPassword = [guid]::NewGuid().ToString('N')
        # Append only when missing. Preserve all other settings.
        if ($dotenv -match '(?m)^[ \t]*POSTGRES_ADMIN_PASSWORD[ \t]*=') {
            $dotenv = $dotenv -replace '(?m)^[ \t]*POSTGRES_ADMIN_PASSWORD[ \t]*=[ \t]*(?:#[^\r\n]*)?(?=\r?$)', "POSTGRES_ADMIN_PASSWORD=$adminPassword"
        } else {
            $dotenv += "`r`nPOSTGRES_ADMIN_PASSWORD=$adminPassword`r`n"
        }
        [IO.File]::WriteAllText((Join-Path $root '.env'), $dotenv)
    }
    & docker compose up -d --no-recreate --wait --wait-timeout 90 postgres
    if ($LASTEXITCODE) { throw 'PostgreSQL did not become ready. Inspect docker compose logs postgres and check port 5433.' }

    $role = & docker compose exec -T postgres psql -X -At -U postgres -d postgres -c "SELECT rolcanlogin AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls) FROM pg_roles WHERE rolname = 'oas_dev'"
    if ($LASTEXITCODE -or ($role -and $role -ne 't')) { throw 'Check PostgreSQL administration. The existing oas_dev role must be an unprivileged login.' }
    $database = & docker compose exec -T postgres psql -X -At -U postgres -d postgres -c "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = 'oas_dev'"
    if ($LASTEXITCODE -or ($database -and $database -ne 'oas_dev')) { throw 'Check PostgreSQL administration. The oas_dev database must be owned by oas_dev.' }

    $password = $env:SPRING_DATASOURCE_PASSWORD
    if ((-not $password -or -not $role) -and (Test-Path -LiteralPath $appSecret)) {
        $password = Get-Content -Raw -LiteralPath $appSecret
    }
    if (-not $password) {
        $password = if ($role) {
            [Net.NetworkCredential]::new('', (Read-Host 'Existing oas_dev database password' -AsSecureString)).Password
        } else {
            [guid]::NewGuid().ToString('N')
        }
    }
    if (-not $password -or $password -match '[\r\n]') { throw 'Supply a nonempty, single-line database password.' }

    $previousPassword = $env:PGPASSWORD
    try {
        $env:PGPASSWORD = $password
        if (-not $role) {
            # Save first so a retry can recover if database creation is interrupted.
            if (-not (Test-Path -LiteralPath $appSecret)) { [IO.File]::WriteAllText($appSecret, $password) }
            @'
\getenv app_password PGPASSWORD
CREATE ROLE oas_dev LOGIN PASSWORD :'app_password';
'@ | & docker compose exec -T -e PGPASSWORD postgres psql -X -q -v ON_ERROR_STOP=1 -U postgres -d postgres
            if ($LASTEXITCODE) { throw 'Could not create the local oas_dev role.' }
        }
        if (-not $database) {
            & docker compose exec -T postgres psql -X -U postgres -d postgres -c 'CREATE DATABASE oas_dev OWNER oas_dev'
            if ($LASTEXITCODE) { throw 'Could not create the local oas_dev database.' }
        }
        & docker compose exec -T -e PGPASSWORD postgres psql -X -w -h 127.0.0.1 -U oas_dev -d oas_dev -c 'SELECT current_user, current_database()'
        if ($LASTEXITCODE) { throw 'Local database login failed. Set SPRING_DATASOURCE_PASSWORD to the existing role password and retry.' }
        if (-not (Test-Path -LiteralPath $appSecret)) { [IO.File]::WriteAllText($appSecret, $password) }
    } finally {
        $env:PGPASSWORD = $previousPassword
    }

    if (-not (Test-Path -LiteralPath 'client/.env')) { Copy-Item client/.env.example client/.env }
    Push-Location -LiteralPath 'client'
    try {
        & npm.cmd ci
        if ($LASTEXITCODE) { throw 'npm ci failed. Check network access to the npm registry and retry setup.' }
    } finally { Pop-Location }
} finally { Pop-Location }

Write-Host @'
From the repository root in separate PowerShell terminals:
  .\scripts\start-backend.ps1
  .\scripts\start-frontend.ps1
For explicit first initialization, follow server/docs/project/DEVELOPMENT.md:
set OAS_DEV_INIT_CONFIG and private protected/fixture credentials, then use -Initialize.
Run .\scripts\check.ps1 for the backend alone; add -Frontend to check the Vite proxy.
Application http://127.0.0.1:5173
API         http://127.0.0.1:8080/api/v1
'@
