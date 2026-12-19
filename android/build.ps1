<#
Build a standalone signed Android APK on Windows, using the JDK and SDK tools
directly. Local tools are preferred. To use another installation, specify
  .\android\build.ps1 -Jdk 'C:\jdk-17' -Sdk 'C:\Android\sdk'
Install Android platform 35 and Build Tools 35.0.0. No network is used.
Keep runtime\android-signing private and intact for subsequent app updates.
#>
[CmdletBinding()]
param([string]$Jdk, [string]$Sdk, [string]$SigningDirectory)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$runtime = Join-Path $root 'runtime'
$src = Join-Path $PSScriptRoot 'app\src\main'
$manifest = Join-Path $src 'AndroidManifest.xml'
$apk = Join-Path $root 'DermAI-2.0.1-Standalone.apk'

function Invoke-BuildTool([string]$Tool) {
    & $Tool @args
    if ($LASTEXITCODE -ne 0) { throw "$Tool exited with code $LASTEXITCODE" }
}

if (!$Jdk) { $Jdk = Join-Path $runtime 'android-jdk' }
if (!$Sdk) { $Sdk = Join-Path $runtime 'android-sdk' }
$tools = Join-Path $Sdk 'build-tools\35.0.0'
$platform = Join-Path $Sdk 'platforms\android-35\android.jar'
$java = Join-Path $Jdk 'bin\java.exe'
$javac = Join-Path $Jdk 'bin\javac.exe'
$keytool = Join-Path $Jdk 'bin\keytool.exe'
$aapt = Join-Path $tools 'aapt2.exe'
$lambdas = Join-Path $tools 'core-lambda-stubs.jar'
$d8 = Join-Path $tools 'lib\d8.jar'
$signer = Join-Path $tools 'lib\apksigner.jar'
$zipalign = Join-Path $tools 'zipalign.exe'
foreach ($required in @($java,$javac,$keytool,$aapt,$lambdas,$d8,$signer,$zipalign,$platform,$manifest)) {
    if (!(Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing $required" }
}

# The key and its Windows user-bound DPAPI password are never part of the APK.
if ($SigningDirectory) {
    $signing = (Resolve-Path -LiteralPath $SigningDirectory).Path
} else {
    $signing = Join-Path $runtime 'android-signing'
}
& "$PSScriptRoot/prepare-models.ps1" -CheckOnly
$ks = Join-Path $signing 'dermai.p12'
$credential = Join-Path $signing 'password.dpapi'
function Initialize-AndroidSigning {
    if (!(Test-Path -LiteralPath $signing)) {
        New-Item -ItemType Directory -Path $signing | Out-Null
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        $bytes = New-Object byte[] 32
        try { $random.GetBytes($bytes) } finally { $random.Dispose() }
        $secret = ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force
        [IO.File]::WriteAllText($credential, (ConvertFrom-SecureString $secret))
        $env:DERMAI_SIGNING_SECRET = [Net.NetworkCredential]::new('', $secret).Password
        Invoke-BuildTool $keytool '-J-Duser.language=en' -genkeypair -noprompt -storetype PKCS12 -keystore $ks -alias dermai `
            '-storepass:env' DERMAI_SIGNING_SECRET '-keypass:env' DERMAI_SIGNING_SECRET `
            -keyalg RSA -keysize 3072 -validity 12000 -dname 'CN=DermAI Android, O=DermAI'
    } elseif ((Test-Path -LiteralPath $ks) -and (Test-Path -LiteralPath $credential)) {
        $secret = ConvertTo-SecureString ([IO.File]::ReadAllText($credential))
        $env:DERMAI_SIGNING_SECRET = [Net.NetworkCredential]::new('', $secret).Password
    } else {
        throw "Incomplete signing data in $signing. Restore your existing key and credential."
    }
}

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$work = Join-Path $runtime ('android-build-' + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $work 'classes'
$gen = Join-Path $work 'generated'
$dex = Join-Path $work 'dex'
$resources = Join-Path $work 'compiled.zip'
$bytecode = Join-Path $work 'classes.jar'
$base = Join-Path $work 'base.apk'
$aligned = Join-Path $work 'aligned.apk'
$signed = Join-Path $work 'signed.apk'
$oldSecret = $env:DERMAI_SIGNING_SECRET
try {
    New-Item -ItemType Directory -Path $classes,$gen,$dex | Out-Null
    Write-Host 'Compiling Android resources'
    Invoke-BuildTool $aapt compile --dir "$src\res" -o $resources
    Invoke-BuildTool $aapt link -o $base --manifest $manifest -I $platform --java $gen `
        --min-sdk-version 26 --target-sdk-version 35 --auto-add-overlay $resources

    Write-Host 'Compiling Java and converting to DEX'
    $jars = @()
    if (Test-Path -LiteralPath "$PSScriptRoot\libs") {
        $jars = @(Get-ChildItem -LiteralPath "$PSScriptRoot\libs" -File -Filter '*.jar' |
            Sort-Object Name | ForEach-Object FullName)
    }
    $sources = @(Get-ChildItem -LiteralPath "$src\java",$gen -File -Recurse -Filter '*.java' |
        Sort-Object FullName | ForEach-Object FullName)
    $classpath = (@($platform) + $jars) -join ';'
    Invoke-BuildTool $javac '-J-Duser.language=en' -encoding UTF-8 -source 8 -target 8 '-Xlint:-options' `
        -bootclasspath "$platform;$lambdas" `
        '-proc:none' -classpath $classpath -d $classes @sources
    [IO.Compression.ZipFile]::CreateFromDirectory($classes, $bytecode)
    Invoke-BuildTool $java -Xmx2G -cp $d8 com.android.tools.r8.D8 --min-api 26 `
        --release --lib $platform --output $dex $bytecode @jars

    Write-Host 'Packaging APK'
    $archive = [IO.Compression.ZipFile]::Open($base, [IO.Compression.ZipArchiveMode]::Update)
    try {
        # aapt2 on Windows emits backslashes inside nested assets. Use portable APK paths.
        $assets = Join-Path $src 'assets'
        foreach ($file in Get-ChildItem -LiteralPath $assets -Recurse -File | Sort-Object FullName) {
            $entry = 'assets/' + $file.FullName.Substring($assets.Length+1).Replace('\','/')
            $compression = if ($file.Extension -in '.gguf','.onnx') { 'NoCompression' } else { 'Optimal' }
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $file.FullName, $entry, $compression) | Out-Null
        }
        foreach ($file in Get-ChildItem -LiteralPath $dex -File -Filter '*.dex') {
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $file.FullName, $file.Name, 'Optimal') | Out-Null
        }
        $jni = Join-Path $src 'jniLibs'
        if (Test-Path -LiteralPath $jni) {
            $mode = 'NoCompression'
            if (([xml][IO.File]::ReadAllText($manifest)).manifest.application.extractNativeLibs -eq 'true') {
                $mode = 'Optimal'
            }
            foreach ($file in Get-ChildItem -LiteralPath $jni -File -Recurse -Filter '*.so') {
                if ($file.Directory.Name -notin @('x86_64','arm64-v8a')) { continue }
                $entry = 'lib/' + $file.Directory.Name + '/' + $file.Name
                [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $file.FullName, $entry, $mode) | Out-Null
            }
        }
    } finally { $archive.Dispose() }

    Invoke-BuildTool $zipalign -P 16 -f 4 $base $aligned
    Write-Host 'Signing and verifying'
    Initialize-AndroidSigning
    Invoke-BuildTool $java -jar $signer sign --ks $ks --ks-key-alias dermai `
        --ks-pass env:DERMAI_SIGNING_SECRET --key-pass env:DERMAI_SIGNING_SECRET `
        --v4-signing-enabled false --out $signed $aligned
    $env:DERMAI_SIGNING_SECRET = $oldSecret
    Invoke-BuildTool $zipalign -c -P 16 4 $signed
    Invoke-BuildTool $java -jar $signer verify --verbose --print-certs $signed
    Copy-Item -LiteralPath $signed -Destination $apk -Force
    $hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText("$apk.sha256", "$hash  DermAI-2.0.1-Standalone.apk`n", [Text.Encoding]::ASCII)
    Write-Host "APK $apk"
    Write-Host "SHA256 $hash"
} finally {
    $env:DERMAI_SIGNING_SECRET = $oldSecret
    if (Test-Path -LiteralPath $work -PathType Container) {
        $resolved = (Resolve-Path -LiteralPath $work).Path
        if ((Split-Path -Parent $resolved) -eq [IO.Path]::GetFullPath($runtime) -and
            (Split-Path -Leaf $resolved) -match '^android-build-[a-f0-9]{32}$') {
            Remove-Item -LiteralPath $resolved -Recurse -Force
        }
    }
}
