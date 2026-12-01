. "$PSScriptRoot/common.ps1"
Invoke-OasTask {
    $config = Get-OasConfig
    $keys = Prepare-OasJava $config
    Start-OasDatabase $config
    if (-not (Assert-OasRole $config) -or -not (Assert-OasDatabaseOwner $config 'oas_dev')) {
        throw 'Local database is not prepared. Run .\scripts\setup.ps1.'
    }
    Test-OasDatabaseLogin $config
    Start-OasBackend $config $keys
}
