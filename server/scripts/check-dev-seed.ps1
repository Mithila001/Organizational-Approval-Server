$ErrorActionPreference = 'Stop'
$api = 'http://127.0.0.1:5173/api/v1'
if ((Invoke-RestMethod "$api/health").status -ne 'UP') { throw 'The development API is unavailable.' }
foreach ($username in 'admin','hr','hr1','director','manager1','manager2','staff1','staff2','staff3','staff4') {
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    $header = @{ 'X-XSRF-TOKEN' = $csrf.token }
    $login = Invoke-RestMethod "$api/auth/login" -WebSession $session -Headers $header -Method Post -ContentType 'application/json' -Body (@{
        username = $username
        password = 'DevPassword123'
    } | ConvertTo-Json)
    try {
        $profile = Invoke-RestMethod "$api/auth/me" -Headers @{ Authorization = "Bearer $($login.accessToken)" }
        if ($profile.username -ne $username -or $profile.mustChangePassword -or $login.mustChangePassword) {
            throw "Unexpected profile or forced password change for $username."
        }
        if ($username -eq 'admin') {
            $bearer = @{ Authorization = "Bearer $($login.accessToken)" }
            $workflows = Invoke-RestMethod "$api/workflows?size=100" -Headers $bearer
            $workflow = $workflows.items | Where-Object name -eq 'Development Approval Workflow'
            if (-not $workflow) { throw 'The sample workflow is missing.' }
            $detail = Invoke-RestMethod "$api/workflows/$($workflow.id)" -Headers $bearer
            if ($detail.mode -ne 'OPEN' -or @($detail.nodes).Count -ne 7) {
                throw 'Expected an open, seven-node development workflow.'
            }
        }
        Write-Output "Authenticated $username"
    } finally {
        $csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $session
        Invoke-RestMethod "$api/auth/logout" -WebSession $session -Headers @{ 'X-XSRF-TOKEN' = $csrf.token } -Method Post | Out-Null
    }
}
