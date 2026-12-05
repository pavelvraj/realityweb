[CmdletBinding()]
param([string]$BuildDirectory = 'C:\Temp\RealityWeb-Build')

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Build.Common.ps1')
$buildRoot = Assert-RealityWebBuildRoot -Path $BuildDirectory
$workspace = Join-Path $buildRoot 'workspace'
$artifacts = Join-Path $buildRoot 'artifacts'
$logs = Join-Path $buildRoot 'logs'
New-Item -ItemType Directory -Force -Path $artifacts, $logs | Out-Null
Copy-RealityWebSource -BuildRoot $buildRoot -Destination $workspace -LogPath (Join-Path $logs 'build-copy.log')

$version = Get-RealityWebVersion -Workspace $workspace
$package = Get-Content -Raw -LiteralPath (Join-Path $workspace 'frontend\package.json') | ConvertFrom-Json
if ($package.version -ne $version) { throw "frontend/package.json and VERSION must match before building." }

Invoke-RealityWebNpmInstall -FrontendPath (Join-Path $workspace 'frontend')
$frontendPath = Join-Path $workspace 'frontend'
Push-Location $frontendPath
try {
    & npm test
    if ($LASTEXITCODE -ne 0) { throw 'Frontend tests failed.' }
    & npm run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend production build failed.' }
}
finally { Pop-Location }

$staticPath = Join-Path $workspace 'backend\src\main\resources\static'
if (Test-Path -LiteralPath $staticPath) { Get-ChildItem -LiteralPath $staticPath -Force | Remove-Item -Recurse -Force }
New-Item -ItemType Directory -Force -Path $staticPath | Out-Null
Copy-Item -Path (Join-Path $frontendPath 'dist\*') -Destination $staticPath -Recurse -Force

Invoke-RealityWebMaven -Workspace $workspace -Revision $version -Goals @('clean', 'verify')

$warSource = Join-Path $workspace 'target\realityweb.war'
$warPath = Join-Path $artifacts ("realityweb-" + $version + '.war')
if (-not (Test-Path -LiteralPath $warSource)) { throw "Maven did not produce $warSource." }
Copy-Item -LiteralPath $warSource -Destination $warPath -Force

Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::OpenRead($warPath)
try {
    $entries = $archive.Entries.FullName
    $required = @('WEB-INF/classes/static/index.html', 'WEB-INF/classes/static/favicon.svg', 'WEB-INF/classes/META-INF/build-info.properties')
    foreach ($entry in $required) {
        if ($entries -notcontains $entry) { throw "WAR is missing required entry $entry." }
    }
    $buildInfoEntry = $archive.GetEntry('WEB-INF/classes/META-INF/build-info.properties')
    $reader = [System.IO.StreamReader]::new($buildInfoEntry.Open())
    try { $buildInfo = $reader.ReadToEnd() } finally { $reader.Dispose() }
    if ($buildInfo -notmatch [regex]::Escape("build.version=$version")) {
        throw "WAR build metadata does not contain version $version."
    }
}
finally { $archive.Dispose() }

$hash = (Get-FileHash -LiteralPath $warPath -Algorithm SHA256).Hash.ToLowerInvariant()
$nextVersion = Get-NextRealityWebVersion -Version $version
Set-RealityWebSourceVersion -CurrentVersion $version -NextVersion $nextVersion -Workspace $workspace
$info = [ordered]@{
    artifact = $warPath
    version = $version
    nextSourceVersion = $nextVersion
    sha256 = $hash
    completedAtUtc = [DateTime]::UtcNow.ToString('o')
}
[System.IO.File]::WriteAllText((Join-Path $artifacts 'latest-build.json'), ($info | ConvertTo-Json -Depth 5), [System.Text.UTF8Encoding]::new($false))
Write-Host "WAR: $warPath"
Write-Host "SHA-256: $hash"
Write-Host "Next source version: $nextVersion"
