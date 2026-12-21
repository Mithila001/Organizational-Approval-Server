param([switch]$Frontend,[switch]$SeedAccounts,[string]$BaseUrl)
$ErrorActionPreference = 'Stop'
$settings = @{}
$path = Join-Path $PSScriptRoot '../.env.dev'
if (Test-Path -LiteralPath $path) {
    Get-Content -LiteralPath $path | ForEach-Object {
        if ($_ -match '^([A-Z][A-Z0-9_]*)=(.*)$') { $settings[$Matches[1]] = $Matches[2] }
    }
}
if (-not $BaseUrl) {
    $port = if ($env:OAS_API_PORT) { $env:OAS_API_PORT } elseif ($settings.OAS_API_PORT) { $settings.OAS_API_PORT } else { 8080 }
    $BaseUrl = "http://127.0.0.1:$port/api/v1"
}
$urls = @("$($BaseUrl.TrimEnd('/'))/health")
if ($Frontend) {
    $port = if ($env:OAS_FRONTEND_PORT) { $env:OAS_FRONTEND_PORT } elseif ($settings.OAS_FRONTEND_PORT) { $settings.OAS_FRONTEND_PORT } else { 5173 }
    $urls += "http://127.0.0.1:$port/api/v1/health"
}
foreach ($url in $urls) {
    $result = Invoke-RestMethod -Uri $url -TimeoutSec 10
    if ($result.status -ne 'UP') { throw "API readiness check failed at $url." }
    Write-Host "UP $url"
}
if ($SeedAccounts) {
    $username = if ($settings.OAS_BOOTSTRAP_USERNAME) { $settings.OAS_BOOTSTRAP_USERNAME } else { 'system' }
    $secret = Read-Host "Current protected fixture password for $username" -AsSecureString
    & "$PSScriptRoot/../server/scripts/check-dev-seed.ps1" -BaseUrl $BaseUrl -Username $username -Password $secret
}
