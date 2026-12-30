[CmdletBinding()]
param(
    [Parameter(Position=0)][string]$Version,
    [string]$NotesFile,
    [switch]$DryRun
)
$ErrorActionPreference = 'Stop'
$arguments = @('-X', 'utf8', '-u', '-B', "$PSScriptRoot\deploy\release.py", '--shell', (Get-Process -Id $PID).Path)
if ($Version) { $arguments += @('--version', $Version) }
if ($NotesFile) { $arguments += @('--notes-file', (Get-Item -LiteralPath $NotesFile).FullName) }
if ($DryRun) { $arguments += '--dry-run' }
& python @arguments
if ($LASTEXITCODE) { throw 'Luma release did not finish. See the error above.' }
