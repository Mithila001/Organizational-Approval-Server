param(
    [switch]$Seed,
    [switch]$Initialize,
    [string[]]$MavenOptions = @(),
    [switch]$Prepare,
    [switch]$FixtureDatabase
)

$ErrorActionPreference = 'Stop'
$server = Split-Path -Parent $PSScriptRoot
$runtime = Join-Path (Split-Path -Parent $server) 'runtime'
if (-not $Prepare -and -not $env:SPRING_DATASOURCE_PASSWORD) {
    throw 'Set SPRING_DATASOURCE_PASSWORD to the private password for the local oas_dev role.'
}
if (($Seed -or $Initialize) -and (-not $env:OAS_DEV_INIT_CONFIG -or -not $env:OAS_DEV_SUPER_USER_USERNAME -or -not $env:OAS_DEV_SUPER_USER_PASSWORD)) {
    throw 'Initialization requires OAS_DEV_INIT_CONFIG and local OAS_DEV_SUPER_USER_USERNAME/PASSWORD. No credentials are supplied by the example file.'
}

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
if (-not (Get-Command $java -ErrorAction SilentlyContinue)) { throw 'Install a Java 25 JDK and set JAVA_HOME to its installation directory.' }
$javaVersion = & $java --version
if ($javaVersion[0] -notmatch '^(?:openjdk|java) 25(?:\.|\s)') { throw 'Set JAVA_HOME to a Java 25 JDK.' }

$privateKey = Join-Path $runtime 'jwt-private.pem'
$publicKey = Join-Path $runtime 'jwt-public.pem'
if ($env:OAS_JWT_PRIVATE_KEY -or $env:OAS_JWT_PUBLIC_KEY) {
    $privateKey = $env:OAS_JWT_PRIVATE_KEY
    $publicKey = $env:OAS_JWT_PUBLIC_KEY
    if (-not ($privateKey -and $publicKey -and (Test-Path -LiteralPath $privateKey -PathType Leaf) -and (Test-Path -LiteralPath $publicKey -PathType Leaf))) {
        throw 'Supply both existing JWT key paths or omit both overrides.'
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
if ($Prepare) {
    New-Item -ItemType Directory -Force -Path $runtime | Out-Null
    return
}

$settings = @{
    SPRING_PROFILES_ACTIVE = 'dev'
    SPRING_DATASOURCE_URL = if ($FixtureDatabase) { 'jdbc:postgresql://127.0.0.1:5433/oas_dev_seed' } else { 'jdbc:postgresql://127.0.0.1:5433/oas_dev' }
    SPRING_DATASOURCE_USERNAME = 'oas_dev'
    SERVER_ADDRESS = '127.0.0.1'
    LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_WEB = 'INFO'
    OAS_SCANNER_ENABLED = if ($env:OAS_SCANNER_ENABLED) { $env:OAS_SCANNER_ENABLED } else { 'false' }
    OAS_JWT_ENABLED = 'true'
    OAS_JWT_ISSUER = 'oas-local'
    OAS_JWT_AUDIENCE = 'oas-local-client'
    OAS_JWT_PRIVATE_KEY = $privateKey
    OAS_JWT_PUBLIC_KEY = $publicKey
    OAS_ALLOWED_ORIGINS = 'http://127.0.0.1:5173'
    OAS_BOOTSTRAP_ENABLED = if ($env:OAS_BOOTSTRAP_ENABLED) { $env:OAS_BOOTSTRAP_ENABLED } else { 'false' }
    OAS_DEV_INIT_ENABLED = "$([bool]($Seed -or $Initialize -or $env:OAS_DEV_INIT_ENABLED -eq 'true'))".ToLowerInvariant()
}
$previous = @{}
Push-Location -LiteralPath $server
try {
    foreach ($name in $settings.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name)
        [Environment]::SetEnvironmentVariable($name, $settings[$name])
    }
    & .\mvnw.cmd @MavenOptions spring-boot:run
    if ($LASTEXITCODE) { throw "Spring Boot exited with status $LASTEXITCODE." }
} finally {
    foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name, $previous[$name]) }
    Pop-Location
}
