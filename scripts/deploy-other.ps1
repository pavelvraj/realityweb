[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ServerHost,
    [string]$SshUser = 'deploy',
    [string]$WarPath,
    [string]$TomcatWebapps = '/var/lib/tomcat10/webapps',
    [string]$ContextName = 'realityweb',
    [string]$TomcatService = 'tomcat10',
    [string]$TomcatUser = 'tomcat',
    [switch]$UseSudo,
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build'
)

$ErrorActionPreference = 'Stop'
if ($ServerHost -notmatch '^[A-Za-z0-9.-]+$') { throw 'ServerHost is invalid.' }
if ($SshUser -notmatch '^[A-Za-z0-9._-]+$') { throw 'SshUser is invalid.' }
if ($TomcatWebapps -notmatch '^/[A-Za-z0-9_./-]+$') { throw 'TomcatWebapps must be an absolute Linux path.' }
if ($ContextName -notmatch '^[A-Za-z0-9_-]+$') { throw 'ContextName may contain letters, numbers, underscores, and hyphens.' }
if ($TomcatService -notmatch '^[A-Za-z0-9_.@-]+$' -or $TomcatUser -notmatch '^[A-Za-z0-9_-]+$') { throw 'Tomcat service or user is invalid.' }

if (-not $WarPath) {
    $latestInfo = Join-Path ([System.IO.Path]::GetFullPath($BuildDirectory)) 'artifacts\latest-build.json'
    if (-not (Test-Path -LiteralPath $latestInfo)) {
        & (Join-Path $PSScriptRoot 'build.ps1') -BuildDirectory $BuildDirectory
    }
    $build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json
    $WarPath = $build.artifact
}
if (-not (Test-Path -LiteralPath $WarPath)) { throw "WAR not found: $WarPath" }

$remoteWar = '/tmp/realityweb-' + [Guid]::NewGuid().ToString('N') + '.war'
$remoteScript = '/tmp/realityweb-install-' + [Guid]::NewGuid().ToString('N') + '.sh'
& scp.exe $WarPath ($SshUser + '@' + $ServerHost + ':' + $remoteWar)
if ($LASTEXITCODE -ne 0) { throw 'SCP of WAR failed.' }
& scp.exe (Join-Path $PSScriptRoot 'remote\install-war.sh') ($SshUser + '@' + $ServerHost + ':' + $remoteScript)
if ($LASTEXITCODE -ne 0) { throw 'SCP of deployment script failed.' }

$prefix = if ($UseSudo) { 'sudo ' } else { '' }
$remoteCommand = $prefix + "bash $remoteScript $remoteWar $TomcatWebapps $ContextName $TomcatService $TomcatUser"
& ssh.exe ($SshUser + '@' + $ServerHost) $remoteCommand
if ($LASTEXITCODE -ne 0) { throw 'Target server deployment failed.' }
