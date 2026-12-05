[CmdletBinding()]
param(
    [string]$DataDirectory = 'C:\Temp\RealityWeb-Build\runtime\local',
    [string]$KeyFile = 'C:\Temp\RealityWeb-Build\secrets\realityweb.key'
)

$ErrorActionPreference = 'Stop'
$keyDirectory = Split-Path -Parent $KeyFile
New-Item -ItemType Directory -Force -Path $keyDirectory, $DataDirectory | Out-Null

if (-not (Test-Path -LiteralPath $KeyFile)) {
    $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $keyBytes = [byte[]]::new(32)
        $random.GetBytes($keyBytes)
        [System.IO.File]::WriteAllText($KeyFile, [Convert]::ToBase64String($keyBytes), [System.Text.Encoding]::ASCII)
    }
    finally { $random.Dispose() }
}

$identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
& icacls.exe $keyDirectory /inheritance:r /grant:r ($identity + ':(OI)(CI)F') | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict permissions on the runtime secret directory.' }
& icacls.exe $DataDirectory /inheritance:r /grant:r ($identity + ':(OI)(CI)F') | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict permissions on the runtime data directory.' }
& icacls.exe $KeyFile /inheritance:r /grant:r ($identity + ':R') | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict permissions on the runtime encryption key.' }

[PSCustomObject]@{ DataDirectory = $DataDirectory; KeyFile = $KeyFile }
