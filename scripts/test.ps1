[CmdletBinding()]
param([string]$BuildDirectory = 'C:\Temp\RealityWeb-Build')

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Build.Common.ps1')
$buildRoot = Assert-RealityWebBuildRoot -Path $BuildDirectory
$workspace = Join-Path $buildRoot 'test-workspace'
$logs = Join-Path $buildRoot 'logs'
New-Item -ItemType Directory -Force -Path $logs, $workspace | Out-Null
Copy-RealityWebSource -BuildRoot $buildRoot -Destination $workspace -LogPath (Join-Path $logs 'test-copy.log')
$version = Get-RealityWebVersion -Workspace $workspace

Invoke-RealityWebNpmInstall -FrontendPath (Join-Path $workspace 'frontend')
Push-Location (Join-Path $workspace 'frontend')
try {
    & npm test
    if ($LASTEXITCODE -ne 0) { throw 'Frontend tests failed.' }
}
finally { Pop-Location }

Invoke-RealityWebMaven -Workspace $workspace -Revision $version -Goals @('test')
Write-Host "Tests passed. All generated files are in $buildRoot."
