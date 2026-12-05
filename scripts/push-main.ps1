[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Message
)

$ErrorActionPreference = 'Stop'
$sourceRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $sourceRoot
try {
    $branch = (& git branch --show-current).Trim()
    if ($LASTEXITCODE -ne 0 -or $branch -ne 'main') {
        throw "Publishing is allowed only from the main branch (current: $branch)."
    }
    $localBranches = @(& git branch --format='%(refname:short)') | Where-Object { $_ }
    if (($localBranches -join ',') -ne 'main') {
        throw 'This checkout must contain only the main local branch.'
    }
    $remote = (& git remote get-url origin).Trim()
    if ($LASTEXITCODE -ne 0 -or $remote -notmatch '(^https://github\.com/pavelvraj/realityweb(?:\.git)?$|^git@github\.com:pavelvraj/realityweb\.git$)') {
        throw "origin must point to https://github.com/pavelvraj/realityweb (found: $remote)."
    }

    & git add -A
    if ($LASTEXITCODE -ne 0) { throw 'Could not stage the current source checkout.' }

    $stagedNames = @(& git diff --cached --name-only --diff-filter=ACMR)
    $blockedName = $stagedNames | Where-Object {
        $_ -match '(^|/)(\.env($|\.)|secrets?/|runtime/|id_(rsa|ed25519)|.*\.(key|pem|p12|pfx)$)'
    } | Select-Object -First 1
    if ($blockedName) { throw "Refusing to publish a likely secret file: $blockedName" }

    $stagedText = (& git diff --cached --no-ext-diff --unified=0) -join "`n"
    if ($stagedText -match '-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----') {
        throw 'Refusing to publish a private-key block.'
    }
    if ($stagedText -match '(?i)(smtpPassword|databasePassword|masterKey)\s*[:=]\s*["''][^"'']{8,}["'']') {
        throw 'Refusing to publish a likely inline credential. Review the staged diff.'
    }

    $staged = (& git diff --cached --name-only)
    if (-not $staged) {
        Write-Host 'No changes to publish.'
        return
    }

    & git -c core.quotepath=false diff --cached --check
    if ($LASTEXITCODE -ne 0) { throw 'The staged diff has whitespace errors.' }

    & git commit -m $Message
    if ($LASTEXITCODE -ne 0) { throw 'Git commit failed.' }
    & git fetch origin main
    if ($LASTEXITCODE -ne 0) { throw 'Could not fetch origin/main.' }
    & git rebase origin/main
    if ($LASTEXITCODE -ne 0) { throw 'Rebase failed. Resolve conflicts, then rerun the publishing script.' }
    & git push origin main
    if ($LASTEXITCODE -ne 0) { throw 'Push to origin/main failed.' }

    Write-Host "Published commit $((& git rev-parse --short HEAD).Trim()) to origin/main."
}
finally {
    Pop-Location
}
