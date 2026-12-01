. "$PSScriptRoot/common.ps1"
Invoke-OasTask {
    $config = Get-OasConfig
    Push-Location -LiteralPath (Join-Path $script:OasRoot 'client')
    try {
        if (-not (Test-Path -LiteralPath 'node_modules/.bin/vite.cmd')) { throw 'Frontend dependencies are missing. Run .\scripts\setup.ps1.' }
        Write-Host "[Frontend] http://127.0.0.1:$($config.OAS_DEV_FRONTEND_PORT)"
        & npm.cmd run dev
        if ($LASTEXITCODE) { throw 'Vite failed. Review the output above and check the frontend port.' }
    } finally { Pop-Location }
}
