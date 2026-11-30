param(
    [switch]$SeedAccounts,
    [string]$BaseUrl = 'http://localhost:8080/api/v1',
    [switch]$Frontend
)

$ErrorActionPreference = 'Stop'
$urls = @("$($BaseUrl.TrimEnd('/'))/health")
if ($Frontend) { $urls += 'http://127.0.0.1:5173/api/v1/health' }
foreach ($url in $urls) {
    if ((Invoke-RestMethod -Uri $url -TimeoutSec 10).status -ne 'UP') { throw "API readiness check failed at $url." }
    Write-Output "UP $url"
}
if ($SeedAccounts) { & "$PSScriptRoot/../server/scripts/check-dev-seed.ps1" -BaseUrl $BaseUrl }
