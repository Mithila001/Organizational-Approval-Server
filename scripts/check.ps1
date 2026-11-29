param([switch]$SeedAccounts)

$ErrorActionPreference = 'Stop'
foreach ($url in 'http://127.0.0.1:8080/api/v1/health', 'http://127.0.0.1:5173/api/v1/health') {
    if ((Invoke-RestMethod -Uri $url -TimeoutSec 10).status -ne 'UP') { throw "API readiness check failed at $url." }
    Write-Output "UP $url"
}
if ($SeedAccounts) { & "$PSScriptRoot/../server/scripts/check-dev-seed.ps1" }
