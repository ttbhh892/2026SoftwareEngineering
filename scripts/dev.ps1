param(
    [ValidateSet('core', 'messaging', 'apps', 'full')]
    [string]$Profile = 'core'
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $repoRoot '.env'
$envExample = Join-Path $repoRoot '.env.example'
$composeFile = Join-Path $repoRoot 'deploy\compose.yaml'

if (-not (Test-Path $envFile)) {
    Copy-Item -LiteralPath $envExample -Destination $envFile
    Write-Host 'Created .env from .env.example. Replace all change-me values before shared deployment.'
}

$arguments = @('compose', '--env-file', $envFile, '-f', $composeFile)
if ($Profile -ne 'core') {
    $arguments += @('--profile', $Profile)
}
$arguments += @('up', '-d')

& docker @arguments
if ($LASTEXITCODE -ne 0) {
    throw "docker compose failed with exit code $LASTEXITCODE"
}
