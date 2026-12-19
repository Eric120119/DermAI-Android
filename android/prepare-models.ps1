#Requires -Version 7.0
<#
.SYNOPSIS
Check the Android weights or recover them from a local or published APK.
.DESCRIPTION
No arguments: reuse verified weights, or download the pinned release using gh.
-CheckOnly: verify local files without writing or downloading anything.
-Apk <file>: validate every pinned APK entry and repair missing or invalid weights.
Only the five entries below are read. The APK is never executed or installed.
#>
[CmdletBinding(DefaultParameterSetName='Automatic')]
param(
    [Parameter(Mandatory, ParameterSetName='Local')]
    [ValidateNotNullOrEmpty()][string]$Apk,
    [Parameter(Mandatory, ParameterSetName='Verify')]
    [switch]$CheckOnly
)
$ErrorActionPreference = 'Stop'
$assets = Join-Path $PSScriptRoot 'app/src/main/assets'
$models = @(
    @{ Path='qwen35.gguf'; Bytes=532517120; SHA256='bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517' }
    @{ Path='eye.gguf'; Bytes=204987232; SHA256='56e4c6cfe73b0c82e3e82bc518d7591997e61d81f723fc41a586f4fa69ea2453' }
    @{ Path='vision.onnx'; Bytes=89117001; SHA256='583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299' }
    @{ Path='speech/zipformer.onnx'; Bytes=62666860; SHA256='32e5f17cc9a77d480f8d94bda97b7cc7a40965b6651b35385813f561a74129c8' }
    @{ Path='speech/melo.onnx'; Bytes=53517430; SHA256='f085f5079e05f039b800aeb542f5253c26a303211b0c6465d0d9387977855a63' }
)

function Test-DermModel([string]$File, [hashtable]$Model) {
    $item = [IO.FileInfo]::new($File)
    if (!$item.Exists -or $item.Length -ne $Model.Bytes) { return $false }
    return (Get-FileHash -LiteralPath $File -Algorithm SHA256).Hash -eq $Model.SHA256
}

# Nonsymlink source-tree destinations only. Never build a path from an archive name.
foreach ($folder in 'app','app/src','app/src/main','app/src/main/assets','app/src/main/assets/speech') {
    $dir = Get-Item -LiteralPath (Join-Path $PSScriptRoot $folder) -Force
    if (!$dir.PSIsContainer -or ($dir.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw "Expected an ordinary directory: $folder"
    }
}
$repair = @()
foreach ($model in $models) {
    $target = Join-Path $assets $model.Path
    if (Test-Path -LiteralPath $target) {
        $item = Get-Item -LiteralPath $target -Force
        if ($item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            throw "Expected an ordinary file: $target"
        }
    }
    if (!(Test-DermModel $target $model)) { $repair += $model }
}
if (!$repair.Count -and !$Apk) {
    Write-Host 'OK: all five local models passed length and SHA-256 checks.'
    return
}
if ($CheckOnly) {
    throw "Missing or invalid: $($repair.Path -join ', '). Run ./android/prepare-models.ps1 to restore."
}

function Copy-DermEntry([IO.Compression.ZipArchiveEntry]$Entry, [string]$Destination, [int]$Bytes) {
    $source = $Entry.Open()
    try {
        $output = [IO.File]::Open($Destination, 'CreateNew', 'Write', 'None')
        try {
            # Bound decompression even if the ZIP header lies about the size.
            $buffer = [byte[]]::new(1048576)
            $remaining = $Bytes
            while ($remaining -gt 0) {
                $n = $source.Read($buffer, 0, [Math]::Min($remaining, $buffer.Length))
                if ($n -eq 0) { throw "Truncated entry: $($Entry.FullName)" }
                $output.Write($buffer, 0, $n)
                $remaining -= $n
            }
            if ($source.ReadByte() -ne -1) { throw "Oversize entry: $($Entry.FullName)" }
        } finally { $output.Dispose() }
    } finally { $source.Dispose() }
}

$stage = Join-Path $PSScriptRoot ('.models-' + [guid]::NewGuid().ToString('N'))
$assetName = 'DermAI-2.0.1-Standalone.apk'
$download = Join-Path $stage $assetName
New-Item -ItemType Directory -Path $stage | Out-Null
try {
    if ($Apk) {
        $package = (Get-Item -LiteralPath $Apk).FullName
    } else {
        Write-Host "Downloading $assetName via GitHub CLI..."
        & gh release download v2.0.1 --repo Eric120119/DermAI-Android --pattern $assetName --dir $stage
        if ($LASTEXITCODE -ne 0) { throw 'Release download failed. Check gh authentication or supply -Apk <file>.' }
        $package = $download
    }
    $archive = [IO.Compression.ZipFile]::OpenRead($package)
    try {
        foreach ($model in $models) {
            $key = 'assets/' + $model.Path
            $entries = @($archive.Entries | Where-Object { $_.FullName.Equals($key, [StringComparison]::Ordinal) })
            if ($entries.Count -ne 1 -or $entries[0].Length -ne $model.Bytes) {
                throw "Missing, duplicate or wrong-size entry: $key"
            }
            $temp = Join-Path $stage ([IO.Path]::GetFileName($model.Path))
            Copy-DermEntry $entries[0] $temp $model.Bytes
            if (!(Test-DermModel $temp $model)) { throw "SHA-256 mismatch: $key" }
            Write-Host "Verified $key"
        }
    } finally { $archive.Dispose() }

    # Validate the entire set before replacing even one local file.
    foreach ($model in $repair) {
        $temp = Join-Path $stage ([IO.Path]::GetFileName($model.Path))
        [IO.File]::Move($temp, (Join-Path $assets $model.Path), $true)
        Write-Host "Restored $($model.Path)"
    }
    Write-Host 'OK: all five models verified.'
} finally {
    # Only files inside this run's new staging directory are ours.
    foreach ($model in $models) {
        [IO.File]::Delete((Join-Path $stage ([IO.Path]::GetFileName($model.Path))))
    }
    [IO.File]::Delete($download)
    [IO.Directory]::Delete($stage)
}
