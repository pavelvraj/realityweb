[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$RootDomain,
    [Parameter(Mandatory)][string]$LetsEncryptEmail,
    [string]$ServerHost = '5.189.187.252',
    [string]$SshUser = 'root',
    [ValidateRange(1, 65535)][int]$SshPort = 22,
    [string]$WarPath,
    [string]$TomcatWebapps = '/var/lib/tomcat10/webapps',
    [string]$TomcatService = 'tomcat10',
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build'
)

$ErrorActionPreference = 'Stop'
if ($RootDomain -notmatch '^(?=.{4,253}$)([a-z0-9-]+\.)+[a-z]{2,}$') { throw 'RootDomain must be a DNS name such as example.cz.' }
if ($LetsEncryptEmail -notmatch '^[^\s@]+@[^\s@]+\.[^\s@]+$') { throw "Enter a valid Let's Encrypt contact email." }
if ($ServerHost -notmatch '^[A-Za-z0-9.-]+$') { throw 'ServerHost is invalid.' }
if ($SshUser -notmatch '^[A-Za-z0-9._-]+$') { throw 'SshUser is invalid.' }
if ($TomcatWebapps -notmatch '^/[A-Za-z0-9_./-]+$') { throw 'TomcatWebapps must be an absolute Linux path.' }
if ($TomcatService -notmatch '^[A-Za-z0-9_.@-]+$') { throw 'TomcatService is invalid.' }

$domain = 'realityweb.' + $RootDomain.ToLowerInvariant()
$resolved = Resolve-DnsName -Name $domain -Type A -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress } | Select-Object -ExpandProperty IPAddress -Unique
if (-not $resolved -or $resolved -notcontains $ServerHost) {
    throw "$domain must have an A record pointing to $ServerHost before deployment and certificate issuance."
}

if (-not $WarPath) {
    $buildRoot = [System.IO.Path]::GetFullPath($BuildDirectory)
    $latestInfo = Join-Path $buildRoot 'artifacts\latest-build.json'
    if (-not (Test-Path -LiteralPath $latestInfo)) {
        & (Join-Path $PSScriptRoot 'build.ps1') -BuildDirectory $buildRoot
    }
    $build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json
    $WarPath = $build.artifact
}
if (-not (Test-Path -LiteralPath $WarPath)) { throw "WAR not found: $WarPath" }

$scriptFile = Join-Path $PSScriptRoot 'remote\deploy-omd.sh'
$remoteWar = '/tmp/realityweb-' + [Guid]::NewGuid().ToString('N') + '.war'
$remoteScript = '/tmp/realityweb-deploy-' + [Guid]::NewGuid().ToString('N') + '.sh'
$destination = $SshUser + '@' + $ServerHost + ':' + $remoteWar
& scp.exe -P $SshPort $WarPath $destination
if ($LASTEXITCODE -ne 0) { throw 'SCP of WAR failed.' }
& scp.exe -P $SshPort $scriptFile ($SshUser + '@' + $ServerHost + ':' + $remoteScript)
if ($LASTEXITCODE -ne 0) { throw 'SCP of deployment script failed.' }
$remoteShell = if ($SshUser -eq 'root') { 'bash' } else { 'sudo bash' }
$remoteCommand = "$remoteShell $remoteScript $domain $remoteWar $LetsEncryptEmail $TomcatWebapps $TomcatService"
& ssh.exe -p $SshPort ($SshUser + '@' + $ServerHost) $remoteCommand
if ($LASTEXITCODE -ne 0) { throw 'OMD server deployment failed.' }
