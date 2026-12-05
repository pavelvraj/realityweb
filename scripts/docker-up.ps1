[CmdletBinding()]
param(
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build',
    [string]$HttpBind = '127.0.0.1',
    [int]$HttpPort = 8080,
    [switch]$SecureCookies
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Build.Common.ps1')
$buildRoot = Assert-RealityWebBuildRoot -Path $BuildDirectory
if ($HttpBind -notmatch '^(127\.0\.0\.1|0\.0\.0\.0|[A-Za-z0-9.-]+)$') { throw 'HttpBind must be a valid host address.' }
if ($HttpPort -lt 1 -or $HttpPort -gt 65535) { throw 'HttpPort must be between 1 and 65535.' }

$secrets = & (Join-Path $PSScriptRoot 'docker-init.ps1') -BuildDirectory $buildRoot
if (-not $secrets.KeyFile -or -not $secrets.PostgreSqlPasswordFile) { throw 'Docker secrets were not initialized.' }
$latestInfo = Join-Path $buildRoot 'artifacts\latest-build.json'
if (-not (Test-Path -LiteralPath $latestInfo)) {
    & (Join-Path $PSScriptRoot 'build.ps1') -BuildDirectory $buildRoot
    if ($LASTEXITCODE -ne 0) { throw 'WAR build failed.' }
}
& (Join-Path $PSScriptRoot 'docker-build.ps1') -BuildDirectory $buildRoot
if ($LASTEXITCODE -ne 0) { throw 'Docker image build failed.' }
$build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json

$previous = @{
    Version = $env:REALITYWEB_VERSION
    KeyFile = $env:REALITYWEB_KEY_FILE
    DatabasePasswordFile = $env:REALITYWEB_POSTGRES_PASSWORD_FILE
    HttpBind = $env:REALITYWEB_HTTP_BIND
    HttpPort = $env:REALITYWEB_HTTP_PORT
    CookieSecure = $env:REALITYWEB_COOKIE_SECURE
}
try {
    $env:REALITYWEB_VERSION = $build.version
    $env:REALITYWEB_KEY_FILE = $secrets.KeyFile
    $env:REALITYWEB_POSTGRES_PASSWORD_FILE = $secrets.PostgreSqlPasswordFile
    $env:REALITYWEB_HTTP_BIND = $HttpBind
    $env:REALITYWEB_HTTP_PORT = [string]$HttpPort
    $env:REALITYWEB_COOKIE_SECURE = if ($SecureCookies) { 'true' } else { 'false' }
    & docker compose --project-name realityweb -f (Join-Path $PSScriptRoot '..\compose.yaml') up -d --wait --wait-timeout 180
    if ($LASTEXITCODE -ne 0) { throw 'Docker Compose could not start a healthy RealityWeb stack.' }
    Write-Host "RealityWeb is available at http://localhost:$HttpPort/realityweb/"
    Write-Host 'PostgreSQL is available to the first-run wizard as db:5432 (database/user: realityweb).'
}
finally {
    $env:REALITYWEB_VERSION = $previous.Version
    $env:REALITYWEB_KEY_FILE = $previous.KeyFile
    $env:REALITYWEB_POSTGRES_PASSWORD_FILE = $previous.DatabasePasswordFile
    $env:REALITYWEB_HTTP_BIND = $previous.HttpBind
    $env:REALITYWEB_HTTP_PORT = $previous.HttpPort
    $env:REALITYWEB_COOKIE_SECURE = $previous.CookieSecure
}
