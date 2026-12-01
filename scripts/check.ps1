param([switch]$Frontend,[switch]$SeedAccounts,[string]$BaseUrl)
. "$PSScriptRoot/common.ps1"
Invoke-OasTask {
    $config = Get-OasConfig
    if (-not $BaseUrl) { $BaseUrl = "http://127.0.0.1:$($config.OAS_DEV_API_PORT)/api/v1" }
    $urls = @("$($BaseUrl.TrimEnd('/'))/health")
    if ($Frontend) { $urls += "http://127.0.0.1:$($config.OAS_DEV_FRONTEND_PORT)/api/v1/health" }
    foreach ($url in $urls) {
        try { $result = Invoke-RestMethod -Uri $url -TimeoutSec 10 }
        catch { throw "Cannot reach $url. Confirm the corresponding server is running." }
        if ($result.status -ne 'UP') { throw "API readiness check failed at $url." }
        Write-Host "UP $url" -ForegroundColor Green
    }
    if ($SeedAccounts) {
        $secret = ConvertTo-SecureString $config.OAS_DEV_SEED_PASSWORD -AsPlainText -Force
        & "$PSScriptRoot/../server/scripts/check-dev-seed.ps1" -BaseUrl $BaseUrl -Username $config.OAS_DEV_SUPER_USER_USERNAME -Password $secret
    }
}
