[CmdletBinding()]
param(
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build',
    [string]$TomcatBase = 'tomcat:10.1.62-jre21-temurin-jammy'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Build.Common.ps1')
$buildRoot = Assert-RealityWebBuildRoot -Path $BuildDirectory
$latestInfo = Join-Path $buildRoot 'artifacts\latest-build.json'
if (-not (Test-Path -LiteralPath $latestInfo)) {
    & (Join-Path $PSScriptRoot 'build.ps1') -BuildDirectory $buildRoot
    if ($LASTEXITCODE -ne 0) { throw 'WAR build failed before the Docker image could be created.' }
}
$build = Get-Content -Raw -LiteralPath $latestInfo | ConvertFrom-Json
if ($build.version -notmatch '^\d+\.\d+\.\d+$' -or -not (Test-Path -LiteralPath $build.artifact)) {
    throw 'The latest-build.json file does not describe a valid WAR artifact.'
}
if ($TomcatBase -notmatch '^[A-Za-z0-9._/-]+:[A-Za-z0-9._-]+$') { throw 'TomcatBase must be a Docker image name and tag.' }

$context = Join-Path $buildRoot 'docker-context'
$contextPrefix = $buildRoot.TrimEnd([System.IO.Path]::DirectorySeparatorChar) + [System.IO.Path]::DirectorySeparatorChar
$resolvedContext = [System.IO.Path]::GetFullPath($context)
if (-not $resolvedContext.StartsWith($contextPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
    throw "Docker context must remain inside the validated Temp build directory: $resolvedContext"
}
if (Test-Path -LiteralPath $resolvedContext) { Remove-Item -LiteralPath $resolvedContext -Recurse -Force }
New-Item -ItemType Directory -Force -Path $resolvedContext | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot '..\Dockerfile') -Destination (Join-Path $resolvedContext 'Dockerfile')
Copy-Item -LiteralPath $build.artifact -Destination (Join-Path $resolvedContext 'realityweb.war')

$image = 'realityweb:' + $build.version
& docker build --pull --build-arg ('TOMCAT_BASE=' + $TomcatBase) --tag $image $resolvedContext
if ($LASTEXITCODE -ne 0) { throw "Docker image build failed for $image." }
& docker image inspect $image --format '{{.Id}}'
if ($LASTEXITCODE -ne 0) { throw "Docker image $image was not created." }
Write-Host "Built image: $image"
