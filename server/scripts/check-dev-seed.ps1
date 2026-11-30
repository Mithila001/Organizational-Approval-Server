param(
    [string]$BaseUrl = 'http://localhost:8080/api/v1',
    [string]$Username = $env:OAS_DEV_SUPER_USER_USERNAME,
    [Security.SecureString]$Password
)

$ErrorActionPreference = 'Stop'
$api = $BaseUrl.TrimEnd('/')
$uri = [Uri]$api
if (-not $uri.IsAbsoluteUri -or -not $uri.IsLoopback -or $uri.Scheme -notin @('http','https') -or $uri.UserInfo -or $uri.Query -or $uri.Fragment -or $uri.AbsolutePath -ne '/api/v1') {
    throw 'Supply an explicit loopback backend URL ending in /api/v1. This development check refuses remote targets.'
}
if (-not $Username) { throw 'Supply -Username or OAS_DEV_SUPER_USER_USERNAME for the protected development identity.' }
$secret = if ($Password) { [Net.NetworkCredential]::new('', $Password).Password } elseif ($env:OAS_DEV_SUPER_USER_NEW_PASSWORD) { $env:OAS_DEV_SUPER_USER_NEW_PASSWORD } elseif ($env:OAS_DEV_SUPER_USER_PASSWORD) { $env:OAS_DEV_SUPER_USER_PASSWORD } else {
    $private = Read-Host 'Current Super User development password' -AsSecureString
    [Net.NetworkCredential]::new('', $private).Password
}
$session = $null
$login = $null
try {
    if ((Invoke-RestMethod "$api/health").status -ne 'UP') { throw 'The development API is unavailable.' }
    $csrf = Invoke-RestMethod "$api/auth/csrf" -SessionVariable session
    $login = Invoke-RestMethod "$api/auth/login" -WebSession $session -Headers @{ 'X-XSRF-TOKEN' = $csrf.token } -Method Post -ContentType 'application/json' -Body (@{
        username = $Username
        password = $secret
    } | ConvertTo-Json)
    if ($login.mustChangePassword) { throw 'Complete the protected first-password change before checking initialization.' }
    $bearer = @{ Authorization = "Bearer $($login.accessToken)" }
    $profile = Invoke-RestMethod "$api/auth/me" -Headers $bearer
    if ($profile.principalKind -ne 'SUPER_USER') { throw 'The check requires the protected development identity.' }
    $overview = Invoke-RestMethod "$api/system/overview" -Headers $bearer
    if ($overview.runtime.environment -notin @('dev','demo')) { throw 'Development checks refuse production.' }
    $setup = Invoke-RestMethod "$api/system/setup" -Headers $bearer
    $ready = Invoke-RestMethod "$api/system/setup/readiness" -Headers $bearer
    if ($setup.state -ne 'ACTIVE' -or -not $ready.ready) { throw 'Organization initialization is incomplete.' }
    $metadata = Invoke-RestMethod "$api/me/runtime-metadata" -Headers $bearer
    if ($null -eq $metadata.policyRevision) { throw 'Runtime policy metadata is missing.' }
    Write-Output 'Protected login, ACTIVE setup, readiness, policy metadata and deployment overview verified.'
    Write-Output 'Employee temporary credentials were not consumed; each employee still follows the first-login password change.'
} finally {
    $secret = $null
    $Password = $null
    if ($login -and $session) {
        $csrf = Invoke-RestMethod "$api/auth/csrf" -WebSession $session
        Invoke-RestMethod "$api/auth/logout" -WebSession $session -Headers @{ 'X-XSRF-TOKEN' = $csrf.token } -Method Post | Out-Null
    }
    $login = $null
}
