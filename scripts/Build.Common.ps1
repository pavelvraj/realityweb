Set-StrictMode -Version Latest

$script:RealityWebSourceRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

function Assert-RealityWebBuildRoot {
    param([Parameter(Mandatory)][string]$Path)

    $resolved = [System.IO.Path]::GetFullPath($Path).TrimEnd([System.IO.Path]::DirectorySeparatorChar)
    if ($resolved.StartsWith($script:RealityWebSourceRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Build output must be outside the source checkout: $resolved"
    }
    if ($resolved -match '(?i)\\OneDrive(\\|$)') {
        throw "Build output cannot be placed in OneDrive: $resolved"
    }
    return $resolved
}

function Copy-RealityWebSource {
    param(
        [Parameter(Mandatory)][string]$BuildRoot,
        [Parameter(Mandatory)][string]$Destination,
        [Parameter(Mandatory)][string]$LogPath
    )

    $source = $script:RealityWebSourceRoot
    $target = [System.IO.Path]::GetFullPath($Destination)
    $resolvedBuildRoot = [System.IO.Path]::GetFullPath($BuildRoot).TrimEnd([System.IO.Path]::DirectorySeparatorChar)
    $targetPrefix = $resolvedBuildRoot + [System.IO.Path]::DirectorySeparatorChar
    if (-not $target.StartsWith($targetPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Temporary workspace must be inside the validated build directory: $target"
    }
    if (Test-Path -LiteralPath $target) {
        Remove-Item -LiteralPath $target -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $target | Out-Null
    $copyArguments = @(
        $source, $target, '/E', '/R:1', '/W:1', '/NFL', '/NDL', '/NJH', '/NJS', '/NP',
        '/XD', '.git', '.vs', 'Pracovní', 'node_modules', 'target', 'dist', 'data', '.vite', 'build-artifacts',
        '/XF', '*.war', '*.log', '*.tmp'
    )
    & robocopy.exe @copyArguments *> $LogPath
    $result = $LASTEXITCODE
    if ($result -ge 8) {
        Get-Content -LiteralPath $LogPath -ErrorAction SilentlyContinue
        throw "Unable to prepare the isolated build workspace (robocopy exit $result)."
    }
}

function Get-RealityWebVersion {
    param([Parameter(Mandatory)][string]$Workspace)
    $versionPath = Join-Path $Workspace 'VERSION'
    $version = (Get-Content -Raw -LiteralPath $versionPath).Trim()
    if ($version -notmatch '^\d+\.\d+\.\d+$') {
        throw "VERSION must contain a semantic version such as 0.1.0."
    }
    return $version
}

function Invoke-RealityWebNpmInstall {
    param([Parameter(Mandatory)][string]$FrontendPath)

    $previousNodeOptions = $env:NODE_OPTIONS
    if ($previousNodeOptions -notmatch '(^|\s)--use-system-ca(\s|$)') {
        $env:NODE_OPTIONS = (($previousNodeOptions, '--use-system-ca' | Where-Object { $_ }) -join ' ').Trim()
    }
    Push-Location $FrontendPath
    try {
        $lockPath = Join-Path $FrontendPath 'package-lock.json'
        & npm install --package-lock-only --ignore-scripts --prefer-online --fetch-retries=1 --fetch-timeout=20000
        if ($LASTEXITCODE -ne 0) { throw "npm could not refresh package-lock.json." }
        if (-not (Test-Path -LiteralPath $lockPath)) { throw 'npm did not create package-lock.json.' }
        & npm ci --prefer-offline --fetch-retries=1 --fetch-timeout=20000
        if ($LASTEXITCODE -ne 0) { throw "npm ci failed." }
    }
    finally {
        Pop-Location
        $env:NODE_OPTIONS = $previousNodeOptions
    }
}

function Invoke-RealityWebMaven {
    param(
        [Parameter(Mandatory)][string]$Workspace,
        [Parameter(Mandatory)][string]$Revision,
        [Parameter(Mandatory)][string[]]$Goals
    )

    $previousMavenOptions = $env:MAVEN_OPTS
    if ($env:OS -eq 'Windows_NT' -and $previousMavenOptions -notmatch 'trustStoreType=Windows-ROOT') {
        $env:MAVEN_OPTS = (($previousMavenOptions, '-Djavax.net.ssl.trustStoreType=Windows-ROOT -Djavax.net.ssl.trustStore=NONE' | Where-Object { $_ }) -join ' ').Trim()
    }
    Push-Location $Workspace
    try {
        $revisionArgument = '-Drevision=' + $Revision
        $arguments = @('-B', $revisionArgument) + $Goals
        & mvn @arguments
        if ($LASTEXITCODE -ne 0) { throw "Maven failed: $($Goals -join ' ')." }
    }
    finally {
        Pop-Location
        $env:MAVEN_OPTS = $previousMavenOptions
    }
}

function Get-NextRealityWebVersion {
    param([Parameter(Mandatory)][string]$Version)
    $parts = $Version.Split('.')
    return "$($parts[0]).$($parts[1]).$([int]$parts[2] + 1)"
}

function Set-RealityWebSourceVersion {
    param(
        [Parameter(Mandatory)][string]$CurrentVersion,
        [Parameter(Mandatory)][string]$NextVersion,
        [Parameter(Mandatory)][string]$Workspace
    )

    $sourceVersionPath = Join-Path $script:RealityWebSourceRoot 'VERSION'
    $sourcePackagePath = Join-Path $script:RealityWebSourceRoot 'frontend\package.json'
    $sourceLockPath = Join-Path $script:RealityWebSourceRoot 'frontend\package-lock.json'
    $stagePackagePath = Join-Path $Workspace 'frontend\package.json'
    $stageLockPath = Join-Path $Workspace 'frontend\package-lock.json'
    $stagePackage = Get-Content -Raw -LiteralPath $stagePackagePath | ConvertFrom-Json
    if ($stagePackage.version -ne $CurrentVersion) {
        throw "frontend/package.json version $($stagePackage.version) does not match VERSION $CurrentVersion."
    }

    Push-Location (Join-Path $Workspace 'frontend')
    try {
        & npm version $NextVersion --no-git-tag-version --ignore-scripts
        if ($LASTEXITCODE -ne 0) { throw "npm could not advance the package version." }
    }
    finally { Pop-Location }

    Copy-Item -LiteralPath $stagePackagePath -Destination $sourcePackagePath -Force
    Copy-Item -LiteralPath $stageLockPath -Destination $sourceLockPath -Force
    $utf8 = [System.Text.UTF8Encoding]::new($false)
    [System.IO.File]::WriteAllText($sourceVersionPath, ($NextVersion + "`n"), $utf8)
}
