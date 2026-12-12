param([switch]$Check,[switch]$Setup)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
$nodeCommand = Get-Command node -ErrorAction SilentlyContinue
$nodePath = if ($nodeCommand) { $nodeCommand.Source } else { Join-Path $env:USERPROFILE '.cache/codex-runtimes/codex-primary-runtime/dependencies/node/bin/node.exe' }
if (-not (Test-Path -LiteralPath $nodePath)) { throw 'Can cai Node.js 20 tro len de chay may chu AI.' }
if ($Setup) {
    & $nodePath 'server/setup-gemini.mjs'
    exit $LASTEXITCODE
}
if ($Check) {
    & $nodePath 'server/check-api.mjs'
    exit $LASTEXITCODE
}
$adbPath = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
if (Test-Path -LiteralPath $adbPath) {
    $devices = & $adbPath devices 2>$null
    if ($devices -match '\sdevice$') { & $adbPath reverse tcp:8787 tcp:8787 | Out-Null }
}
Write-Host 'AI Study Mentor - giu cua so nay mo khi dung chat va gui anh.'
& $nodePath 'server/ai-server.mjs'
exit $LASTEXITCODE
