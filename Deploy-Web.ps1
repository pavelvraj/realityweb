[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ServerHost,
    [string]$SshUser = 'deploy',
    [ValidateRange(1, 65535)][int]$SshPort = 22,
    [string]$WarPath,
    [string]$TomcatWebapps = '/var/lib/tomcat10/webapps',
    [string]$ContextName = 'realityweb',
    [string]$TomcatService = 'tomcat10',
    [string]$TomcatUser = 'tomcat',
    [switch]$UseSudo,
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build'
)

$ErrorActionPreference = 'Stop'
$deployScript = Join-Path $PSScriptRoot 'scripts\deploy-other.ps1'
$arguments = @{
    ServerHost = $ServerHost
    SshUser = $SshUser
    SshPort = $SshPort
    TomcatWebapps = $TomcatWebapps
    ContextName = $ContextName
    TomcatService = $TomcatService
    TomcatUser = $TomcatUser
    BuildDirectory = $BuildDirectory
}
if ($WarPath) { $arguments.WarPath = $WarPath }
if ($UseSudo) { $arguments.UseSudo = $true }
& $deployScript @arguments
