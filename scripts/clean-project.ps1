[CmdletBinding(SupportsShouldProcess)]
param()
$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..')).TrimEnd([char[]]'\/')
$projectPrefix = $projectRoot + [IO.Path]::DirectorySeparatorChar

function Get-SafeProjectPath([string]$RelativePath) {
    $absolute = [IO.Path]::GetFullPath((Join-Path $projectRoot $RelativePath))
    if (-not $absolute.StartsWith($projectPrefix, [StringComparison]::OrdinalIgnoreCase)) { throw "Target outside project: $RelativePath" }
    $cursor = $absolute
    while ($cursor -ne $projectRoot) {
        if (Test-Path -LiteralPath $cursor) {
            $entry = Get-Item -LiteralPath $cursor -Force
            if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Refusing linked target: $RelativePath" }
        }
        $cursor = [IO.Path]::GetDirectoryName($cursor)
    }
    return $absolute
}

# Keep the last usable APK before deleting Android build intermediates.
$apk = Get-SafeProjectPath 'app/build/outputs/apk/cloud/app-cloud.apk'
$release = Get-SafeProjectPath 'releases/AIStudyMentor-cloud.apk'
if (Test-Path -LiteralPath $apk) {
    if ($PSCmdlet.ShouldProcess($release, 'Preserve latest cloud APK')) {
        New-Item -ItemType Directory -Path (Split-Path $release) -Force | Out-Null
        Copy-Item -LiteralPath $apk -Destination $release -Force
        if ((Get-FileHash -LiteralPath $apk).Hash -ne (Get-FileHash -LiteralPath $release).Hash) { throw 'APK copy verification failed.' }
    }
}

if ((Test-Path -LiteralPath (Get-SafeProjectPath '.tooling/cloud-qa-account.json')) -and
    -not (Test-Path -LiteralPath (Get-SafeProjectPath '.local/qa/cloud-qa-account.json'))) {
    throw 'Preserve the private QA account in .local/qa before cleaning old tooling.'
}

$targets = @('.tooling', '.gradle', '.kotlin', '.key-setup', 'build', 'app/build', 'admin/dist',
    'functions/lib', '.idea/caches', 'admin/tsconfig.tsbuildinfo', 'firestore-debug.log')
$results = @()
foreach ($relative in $targets) {
    $target = Get-SafeProjectPath $relative
    if (-not (Test-Path -LiteralPath $target)) { continue }
    $item = Get-Item -LiteralPath $target -Force
    $files = if ($item.PSIsContainer) { @(Get-ChildItem -LiteralPath $target -File -Recurse -Force -ErrorAction SilentlyContinue) } else { @($item) }
    $bytes = [long](($files | Measure-Object Length -Sum).Sum)
    if ($PSCmdlet.ShouldProcess($target, 'Remove generated project files')) {
        Remove-Item -LiteralPath $target -Recurse -Force
        $results += [pscustomobject]@{ Path = $relative; Files = $files.Count; Bytes = $bytes }
    }
}
if (-not $WhatIfPreference) {
    $runtime = Get-SafeProjectPath '.local'
    New-Item -ItemType Directory -Path $runtime -Force | Out-Null
    $results | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $runtime 'cleanup-result.json')
}
$results | Select-Object Path, Files, @{Name='MB';Expression={[math]::Round($_.Bytes / 1MB, 2)}}
