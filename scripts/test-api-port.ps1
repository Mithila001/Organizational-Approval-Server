$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/common.ps1"

$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$listener.Start()
try {
    $port = $listener.LocalEndpoint.Port
    $message = ''
    try { Assert-OasApiPortAvailable $port } catch { $message = $_.Exception.Message }
    if ($message -notlike "*Backend port $port is already in use.*") { throw "Expected a port conflict, got: $message" }
} finally {
    $listener.Stop()
}
Assert-OasApiPortAvailable $port
Write-Host 'API port check passed.'
