[CmdletBinding()]
param(
    [string]$BuildDirectory = 'C:\Temp\RealityWeb-Build',
    [switch]$SkipTests
)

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

$latestInfoPath = Join-Path $artifacts 'latest-build.json'
if (Test-Path -LiteralPath $latestInfoPath) {
    $previousBuild = Get-Content -Raw -LiteralPath $latestInfoPath | ConvertFrom-Json
    if (-not $previousBuild.version) { throw "Build metadata is missing its version: $latestInfoPath" }
    $currentNumericVersion = [version]$version
    $previousNumericVersion = [version]([string]$previousBuild.version)
    if ($currentNumericVersion -lt $previousNumericVersion) {
        throw "Source version $version is older than the last WAR $($previousBuild.version)."
    }
    if ($currentNumericVersion -eq $previousNumericVersion) {
        $nextVersion = Get-NextRealityWebVersion -Version $version
        Set-RealityWebSourceVersion -CurrentVersion $version -NextVersion $nextVersion -Workspace $workspace
        $version = $nextVersion
    }
}

Invoke-RealityWebNpmInstall -FrontendPath (Join-Path $workspace 'frontend')
$frontendPath = Join-Path $workspace 'frontend'
Push-Location $frontendPath
try {
    if (-not $SkipTests) {
        & npm test
        if ($LASTEXITCODE -ne 0) { throw 'Frontend tests failed.' }
    } else {
        Write-Host 'Frontend tests were skipped by request.'
    }
    & npm run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend production build failed.' }
}
finally { Pop-Location }

$staticPath = Join-Path $workspace 'backend\src\main\resources\static'
if (Test-Path -LiteralPath $staticPath) { Get-ChildItem -LiteralPath $staticPath -Force | Remove-Item -Recurse -Force }
New-Item -ItemType Directory -Force -Path $staticPath | Out-Null
Copy-Item -Path (Join-Path $frontendPath 'dist\*') -Destination $staticPath -Recurse -Force

$mavenGoals = @('clean', 'verify')
if ($SkipTests) { $mavenGoals = @('-DskipTests') + $mavenGoals }
Invoke-RealityWebMaven -Workspace $workspace -Revision $version -Goals $mavenGoals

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
$sourcePackagePath = Join-Path $script:RealityWebSourceRoot 'frontend\package.json'
$sourceLockPath = Join-Path $script:RealityWebSourceRoot 'frontend\package-lock.json'
Copy-Item -LiteralPath (Join-Path $workspace 'frontend\package.json') -Destination $sourcePackagePath -Force
Copy-Item -LiteralPath (Join-Path $workspace 'frontend\package-lock.json') -Destination $sourceLockPath -Force
$sourceVersionPath = Join-Path $script:RealityWebSourceRoot 'VERSION'
[System.IO.File]::WriteAllText($sourceVersionPath, ($version + "`n"), [System.Text.UTF8Encoding]::new($false))
$info = [ordered]@{
    artifact = $warPath
    version = $version
    sourceVersion = $version
    sha256 = $hash
    completedAtUtc = [DateTime]::UtcNow.ToString('o')
}
[System.IO.File]::WriteAllText((Join-Path $artifacts 'latest-build.json'), ($info | ConvertTo-Json -Depth 5), [System.Text.UTF8Encoding]::new($false))
Write-Host "WAR: $warPath"
Write-Host "SHA-256: $hash"
Write-Host "Built and retained source version: $version"
