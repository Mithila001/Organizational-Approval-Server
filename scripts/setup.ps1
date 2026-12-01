. "$PSScriptRoot/common.ps1"
Invoke-OasTask {
    Write-Host '[Setup] Checking prerequisites...'
    foreach ($command in 'git.exe','node.exe','npm.cmd','docker.exe') {
        if (-not (Get-Command $command -ErrorAction SilentlyContinue)) { throw "Missing $command. See docs/GETTING_STARTED.md." }
    }
    $nodeVersion = & node.exe -p 'process.versions.node'
    if ($LASTEXITCODE -or [version]$nodeVersion -lt [version]'22.12.0') { throw 'Install Node.js 22.12 or newer.' }
    & docker.exe compose version | Out-Host
    if ($LASTEXITCODE) { throw 'Install Docker Compose v2.' }
    Prepare-OasJava | Out-Null
    if (-not (Test-Path -LiteralPath $script:OasEnv)) {
        Copy-Item -LiteralPath (Join-Path $script:OasRoot '.env.example') -Destination $script:OasEnv
    }
    $config = Read-OasEnv
    $defaults = Read-OasEnv (Join-Path $script:OasRoot '.env.example')
    $legacyClient = Join-Path $script:OasRoot 'client/.env'
    if (Test-Path -LiteralPath $legacyClient -PathType Leaf) {
        $old = Read-OasEnv $legacyClient
        foreach ($key in 'VITE_API_BASE_URL','OAS_API_PROXY_TARGET') {
            if (-not $config.ContainsKey($key) -and $old[$key]) { Set-OasSetting $key $old[$key] }
        }
        Write-Host '[Config] client/.env is no longer read; recognized settings are migrated when missing. You may delete the old file.'
    }
    $config = Read-OasEnv
    foreach ($key in $defaults.Keys) {
        if (-not $config.ContainsKey($key)) { Set-OasSetting $key $defaults[$key] }
    }
    $config = Read-OasEnv
    if (-not $config.POSTGRES_ADMIN_PASSWORD) { Set-OasSetting 'POSTGRES_ADMIN_PASSWORD' ([guid]::NewGuid().ToString('N')) }
    $oldSecret = Join-Path $script:OasRoot 'runtime/oas-dev-db-password'
    if (-not $config.OAS_DEV_DB_PASSWORD) {
        $password = if (Test-Path -LiteralPath $oldSecret -PathType Leaf) { (Get-Content -Raw -LiteralPath $oldSecret).TrimEnd([char[]]@(13,10)) }
            else { [guid]::NewGuid().ToString('N') }
        Set-OasSetting 'OAS_DEV_DB_PASSWORD' $password
    }
    $config = Get-OasConfig
    Write-Host '[Config] Root .env is ready.'
    Start-OasDatabase $config -AllowPull
    $role = Assert-OasRole $config
    $database = Assert-OasDatabaseOwner $config 'oas_dev'
    Set-OasDatabasePassword $config $role
    if (-not $database) { Invoke-OasSql $config 'CREATE DATABASE oas_dev OWNER oas_dev' | Out-Host }
    Test-OasDatabaseLogin $config
    if (Test-Path -LiteralPath $oldSecret -PathType Leaf) {
        Remove-Item -LiteralPath $oldSecret -Force
        Write-Host '[Config] Removed obsolete database password file after verifying root .env.'
    }
    Write-Host '[Frontend] Installing dependencies...'
    Push-Location -LiteralPath (Join-Path $script:OasRoot 'client')
    try {
        & npm.cmd ci
        if ($LASTEXITCODE) { throw 'npm ci failed. Check the registry connection and output above.' }
    } finally { Pop-Location }
    Write-Host ''
    Write-Host 'Setup complete. Choose one backend command:' -ForegroundColor Green
    Write-Host '  .\scripts\seed-dev.ps1 -Mode Initialization  # reset; first-run setup'
    Write-Host '  .\scripts\seed-dev.ps1 -Mode Full            # reset; ready-to-use users'
    Write-Host '  .\scripts\start-backend.ps1                 # preserve data'
    Write-Host '  .\scripts\start-frontend.ps1                # second terminal'
}
