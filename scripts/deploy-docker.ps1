[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ServerHost,
    [string]$SshUser = 'deploy',
    [string]$RemoteDirectory = '/opt/realityweb',
    [string]$HttpBind = '127.0.0.1',
    [int]$HttpPort = 8080,
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Build.Common.ps1')
$buildRoot = Assert-RealityWebBuildRoot -Path $BuildDirectory
if ($ServerHost -notmatch '^[A-Za-z0-9.-]+$') { throw 'ServerHost is invalid.' }
if ($SshUser -notmatch '^[A-Za-z0-9._-]+$') { throw 'SshUser is invalid.' }
if ($RemoteDirectory -notmatch '^/[A-Za-z0-9_/-]+$' -or $RemoteDirectory -match '(^|/)\.\.?(/|$)') {
    throw 'RemoteDirectory must be a normalized absolute Linux path.'
}
if ($HttpBind -notmatch '^(127\.0\.0\.1|0\.0\.0\.0|[A-Za-z0-9.-]+)$') { throw 'HttpBind is invalid.' }
if ($HttpPort -lt 1 -or $HttpPort -gt 65535) { throw 'HttpPort must be between 1 and 65535.' }

$latestInfo = Join-Path $buildRoot 'artifacts\latest-build.json'
if (-not (Test-Path -LiteralPath $latestInfo)) {
    & (Join-Path $PSScriptRoot 'build.ps1') -BuildDirectory $buildRoot
}
$build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json
& (Join-Path $PSScriptRoot 'docker-init.ps1') -BuildDirectory $buildRoot | Out-Null
& (Join-Path $PSScriptRoot 'docker-build.ps1') -BuildDirectory $buildRoot
if ($LASTEXITCODE -ne 0) { throw 'Docker image build failed.' }

$image = 'realityweb:' + $build.version
$imageArchive = Join-Path $buildRoot ('artifacts\realityweb-' + $build.version + '-docker.tar')
& docker save --output $imageArchive $image
if ($LASTEXITCODE -ne 0) { throw "Could not export Docker image $image." }

$target = $SshUser + '@' + $ServerHost
$remoteHome = (& ssh.exe $target 'printf %s "$HOME"').Trim()
if ($LASTEXITCODE -ne 0 -or $remoteHome -notmatch '^/[A-Za-z0-9._/-]+$' -or $remoteHome -match '(^|/)\.\.?(/|$)') {
    throw 'Could not resolve a safe remote home directory.'
}
$uploadDirectory = $remoteHome.TrimEnd('/') + '/.realityweb-upload-' + [Guid]::NewGuid().ToString('N')
& ssh.exe $target ("mkdir -m 700 " + $uploadDirectory)
if ($LASTEXITCODE -ne 0) { throw 'Could not create a private upload directory on the Docker host.' }

$remoteFiles = @(
    [PSCustomObject]@{ Source = $imageArchive; Name = 'image.tar' }
    [PSCustomObject]@{ Source = (Join-Path $PSScriptRoot '..\compose.yaml'); Name = 'compose.yaml' }
    [PSCustomObject]@{ Source = (Join-Path $buildRoot 'secrets\docker\postgres.password'); Name = 'postgres.password' }
    [PSCustomObject]@{ Source = (Join-Path $buildRoot 'secrets\docker\realityweb.key'); Name = 'realityweb.key' }
    [PSCustomObject]@{ Source = (Join-Path $PSScriptRoot 'remote\deploy-docker.sh'); Name = 'deploy-docker.sh' }
)
$uploadCreated = $true
try {
    foreach ($file in $remoteFiles) {
        $destinationPath = $uploadDirectory + '/' + $file.Name
        & scp.exe $file.Source ($target + ':' + $destinationPath)
        if ($LASTEXITCODE -ne 0) { throw "Could not copy deployment input $($file.Name)." }
    }

    $remoteCommand = "sudo bash $uploadDirectory/deploy-docker.sh $uploadDirectory $($build.version) $RemoteDirectory $HttpBind $HttpPort"
    & ssh.exe $target $remoteCommand
    if ($LASTEXITCODE -ne 0) { throw 'Docker deployment on the target host failed.' }
}
finally {
    if ($uploadCreated) {
        & ssh.exe $target ("rm -f -- $uploadDirectory/image.tar $uploadDirectory/compose.yaml $uploadDirectory/postgres.password $uploadDirectory/realityweb.key $uploadDirectory/deploy-docker.sh; rmdir -- $uploadDirectory") *> $null
    }
}
Write-Host "RealityWeb Docker deployment $($build.version) completed on $ServerHost."
