param([ValidateSet('Full')][string]$Seed,[switch]$Reset)
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root '.env.demo'
$files = @('-f',(Join-Path $root 'compose.yaml'),'-f',(Join-Path $root 'compose.deploy.yaml'),'-f',(Join-Path $root 'compose.demo.yaml'))
if ($Reset -and $Seed -ne 'Full') { throw '-Reset requires -Seed Full.' }
if (-not (Test-Path $envFile)) {
  Copy-Item (Join-Path $root '.env.example') $envFile
  $defaults = @{ OAS_PROFILE='demo'; OAS_DB_NAME='oas_demo'; OAS_DB_USER='oas_demo'; OAS_DB_PORT='5434'; OAS_API_PORT='8081'; OAS_FRONTEND_PORT='5174'; OAS_JWT_ISSUER='oas-demo'; OAS_JWT_AUDIENCE='oas-demo-client'; OAS_JWT_PRIVATE_KEY_FILE='runtime/demo-jwt-private.pem'; OAS_JWT_PUBLIC_KEY_FILE='runtime/demo-jwt-public.pem'; OAS_ALLOWED_ORIGINS='http://127.0.0.1:5174'; OAS_DEMO_LOCAL_HTTP='true'; OAS_DEMO_SEED_PASSWORD='CaeDemo2026A' }
  $lines = [Collections.Generic.List[string]]::new(); $lines.AddRange([IO.File]::ReadAllLines($envFile))
  foreach ($key in $defaults.Keys) { $lines.Add("$key=$($defaults[$key])") }
  [IO.File]::WriteAllLines($envFile,$lines,[Text.UTF8Encoding]::new($false))
}
$cfg = @{}; foreach ($line in [IO.File]::ReadAllLines($envFile)) { if ($line -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') { $cfg[$Matches[1]]=$Matches[2] } }
if ($cfg.OAS_PROFILE -cne 'demo' -or $cfg.OAS_DB_NAME -cne 'oas_demo' -or $cfg.OAS_DB_USER -cne 'oas_demo') { throw 'Demo requires OAS_PROFILE, OAS_DB_NAME and OAS_DB_USER set to demo/oas_demo.' }
foreach ($key in 'POSTGRES_ADMIN_PASSWORD','OAS_DB_PASSWORD','OAS_BOOTSTRAP_PASSWORD') { if (-not $cfg[$key]) { $cfg[$key]=[guid]::NewGuid().ToString('N') } }
if (-not $cfg.OAS_DEMO_SEED_PASSWORD) { $cfg.OAS_DEMO_SEED_PASSWORD='CaeDemo2026A' }
foreach ($key in @('OAS_DB_PORT','OAS_API_PORT','OAS_FRONTEND_PORT')) { $port=0; if (-not [int]::TryParse($cfg[$key],[ref]$port) -or $port -lt 1 -or $port -gt 65535) { throw "$key must be a valid port." } }
if ($cfg.OAS_DB_PASSWORD -notmatch '^[A-Za-z0-9]+$' -or $cfg.POSTGRES_ADMIN_PASSWORD -notmatch '^[A-Za-z0-9]+$') { throw 'Database passwords must be alphanumeric for safe SQL provisioning.' }
if ($cfg.OAS_BOOTSTRAP_PASSWORD -ceq $cfg.OAS_DEMO_SEED_PASSWORD) { throw 'Bootstrap and fixture passwords must differ.' }
$lines = [Collections.Generic.List[string]]::new(); $lines.AddRange([IO.File]::ReadAllLines($envFile))
foreach ($key in $cfg.Keys) {
  $found = $false
  for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i] -match "^\s*$key=") { $lines[$i] = "$key=$($cfg[$key])"; $found = $true } }
  if (-not $found) { $lines.Add("$key=$($cfg[$key])") }
}
[IO.File]::WriteAllLines($envFile,$lines,[Text.UTF8Encoding]::new($false))
$runtime=Join-Path $root 'runtime'; New-Item -ItemType Directory -Force $runtime | Out-Null
$privateKey = if ([IO.Path]::IsPathRooted($cfg.OAS_JWT_PRIVATE_KEY_FILE)) { $cfg.OAS_JWT_PRIVATE_KEY_FILE } else { Join-Path $root $cfg.OAS_JWT_PRIVATE_KEY_FILE }
$publicKey = if ([IO.Path]::IsPathRooted($cfg.OAS_JWT_PUBLIC_KEY_FILE)) { $cfg.OAS_JWT_PUBLIC_KEY_FILE } else { Join-Path $root $cfg.OAS_JWT_PUBLIC_KEY_FILE }
$openssl=(Get-Command openssl.exe -ErrorAction SilentlyContinue).Source; if (-not $openssl) { $openssl='C:\Program Files\Git\usr\bin\openssl.exe' }
if (-not (Test-Path $privateKey)) { & $openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out $privateKey; if ($LASTEXITCODE) { throw 'OpenSSL key generation failed.' }; & $openssl pkey -in $privateKey -pubout -out $publicKey; if ($LASTEXITCODE) { throw 'OpenSSL public key extraction failed.' } }
Push-Location $root
try {
  & docker compose -p oas-demo --env-file $envFile @files --profile demo config --quiet; if ($LASTEXITCODE) { throw 'Demo Compose configuration invalid.' }
  & docker compose -p oas-demo --env-file $envFile @files --profile demo up -d --wait postgres; if ($LASTEXITCODE) { throw 'Demo PostgreSQL failed.' }
  $dbReady = & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -At -U postgres -d postgres -c 'SELECT 1' 2>$null
  if ($LASTEXITCODE -ne 0) { throw 'The existing demo PostgreSQL volume does not accept the configured admin credential. Preserve it and investigate .env.demo.' }
  $roleExists = & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -At -U postgres -d postgres -c "SELECT 1 FROM pg_roles WHERE rolname='oas_demo'"
  if ([string]$roleExists -eq '1') {
    $roleSafe = & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -At -U postgres -d postgres -c "SELECT rolcanlogin AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls) FROM pg_roles WHERE rolname='oas_demo'"
    if ($roleSafe.Trim() -ne 't') { throw 'oas_demo must be a least-privilege login role.' }
  } else { & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres -c "CREATE ROLE oas_demo LOGIN PASSWORD '$($cfg.OAS_DB_PASSWORD)'"; if ($LASTEXITCODE) { throw 'Could not create the demo login role.' } }
  $owner = & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -At -U postgres -d postgres -c "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname='oas_demo'"
  $databaseExisted = -not [string]::IsNullOrWhiteSpace([string]$owner)
  if ($databaseExisted -and $owner.Trim() -ne 'oas_demo') { throw 'oas_demo exists with an unexpected owner. Refusing database changes.' }
  if (-not $owner) { & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres -c 'CREATE DATABASE oas_demo OWNER oas_demo'; if ($LASTEXITCODE) { throw 'Could not create oas_demo.' } }
  $env:PGPASSWORD=$cfg.OAS_DB_PASSWORD
  & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T -e PGPASSWORD postgres psql -X -w -h 127.0.0.1 -U oas_demo -d oas_demo -c 'SELECT current_database(), current_user' | Out-Null
  if ($LASTEXITCODE) { throw 'The oas_demo login does not authenticate with OAS_DB_PASSWORD. Check the isolated demo configuration.' }
  Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
  if ($Seed -eq 'Full') {
    if ($Reset) {
      $savedErrorPreference = $ErrorActionPreference
      $ErrorActionPreference = 'Continue'
      & docker compose -p oas-demo --env-file $envFile @files --profile demo stop server frontend 2>&1 | Out-Host
      $stopExit = $LASTEXITCODE
      $ErrorActionPreference = $savedErrorPreference
      if ($stopExit) { throw 'Could not stop the owned demo server and frontend.' }
      $connections = & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -At -U postgres -d postgres -c "SELECT count(*) FROM pg_stat_activity WHERE datname='oas_demo' AND pid<>pg_backend_pid()"
      if ($LASTEXITCODE -or $connections.Trim() -ne '0') { throw 'oas_demo has remaining connections. Stop owned clients and retry. No sessions were terminated.' }
      if ($databaseExisted -and $owner.Trim() -ne 'oas_demo') { throw 'Database ownership verification failed.' }
      Write-Host 'This will replace only the isolated oas_demo database.' -ForegroundColor Yellow
      if ($databaseExisted) { & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres -c 'DROP DATABASE oas_demo' -c 'CREATE DATABASE oas_demo OWNER oas_demo'; if ($LASTEXITCODE) { throw 'Demo database reset failed.' } }
    } elseif ($databaseExisted) { throw 'oas_demo already exists. Use ordinary startup to preserve it or explicit -Seed Full -Reset to replace it.' }
    $env:OAS_BOOTSTRAP_ENABLED='true'; $env:OAS_BOOTSTRAP_USERNAME=$cfg.OAS_BOOTSTRAP_USERNAME; $env:OAS_BOOTSTRAP_DISPLAY_NAME=$cfg.OAS_BOOTSTRAP_DISPLAY_NAME; $env:OAS_BOOTSTRAP_PASSWORD=$cfg.OAS_BOOTSTRAP_PASSWORD; $env:OAS_DEV_INIT_ENABLED='true'; $env:OAS_DEV_ACTIVITY_MODE='Full'; $env:OAS_DEV_SHARED_FIXTURE_LOGIN='true'; $env:OAS_DEMO_SEED_ONLY='true'; $env:OAS_DEV_INIT_CONFIG='/fixtures/dev-organization.seed.json'; $env:OAS_DEV_SUPER_USER_USERNAME=$cfg.OAS_BOOTSTRAP_USERNAME; $env:OAS_DEV_SUPER_USER_PASSWORD=$cfg.OAS_BOOTSTRAP_PASSWORD; $env:OAS_DEV_SUPER_USER_NEW_PASSWORD=$cfg.OAS_DEMO_SEED_PASSWORD; $env:OAS_DEV_EMPLOYEE_PASSWORD=$cfg.OAS_DEMO_SEED_PASSWORD
    & docker compose -p oas-demo --env-file $envFile @files --profile demo run --rm -T -e OAS_BOOTSTRAP_ENABLED -e OAS_BOOTSTRAP_USERNAME -e OAS_BOOTSTRAP_DISPLAY_NAME -e OAS_BOOTSTRAP_PASSWORD -e OAS_DEV_INIT_ENABLED -e OAS_DEV_ACTIVITY_MODE -e OAS_DEV_SHARED_FIXTURE_LOGIN -e OAS_DEMO_SEED_ONLY -e OAS_DEV_INIT_CONFIG -e OAS_DEV_SUPER_USER_USERNAME -e OAS_DEV_SUPER_USER_PASSWORD -e OAS_DEV_SUPER_USER_NEW_PASSWORD -e OAS_DEV_EMPLOYEE_PASSWORD -v "${root}/server/config:/fixtures:ro" server; if ($LASTEXITCODE) { throw 'Full initialization failed; inspect owned demo logs before retry.' }
    foreach ($key in 'OAS_BOOTSTRAP_ENABLED','OAS_BOOTSTRAP_USERNAME','OAS_BOOTSTRAP_DISPLAY_NAME','OAS_BOOTSTRAP_PASSWORD','OAS_DEV_INIT_ENABLED','OAS_DEV_ACTIVITY_MODE','OAS_DEV_SHARED_FIXTURE_LOGIN','OAS_DEMO_SEED_ONLY','OAS_DEV_INIT_CONFIG','OAS_DEV_SUPER_USER_USERNAME','OAS_DEV_SUPER_USER_PASSWORD','OAS_DEV_SUPER_USER_NEW_PASSWORD','OAS_DEV_EMPLOYEE_PASSWORD') { Remove-Item "Env:$key" -ErrorAction SilentlyContinue }
  }
  $stage = & docker compose -p oas-demo --env-file $envFile @files --profile demo exec -T postgres psql -X -At -U postgres -d oas_demo -c "SELECT fixture_stage FROM development_initializations WHERE id=1" 2>$null
  if ($LASTEXITCODE -ne 0 -or $stage.Trim() -ne '3') { throw 'Demo database is not fully initialized. Use -Seed Full on an empty database or investigate the failed initialization.' }
  & docker compose -p oas-demo --env-file $envFile @files --profile demo up -d --build --wait server frontend; if ($LASTEXITCODE) { throw 'Demo services failed readiness.' }
  Write-Host "Demo ready at http://127.0.0.1:$($cfg.OAS_FRONTEND_PORT)"
} finally { Pop-Location }
