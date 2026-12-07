# Shared helpers for the root Windows development scripts.
$ErrorActionPreference = 'Stop'
$script:OasRoot = Split-Path -Parent $PSScriptRoot
$script:OasEnv = Join-Path $script:OasRoot '.env.dev'

function Invoke-OasTask([scriptblock]$Action) {
    try { & $Action }
    catch {
        Write-Host ''
        Write-Host ("ERROR: " + $_.Exception.Message) -ForegroundColor Red
        Write-Host 'Correct the problem and retry. No automatic recovery reset is performed.' -ForegroundColor Yellow
        exit 1
    }
}

function Read-OasEnv([string]$Path = $script:OasEnv) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw 'Root .env.dev is missing. Run .\scripts\setup.ps1.' }
    $settings = @{}
    $number = 0
    foreach ($line in [IO.File]::ReadAllLines($Path)) {
        $number++
        if ($line -match '^\s*(#.*)?$') { continue }
        if ($line -notmatch '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') { throw "Invalid environment file line $number. Use KEY=value." }
        $key = $Matches[1]
        $value = $Matches[2].Trim()
        if ($value -match "^'([^']*)'\s*(?:#.*)?$" -or $value -match '^"([^"]*)"\s*(?:#.*)?$') { $value = $Matches[1] }
        else { $value = ($value -replace '\s+#.*$', '').Trim() }
        $settings[$key] = $value
    }
    return $settings
}

function Set-OasSetting([string]$Key,[string]$Value) {
    $lines = @([IO.File]::ReadAllLines($script:OasEnv))
    $found = $false
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match "^\s*$Key\s*=") {
            $lines[$i] = "$Key=$Value"
            $found = $true
        }
    }
    if (-not $found) { $lines += "$Key=$Value" }
    [IO.File]::WriteAllLines($script:OasEnv,[string[]]$lines,[Text.UTF8Encoding]::new($false))
}

function Get-OasConfig {
    $config = Read-OasEnv
    if ($config.OAS_PROFILE -cne 'dev' -or $config.OAS_DB_NAME -cne 'oas_dev' -or $config.OAS_DB_USER -cne 'oas_dev') {
        throw 'Development requires OAS_PROFILE=dev, OAS_DB_NAME=oas_dev and OAS_DB_USER=oas_dev in .env.dev. Refusing any other target.'
    }
    foreach ($key in 'POSTGRES_ADMIN_PASSWORD','OAS_DB_PASSWORD','OAS_DB_PORT','OAS_API_PORT','OAS_FRONTEND_PORT','OAS_JWT_ISSUER','OAS_JWT_AUDIENCE') {
        if (-not $config[$key]) { throw "Missing $key in root .env.dev. Run .\scripts\setup.ps1." }
    }
    $ports = @()
    foreach ($key in 'OAS_DB_PORT','OAS_API_PORT','OAS_FRONTEND_PORT') {
        $port = 0
        if (-not [int]::TryParse($config[$key],[ref]$port) -or $port -lt 1 -or $port -gt 65535) {
            throw "$key must be a valid TCP port in root .env.dev."
        }
        $ports += $port
    }
    if (@($ports | Select-Object -Unique).Count -ne 3) { throw 'Database, API and frontend ports must differ.' }
    return $config
}

function Invoke-OasCompose {
    param([hashtable]$Config,[string[]]$Arguments,[string]$InputText)
    $savedProfile = $env:OAS_PROFILE
    $env:OAS_PROFILE = 'dev'
    $savedAdmin = $env:POSTGRES_ADMIN_PASSWORD
    $savedPort = $env:OAS_DB_PORT
    $env:POSTGRES_ADMIN_PASSWORD = $Config.POSTGRES_ADMIN_PASSWORD
    $env:OAS_DB_PORT = $Config.OAS_DB_PORT
    $prefix = @('compose','--project-name','oas','--project-directory',$script:OasRoot,
        '--env-file',$script:OasEnv,'-f',(Join-Path $script:OasRoot 'compose.yaml'))
    try {
        if ($PSBoundParameters.ContainsKey('InputText')) { $InputText | & docker.exe @prefix @Arguments }
        else { & docker.exe @prefix @Arguments }
        if ($LASTEXITCODE -ne 0) { throw 'Local Docker/PostgreSQL command failed. Review the output above and Docker Desktop.' }
    } finally {
        $env:OAS_PROFILE = $savedProfile
        $env:POSTGRES_ADMIN_PASSWORD = $savedAdmin
        $env:OAS_DB_PORT = $savedPort
    }
}

function Start-OasDatabase([hashtable]$Config,[switch]$AllowPull) {
    if (-not (Get-Command docker.exe -ErrorAction SilentlyContinue)) { throw 'Install Docker Desktop with Compose v2.' }
    & docker.exe info --format '{{.ServerVersion}}' 2>$null | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Docker is not running. Start Docker Desktop in Linux containers mode.' }
    Write-Host '[Database] Starting local PostgreSQL...'
    $options = @('up','-d','--wait','--wait-timeout','90')
    if (-not $AllowPull) { $options += @('--pull','never') }
    Invoke-OasCompose -Config $Config -Arguments ($options + @('postgres')) | Out-Host
}

function Invoke-OasSql([hashtable]$Config,[string]$Sql) {
    Invoke-OasCompose -Config $Config -Arguments @('exec','-T','postgres','psql','-X','-At',
        '-v','ON_ERROR_STOP=1','-U','postgres','-d','postgres','-c',$Sql)
}

function Assert-OasRole([hashtable]$Config) {
    $role = [string](Invoke-OasSql $Config "SELECT rolcanlogin AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls) FROM pg_roles WHERE rolname='oas_dev'")
    if ($role -and $role -ne 't') { throw 'The oas_dev role must be an unprivileged login. Review PostgreSQL administration.' }
    return ($role -eq 't')
}

function Assert-OasDatabaseOwner([hashtable]$Config,[string]$Database) {
    if ($Database -notin @('oas_dev','oas_dev_seed')) { throw 'Unexpected development database name.' }
    $owner = [string](Invoke-OasSql $Config "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname='$Database'")
    if ($owner -and $owner -ne 'oas_dev') { throw "$Database is not owned by oas_dev. Refusing to modify it." }
    return [bool]$owner
}

function Set-OasDatabasePassword([hashtable]$Config,[bool]$ExistingRole) {
    $previous = $env:PGPASSWORD
    $env:PGPASSWORD = $Config.OAS_DB_PASSWORD
    try {
        $verb = if ($ExistingRole) { 'ALTER' } else { 'CREATE' }
        $sql = '\getenv app_password PGPASSWORD' + [Environment]::NewLine +
            "$verb ROLE oas_dev LOGIN PASSWORD :'app_password';"
        Invoke-OasCompose -Config $Config -Arguments @('exec','-T','-e','PGPASSWORD','postgres','psql',
            '-X','-q','-v','ON_ERROR_STOP=1','-U','postgres','-d','postgres') -InputText $sql | Out-Host
    } finally { $env:PGPASSWORD = $previous }
}

function Test-OasDatabaseLogin([hashtable]$Config) {
    $previous = $env:PGPASSWORD
    $env:PGPASSWORD = $Config.OAS_DB_PASSWORD
    try {
        Invoke-OasCompose -Config $Config -Arguments @('exec','-T','-e','PGPASSWORD','postgres','psql','-X','-w',
            '-h','127.0.0.1','-U','oas_dev','-d','oas_dev','-c','SELECT current_user, current_database()') | Out-Host
    } catch { throw 'The oas_dev login failed. Check OAS_DB_PASSWORD in root .env.dev and rerun .\scripts\setup.ps1.' }
    finally { $env:PGPASSWORD = $previous }
}

function Prepare-OasJava([hashtable]$Config) {
    $runtime = Join-Path $script:OasRoot 'runtime'
    New-Item -ItemType Directory -Force -Path $runtime | Out-Null
    $java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
    if (-not (Get-Command $java -ErrorAction SilentlyContinue)) { throw 'Install a Java 25 JDK and set JAVA_HOME to its installation directory.' }
    $javaVersion = & $java --version
    if ($javaVersion[0] -notmatch '^(?:openjdk|java) 25(?:\.|\s)') { throw 'Set JAVA_HOME to a Java 25 JDK.' }
    
    $privateKey = Join-Path $runtime 'jwt-private.pem'
    $publicKey = Join-Path $runtime 'jwt-public.pem'
    if ($Config.OAS_JWT_PRIVATE_KEY_FILE -or $Config.OAS_JWT_PUBLIC_KEY_FILE) {
        if (-not ($Config.OAS_JWT_PRIVATE_KEY_FILE -and $Config.OAS_JWT_PUBLIC_KEY_FILE)) {
            throw 'Set both JWT key paths in .env.dev or leave both empty.'
        }
        $privateKey = $Config.OAS_JWT_PRIVATE_KEY_FILE
        $publicKey = $Config.OAS_JWT_PUBLIC_KEY_FILE
        if (-not [IO.Path]::IsPathRooted($privateKey)) { $privateKey = Join-Path $script:OasRoot $privateKey }
        if (-not [IO.Path]::IsPathRooted($publicKey)) { $publicKey = Join-Path $script:OasRoot $publicKey }
        if (-not ((Test-Path -LiteralPath $privateKey -PathType Leaf) -and (Test-Path -LiteralPath $publicKey -PathType Leaf))) {
            throw 'Both configured JWT key files must exist. Check .env.dev.'
        }
    } elseif (-not (Test-Path -LiteralPath $publicKey)) {
        $openssl = (Get-Command openssl.exe -ErrorAction SilentlyContinue).Source
        if (-not $openssl) { $openssl = 'C:\Program Files\Git\usr\bin\openssl.exe' }
        if (-not (Test-Path -LiteralPath $openssl)) { throw 'Install OpenSSL or supply both existing JWT key paths.' }
        New-Item -ItemType Directory -Force -Path $runtime | Out-Null
        if (-not (Test-Path -LiteralPath $privateKey)) {
            & $openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out $privateKey
            if ($LASTEXITCODE) { throw 'JWT private key generation failed.' }
        }
        & $openssl pkey -in $privateKey -pubout -out $publicKey
        if ($LASTEXITCODE) { throw 'JWT public key extraction failed.' }
    }
    if (-not (Test-Path -LiteralPath $privateKey -PathType Leaf)) {
        throw 'JWT public key exists without its private key. Supply the matching pair.'
    }
    
    return @{ Private = $privateKey; Public = $publicKey }
}

function Assert-OasSeedConfig([hashtable]$Config,[string]$Mode) {
    if ($Config.OAS_BOOTSTRAP_USERNAME -notmatch '^[a-z0-9][a-z0-9._-]{0,99}$') { throw 'Set a valid lowercase OAS_BOOTSTRAP_USERNAME in root .env.dev.' }
    if (-not $Config.OAS_BOOTSTRAP_DISPLAY_NAME) { throw 'Set OAS_BOOTSTRAP_DISPLAY_NAME in root .env.dev.' }
    $keys = @('OAS_BOOTSTRAP_PASSWORD')
    if ($Mode -in @('Organization','Configured','Full','Extended')) { $keys += 'OAS_DEV_SEED_PASSWORD' }
    foreach ($key in $keys) {
        if ($Config[$key].Length -lt 12 -or $Config[$key].Length -gt 128) { throw "$key must contain 12 to 128 characters in root .env.dev." }
    }
    if ($Mode -in @('Organization','Configured','Full','Extended')) {
        if ($Config.OAS_BOOTSTRAP_PASSWORD -ceq $Config.OAS_DEV_SEED_PASSWORD) { throw 'The initial and full-seed passwords must differ.' }
        $fixture = Get-Content -Raw -LiteralPath (Join-Path $script:OasRoot 'server/config/dev-organization.seed.json') | ConvertFrom-Json
        if ($fixture.employees.username -contains $Config.OAS_BOOTSTRAP_USERNAME) { throw 'The Super User username conflicts with a seed employee.' }
    }
}

function Assert-OasApiPortAvailable([int]$Port) {
    $listeners = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    if ($listeners | Where-Object { $_.Port -eq $Port -and $_.Address.ToString() -in @('127.0.0.1','0.0.0.0','::') }) {
        $processInfo = ''
        try {
            $connections = @(Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop | Where-Object { $_.LocalAddress -in @('127.0.0.1','0.0.0.0','::') })
            $processInfo = ($connections | ForEach-Object {
                $process = Get-Process -Id $_.OwningProcess -ErrorAction SilentlyContinue
                if ($process) { "PID $($_.OwningProcess) ($($process.ProcessName))" } else { "PID $($_.OwningProcess)" }
            } | Select-Object -Unique) -join ', '
        } catch { }
        if ($processInfo) { $processInfo = " Listener: $processInfo." }
        throw "Backend port $Port is already in use.$processInfo Check whether OAS is already running; stop only the confirmed process, or choose another OAS_API_PORT in .env.dev and restart the frontend."
    }
}

function Start-OasBackend([hashtable]$Config,[hashtable]$Keys,[string]$Mode = 'Normal') {
    Assert-OasApiPortAvailable $Config.OAS_API_PORT
    $settings = @{
        SPRING_PROFILES_ACTIVE = $Config.OAS_PROFILE
        SPRING_DATASOURCE_URL = "jdbc:postgresql://127.0.0.1:$($Config.OAS_DB_PORT)/$($Config.OAS_DB_NAME)"
        SPRING_DATASOURCE_USERNAME = $Config.OAS_DB_USER
        SPRING_DATASOURCE_PASSWORD = $Config.OAS_DB_PASSWORD
        SERVER_ADDRESS = '127.0.0.1'
        SERVER_PORT = $Config.OAS_API_PORT
        OAS_SCANNER_ENABLED = if ($Config.OAS_SCANNER_ENABLED -eq 'true') { 'true' } else { 'false' }
        OAS_SCANNER_HOST = '127.0.0.1'
        OAS_SCANNER_PORT = '3310'
        OAS_MEDIA_ROOT = Join-Path $script:OasRoot 'server/storage/media'
        OAS_LOG_ROOT = Join-Path $script:OasRoot 'server/storage/logs'
        OAS_JWT_ENABLED = 'true'
        OAS_JWT_ISSUER = $Config.OAS_JWT_ISSUER
        OAS_JWT_AUDIENCE = $Config.OAS_JWT_AUDIENCE
        OAS_JWT_PRIVATE_KEY = $Keys.Private
        OAS_JWT_PUBLIC_KEY = $Keys.Public
        OAS_ALLOWED_ORIGINS = if ($Config.OAS_ALLOWED_ORIGINS) { $Config.OAS_ALLOWED_ORIGINS } else { "http://127.0.0.1:$($Config.OAS_FRONTEND_PORT)" }
        OAS_BOOTSTRAP_ENABLED = 'false'
        OAS_BOOTSTRAP_USERNAME = ''
        OAS_BOOTSTRAP_DISPLAY_NAME = ''
        OAS_BOOTSTRAP_PASSWORD = ''
        OAS_DEV_INIT_ENABLED = 'false'
        OAS_DEV_ACTIVITY_MODE = ''
        OAS_DEV_SHARED_FIXTURE_LOGIN = 'false'
        OAS_DEV_INIT_CONFIG = ''
        OAS_DEV_SUPER_USER_USERNAME = ''
        OAS_DEV_SUPER_USER_PASSWORD = ''
        OAS_DEV_SUPER_USER_NEW_PASSWORD = ''
        OAS_DEV_EMPLOYEE_PASSWORD = ''
    }
    if ($Mode -ne 'Normal') {
        $settings.OAS_BOOTSTRAP_ENABLED = 'true'
        $settings.OAS_BOOTSTRAP_USERNAME = $Config.OAS_BOOTSTRAP_USERNAME
        $settings.OAS_BOOTSTRAP_DISPLAY_NAME = $Config.OAS_BOOTSTRAP_DISPLAY_NAME
        $settings.OAS_BOOTSTRAP_PASSWORD = $Config.OAS_BOOTSTRAP_PASSWORD
    }
    if ($Mode -in @('Organization','Configured','Full','Extended')) {
        $settings.OAS_DEV_INIT_ENABLED = 'true'
        $settings.OAS_DEV_ACTIVITY_MODE = $Mode
        $settings.OAS_DEV_SHARED_FIXTURE_LOGIN = 'true'
        $settings.OAS_DEV_INIT_CONFIG = Join-Path $script:OasRoot 'server/config/dev-organization.seed.json'
        $settings.OAS_DEV_SUPER_USER_USERNAME = $Config.OAS_BOOTSTRAP_USERNAME
        $settings.OAS_DEV_SUPER_USER_PASSWORD = $Config.OAS_BOOTSTRAP_PASSWORD
        $settings.OAS_DEV_SUPER_USER_NEW_PASSWORD = $Config.OAS_DEV_SEED_PASSWORD
        $settings.OAS_DEV_EMPLOYEE_PASSWORD = $Config.OAS_DEV_SEED_PASSWORD
    }
    $previous = @{}
    Push-Location -LiteralPath (Join-Path $script:OasRoot 'server')
    try {
        foreach ($name in $settings.Keys) {
            $previous[$name] = [Environment]::GetEnvironmentVariable($name,'Process')
            [Environment]::SetEnvironmentVariable($name,$settings[$name],'Process')
        }
        Write-Host "[Backend] $Mode | oas_dev | http://127.0.0.1:$($Config.OAS_API_PORT)"
        & .\mvnw.cmd clean spring-boot:run
        if ($LASTEXITCODE) { throw 'Spring Boot exited unsuccessfully. Review the output above and server/storage/logs/server.log.' }
    } finally {
        foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name,$previous[$name],'Process') }
        Pop-Location
    }
}
