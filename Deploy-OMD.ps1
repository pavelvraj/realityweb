[CmdletBinding()]
param(
    [string]$RootDomain = 'ohmydoc.eu',
    [string]$LetsEncryptEmail = 'info@ohmydoc.eu',
    [string]$ServerHost = '5.189.187.252',
    [string]$SshUser = 'root',
    [ValidateRange(1, 65535)][int]$SshPort = 22,
    [string]$TomcatWebapps = '/var/lib/tomcat10/webapps',
    [string]$TomcatService = 'tomcat10',
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build'
)

$ErrorActionPreference = 'Stop'
$buildRoot = [System.IO.Path]::GetFullPath($BuildDirectory)
$buildScript = Join-Path $PSScriptRoot 'scripts\build.ps1'
$latestInfo = Join-Path $buildRoot 'artifacts\latest-build.json'

Write-Host 'Building the current RealityWeb WAR outside OneDrive...' -ForegroundColor Cyan
& $buildScript -BuildDirectory $buildRoot
if ($LASTEXITCODE -ne 0) { throw 'RealityWeb build failed; deployment was not started.' }
if (-not (Test-Path -LiteralPath $latestInfo)) { throw "Build metadata is missing: $latestInfo" }

$build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json
$warPath = [System.IO.Path]::GetFullPath([string]$build.artifact)
$artifactRoot = [System.IO.Path]::GetFullPath((Join-Path $buildRoot 'artifacts'))
if (-not $warPath.StartsWith($artifactRoot + [System.IO.Path]::DirectorySeparatorChar, [System.StringComparison]::OrdinalIgnoreCase)) {
    throw 'The WAR artifact path is outside the RealityWeb Temp artifact directory.'
}
if (-not (Test-Path -LiteralPath $warPath)) { throw "WAR artifact is missing: $warPath" }

$deployScript = Join-Path $PSScriptRoot 'scripts\deploy-omd.ps1'
& $deployScript `
    -RootDomain $RootDomain `
    -LetsEncryptEmail $LetsEncryptEmail `
    -ServerHost $ServerHost `
    -SshUser $SshUser `
    -SshPort $SshPort `
    -WarPath $warPath `
    -TomcatWebapps $TomcatWebapps `
    -TomcatService $TomcatService `
    -BuildDirectory $buildRoot
if ($LASTEXITCODE -ne 0) { throw 'RealityWeb deployment failed.' }
