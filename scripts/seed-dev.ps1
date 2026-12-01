param([string]$Mode)
. "$PSScriptRoot/common.ps1"
Invoke-OasTask {
    if ($Mode -notin @('Initialization','Organization','Configured','Full','Extended')) { throw 'Choose -Mode Initialization, Organization, Configured, Full or Extended. All replace local development data.' }
    $config = Get-OasConfig
    Assert-OasSeedConfig $config $Mode
    $keys = Prepare-OasJava $config
    Start-OasDatabase $config
    if (-not (Assert-OasRole $config) -or -not (Assert-OasDatabaseOwner $config 'oas_dev')) {
        throw 'Local database is not prepared. Run .\scripts\setup.ps1.'
    }
    Test-OasDatabaseLogin $config
    $legacy = Assert-OasDatabaseOwner $config 'oas_dev_seed'
    $connections = [int](Invoke-OasSql $config "SELECT count(*) FROM pg_stat_activity WHERE datname IN ('oas_dev','oas_dev_seed')")
    if ($connections -ne 0) {
        throw 'Stop the backend and close connected development database clients before seeding. No sessions are terminated automatically.'
    }
    Write-Host "[Seed] $Mode will replace all data in oas_dev." -ForegroundColor Yellow
    Invoke-OasSql $config 'DROP DATABASE oas_dev' | Out-Host
    Invoke-OasSql $config 'CREATE DATABASE oas_dev OWNER oas_dev' | Out-Host
    if ($legacy) {
        Write-Host '[Seed] Removing obsolete oas_dev_seed database.' -ForegroundColor Yellow
        Invoke-OasSql $config 'DROP DATABASE oas_dev_seed' | Out-Host
    }
    Write-Host '[Seed] Database recreated. Flyway and seeding will run during backend startup.'
    Write-Host "Super User: $($config.OAS_BOOTSTRAP_USERNAME). See root .env.dev for the login password."
    Start-OasBackend $config $keys $Mode
}
