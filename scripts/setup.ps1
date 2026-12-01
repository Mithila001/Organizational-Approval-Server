param([switch]$SkipFrontend)
. "$PSScriptRoot/common.ps1"
Invoke-OasTask {
    Write-Host '[Setup] Checking prerequisites...'
    $commands = @('git.exe','docker.exe')
    if (-not $SkipFrontend) { $commands += 'node.exe','npm.cmd' }
    foreach ($command in $commands) {
        if (-not (Get-Command $command -ErrorAction SilentlyContinue)) { throw "Missing $command. See docs/GETTING_STARTED.md." }
    }
    if (-not $SkipFrontend) {
        $nodeVersion = & node.exe -p 'process.versions.node'
        if ($LASTEXITCODE -or [version]$nodeVersion -lt [version]'22.12.0') { throw 'Install Node.js 22.12 or newer.' }
    }
    & docker.exe compose version | Out-Host
    if ($LASTEXITCODE) { throw 'Install Docker Compose v2.' }
    $template = Join-Path $script:OasRoot '.env.example'
    $defaults = Read-OasEnv $template
    if (-not (Test-Path -LiteralPath $script:OasEnv)) {
        Copy-Item -LiteralPath $template -Destination $script:OasEnv
        # Migrate only old local-development settings, never the old deployment values.
        $legacyPath = Join-Path $script:OasRoot '.env'
        $legacy = @{}
        if (Test-Path -LiteralPath $legacyPath -PathType Leaf) {
            $legacy = Read-OasEnv $legacyPath
            $migration = @{
                POSTGRES_ADMIN_PASSWORD = 'POSTGRES_ADMIN_PASSWORD'
                OAS_DEV_DB_PASSWORD = 'OAS_DB_PASSWORD'
                OAS_DEV_DB_PORT = 'OAS_DB_PORT'
                OAS_DEV_API_PORT = 'OAS_API_PORT'
                OAS_DEV_FRONTEND_PORT = 'OAS_FRONTEND_PORT'
                OAS_DEV_SCANNER_ENABLED = 'OAS_SCANNER_ENABLED'
                OAS_DEV_SUPER_USER_USERNAME = 'OAS_BOOTSTRAP_USERNAME'
                OAS_DEV_SUPER_USER_DISPLAY_NAME = 'OAS_BOOTSTRAP_DISPLAY_NAME'
                OAS_DEV_INITIAL_PASSWORD = 'OAS_BOOTSTRAP_PASSWORD'
                OAS_DEV_SEED_PASSWORD = 'OAS_DEV_SEED_PASSWORD'
                VITE_API_BASE_URL = 'VITE_API_BASE_URL'
                OAS_API_PROXY_TARGET = 'OAS_API_PROXY_TARGET'
            }
            foreach ($key in $migration.Keys) {
                if ($legacy[$key]) { Set-OasSetting $migration[$key] $legacy[$key] }
            }
            Write-Host '[Config] Migrated known development settings from the old root .env to .env.dev. Review and remove the obsolete file separately.'
        }
        $legacyClient = Join-Path $script:OasRoot 'client/.env'
        if (Test-Path -LiteralPath $legacyClient -PathType Leaf) {
            $old = Read-OasEnv $legacyClient
            foreach ($key in 'VITE_API_BASE_URL','OAS_API_PROXY_TARGET') {
                if (-not $legacy[$key] -and $old[$key]) { Set-OasSetting $key $old[$key] }
            }
            Write-Host '[Config] The old client/.env is no longer used. Review and remove it separately.'
        }
    }
    $config = Read-OasEnv
    # Only add common and local-development settings, not deployment-only flags.
    foreach ($key in $defaults.Keys) {
        if ($key -notin @('OAS_BOOTSTRAP_ENABLED','OAS_DEMO_LOCAL_HTTP') -and -not $config.ContainsKey($key)) {
            Set-OasSetting $key $defaults[$key]
        }
    }
    $config = Read-OasEnv
    if ($config.OAS_PROFILE -cne 'dev' -or $config.OAS_DB_NAME -cne 'oas_dev' -or $config.OAS_DB_USER -cne 'oas_dev') {
        throw '.env.dev must identify the local oas_dev database and role. Check OAS_PROFILE, OAS_DB_NAME and OAS_DB_USER.'
    }
    if (-not $config.POSTGRES_ADMIN_PASSWORD) { Set-OasSetting 'POSTGRES_ADMIN_PASSWORD' ([guid]::NewGuid().ToString('N')) }
    $oldSecret = Join-Path $script:OasRoot 'runtime/oas-dev-db-password'
    if (-not $config.OAS_DB_PASSWORD) {
        $password = if (Test-Path -LiteralPath $oldSecret -PathType Leaf) { (Get-Content -Raw -LiteralPath $oldSecret).TrimEnd([char[]]@(13,10)) }
            else { [guid]::NewGuid().ToString('N') }
        Set-OasSetting 'OAS_DB_PASSWORD' $password
    }
    if (-not $config.OAS_BOOTSTRAP_PASSWORD) { Set-OasSetting 'OAS_BOOTSTRAP_PASSWORD' 'LocalAdmin123!' }
    $config = Get-OasConfig
    Prepare-OasJava $config | Out-Null
    Write-Host '[Config] Root .env.dev is ready.'
    Start-OasDatabase $config -AllowPull
    $role = Assert-OasRole $config
    $database = Assert-OasDatabaseOwner $config 'oas_dev'
    Set-OasDatabasePassword $config $role
    if (-not $database) { Invoke-OasSql $config 'CREATE DATABASE oas_dev OWNER oas_dev' | Out-Host }
    Test-OasDatabaseLogin $config
    if (Test-Path -LiteralPath $oldSecret -PathType Leaf) {
        Remove-Item -LiteralPath $oldSecret -Force
        Write-Host '[Config] Removed obsolete database password file after verifying root .env.dev.'
    }
    if (-not $SkipFrontend) {
        Write-Host '[Frontend] Installing dependencies...'
        Push-Location -LiteralPath (Join-Path $script:OasRoot 'client')
        try {
            & npm.cmd ci
            if ($LASTEXITCODE) { throw 'npm ci failed. Check the registry connection and output above.' }
        } finally { Pop-Location }
    }
    Write-Host ''
    Write-Host 'Setup complete. Choose one backend command:' -ForegroundColor Green
    Write-Host '  .\scripts\seed-dev.ps1 -Mode Initialization  # reset; first-run setup'
    Write-Host '  .\scripts\seed-dev.ps1 -Mode Full            # reset; workflows and sample activity'
    Write-Host '  .\scripts\start-backend.ps1                 # preserve data'
    Write-Host '  .\scripts\start-frontend.ps1                # second terminal'
}
