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
if ($ServerHost -notmatch '^[A-Za-z0-9.-]+$') { throw 'ServerHost is invalid.' }
if ($SshUser -notmatch '^[A-Za-z0-9._-]+$') { throw 'SshUser is invalid.' }
if ($SshPort -lt 1 -or $SshPort -gt 65535) { throw 'SshPort must be between 1 and 65535.' }
if ($TomcatWebapps -notmatch '^/[A-Za-z0-9_./-]+$') { throw 'TomcatWebapps must be an absolute Linux path.' }
if ($ContextName -notmatch '^[A-Za-z0-9_-]+$') { throw 'ContextName may contain letters, numbers, underscores, and hyphens.' }
if ($TomcatService -notmatch '^[A-Za-z0-9_.@-]+$' -or $TomcatUser -notmatch '^[A-Za-z0-9_-]+$') { throw 'Tomcat service or user is invalid.' }

if (-not $WarPath) {
    $latestInfo = Join-Path ([System.IO.Path]::GetFullPath($BuildDirectory)) 'artifacts\latest-build.json'
    if (-not (Test-Path -LiteralPath $latestInfo)) {
        throw "No built WAR was found. Run scripts/build.ps1 first, or pass -WarPath explicitly."
    }
    $build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json
    $sourceRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
    $sourceVersion = (Get-Content -Raw -LiteralPath (Join-Path $sourceRoot 'VERSION')).Trim()
    $package = Get-Content -Raw -LiteralPath (Join-Path $sourceRoot 'frontend\package.json') | ConvertFrom-Json
    $buildMatchesSource = $sourceVersion -eq $package.version -and $sourceVersion -eq $build.version
    if ($build.sourceVersion) { $buildMatchesSource = $buildMatchesSource -and $sourceVersion -eq $build.sourceVersion }
    if (-not $buildMatchesSource) {
        throw 'The available WAR does not match the current source version. Run scripts/build.ps1 first.'
    }
    $WarPath = $build.artifact
}
$WarPath = [System.IO.Path]::GetFullPath($WarPath)
if (-not (Test-Path -LiteralPath $WarPath -PathType Leaf)) { throw "WAR not found: $WarPath" }
$sourceRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$sourceVersion = (Get-Content -Raw -LiteralPath (Join-Path $sourceRoot 'VERSION')).Trim()
$package = Get-Content -Raw -LiteralPath (Join-Path $sourceRoot 'frontend\package.json') | ConvertFrom-Json
if ($sourceVersion -ne $package.version) { throw 'VERSION and frontend/package.json must match before deployment.' }
$warVersion = [regex]::Match([System.IO.Path]::GetFileName($WarPath), '^realityweb-(\d+\.\d+\.\d+)\.war$')
if (-not $warVersion.Success -or $warVersion.Groups[1].Value -ne $sourceVersion) {
    throw "WAR must be named realityweb-$sourceVersion.war to match the current source version."
}
if ($build -and $build.sha256) {
    $actualHash = (Get-FileHash -LiteralPath $WarPath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualHash -ne ([string]$build.sha256).ToLowerInvariant()) { throw 'The WAR checksum differs from latest-build.json.' }
}

$remoteWar = '/tmp/realityweb-' + [Guid]::NewGuid().ToString('N') + '.war'
& scp.exe -P $SshPort -o ConnectTimeout=20 -- $WarPath ($SshUser + '@' + $ServerHost + ':' + $remoteWar)
if ($LASTEXITCODE -ne 0) { throw 'SCP of WAR failed.' }

$scriptContent = [System.IO.File]::ReadAllText((Join-Path $PSScriptRoot 'remote\install-war.sh')).Replace("`r`n", "`n").Replace("`r", "`n")
$scriptBase64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($scriptContent))
function ConvertTo-BashSingleQuotedArgument([string]$Value) {
    return "'" + $Value.Replace("'", "'\''") + "'"
}
$remoteShell = if ($UseSudo) { 'sudo bash' } else { 'bash' }
$remoteArguments = @($remoteWar, $TomcatWebapps, $ContextName, $TomcatService, $TomcatUser) |
    ForEach-Object { ConvertTo-BashSingleQuotedArgument $_ }
$remoteCommand = "printf '%s' '$scriptBase64' | base64 --decode | $remoteShell -s -- $($remoteArguments -join ' ')"
& ssh.exe -p $SshPort -o ConnectTimeout=20 -- ($SshUser + '@' + $ServerHost) $remoteCommand
if ($LASTEXITCODE -ne 0) { throw 'Target server deployment failed.' }
