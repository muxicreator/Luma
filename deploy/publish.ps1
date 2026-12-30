[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Apk,
    [string]$Notes = '',
    [string]$NotesFile,
    [string]$Server = 'novelforge-beijing',
    [switch]$PrepareOnly,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
Import-Module "$PSHOME\Modules\Microsoft.PowerShell.Utility\Microsoft.PowerShell.Utility.psd1" -ErrorAction Stop
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
if ($NotesFile) {
    if ($Notes) { throw 'Specify notes or a notes file, not both' }
    $Notes = [IO.File]::ReadAllText((Get-Item -LiteralPath $NotesFile).FullName).Trim()
}
$tools = Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'
$artifact = Get-Item -LiteralPath $Apk
if ($artifact.Length -gt 512MB -or $Notes.Length -gt 3000) { throw 'Feed limits exceeded' }
$cert = 'c36d4a077e060ca6612867072f5aeee5dacdde462fef644605e7bf070a4496fe'
$signers = & "$tools\apksigner.bat" verify --print-certs $artifact.FullName
if ($LASTEXITCODE -or $signers -notcontains "Signer #1 certificate SHA-256 digest: $cert" -or
    ($signers -match '^Signer #2 certificate')) { throw 'Unexpected APK signature' }
$info = & "$tools\aapt.exe" dump badging $artifact.FullName
if ($LASTEXITCODE -or $info -contains 'application-debuggable' -or
    $info[0] -notmatch "^package: name='studio\.luma\.album' versionCode='(\d+)' versionName='([0-9]{1,9}\.[0-9]{1,9}\.[0-9]{1,9})'") {
    throw 'Expected a non-debuggable Luma release'
}
$version = $Matches[2]
$manifest = [ordered]@{
    versionCode = [int]$Matches[1]
    versionName = $version
    size = $artifact.Length
    sha256 = (Get-FileHash -LiteralPath $artifact.FullName).Hash.ToLowerInvariant()
    notes = $Notes.Trim()
}
$json = $manifest | ConvertTo-Json
if ([Text.Encoding]::UTF8.GetByteCount($json) -gt 32768) { throw 'Feed JSON exceeds 32 KiB' }
$json
if ($DryRun) { return }

$stage = '/srv/luma/stage-' + [guid]::NewGuid().ToString('N')
$sshOptions = @('-o','BatchMode=yes','-o','StrictHostKeyChecking=yes')
$local = [IO.Path]::GetTempFileName()
try {
    [IO.File]::WriteAllText($local, $json, [Text.UTF8Encoding]::new($false))
    ssh @sshOptions $Server "mkdir -m700 $stage"
    if ($LASTEXITCODE) { throw 'Cannot stage release' }
    try {
        scp @sshOptions $local "${Server}:$stage/latest.json"
        if ($LASTEXITCODE) { throw 'Manifest upload failed' }
        scp @sshOptions $artifact.FullName "${Server}:$stage/Luma.apk"
        if ($LASTEXITCODE) { throw 'APK upload failed' }
        $mode = if ($PrepareOnly) { 'prepare' } else { 'publish' }
        Get-Content -LiteralPath "$PSScriptRoot/activate.py" -Raw | ssh @sshOptions $Server "python3 - $stage $mode"
        if ($LASTEXITCODE) { throw 'Activation failed' }
    } finally {
        ssh @sshOptions $Server "if test -d $stage; then rm -f $stage/latest.json $stage/Luma.apk && rmdir $stage; fi"
    }
} finally {
    Remove-Item -LiteralPath $local
}
