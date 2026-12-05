[CmdletBinding()]
param([string]$BuildDirectory = 'C:\Temp\RealityWeb-Build')

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Build.Common.ps1')
$buildRoot = Assert-RealityWebBuildRoot -Path $BuildDirectory
$secretDirectory = Join-Path $buildRoot 'secrets\docker'
$dataDirectory = Join-Path $buildRoot 'runtime\docker'
$keyFile = Join-Path $secretDirectory 'realityweb.key'
$databasePasswordFile = Join-Path $secretDirectory 'postgres.password'

& (Join-Path $PSScriptRoot 'initialize-runtime.ps1') -DataDirectory $dataDirectory -KeyFile $keyFile | Out-Null
if (-not (Test-Path -LiteralPath $databasePasswordFile)) {
    $securePassword = Read-Host 'Zadejte heslo databáze PostgreSQL pro Docker (alespoň 16 znaků)' -AsSecureString
    if ($securePassword.Length -lt 16) {
        $securePassword.Dispose()
        throw 'PostgreSQL password must contain at least 16 characters.'
    }
    $passwordPointer = [IntPtr]::Zero
    try {
        $passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
        $plainPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
        [System.IO.File]::WriteAllText($databasePasswordFile, $plainPassword, [System.Text.UTF8Encoding]::new($false))
        $plainPassword = $null
    }
    finally {
        if ($passwordPointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer) }
        $securePassword.Dispose()
    }
}

$identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
& icacls.exe $databasePasswordFile /inheritance:r /grant:r ($identity + ':R') | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict permissions on the Docker PostgreSQL secret.' }

[PSCustomObject]@{ KeyFile = $keyFile; PostgreSqlPasswordFile = $databasePasswordFile }
