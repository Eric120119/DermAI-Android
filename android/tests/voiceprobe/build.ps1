# Build only. Does not install, run, or modify the target APK.
[CmdletBinding()]
param([string]$RuntimeDirectory)
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..\..'))
$runtime = if ($RuntimeDirectory) { (Resolve-Path -LiteralPath $RuntimeDirectory).Path } else { Join-Path $root 'runtime' }
$bin = Join-Path $runtime 'android-jdk\bin'
$tools = Join-Path $runtime 'android-sdk\build-tools\35.0.0'
$platform = Join-Path $runtime 'android-sdk\platforms\android-35\android.jar'
$ks = Join-Path $runtime 'android-signing\dermai.p12'
$credential = Join-Path $runtime 'android-signing\password.dpapi'
$work = Join-Path $runtime ('speech\probe-' + [Guid]::NewGuid().ToString('N'))
$apk = Join-Path $runtime 'speech\VoiceProbe.apk'
$signer = Join-Path $tools 'lib\apksigner.jar'
function Invoke-ProbeBuild([string]$Tool) {
    & $Tool @args
    if ($LASTEXITCODE -ne 0) { throw "Build step failed in $Tool with code $LASTEXITCODE" }
}
if (!(Test-Path -LiteralPath $ks) -or !(Test-Path -LiteralPath $credential)) { throw 'Build the actual app first.' }
New-Item -ItemType Directory -Path "$work\classes","$work\dex" | Out-Null
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
Invoke-ProbeBuild "$tools\aapt2.exe" link -o "$work\base.apk" --manifest "$PSScriptRoot\AndroidManifest.xml" -I $platform --min-sdk-version 26 --target-sdk-version 35
Invoke-ProbeBuild "$bin\javac.exe" '-J-Duser.language=en' -encoding UTF-8 -source 8 -target 8 '-Xlint:-options' -bootclasspath "$platform;$tools\core-lambda-stubs.jar" '-proc:none' -classpath $platform -d "$work\classes" "$PSScriptRoot\VoiceProbe.java"
[IO.Compression.ZipFile]::CreateFromDirectory("$work\classes","$work\probe.jar")
Invoke-ProbeBuild "$bin\java.exe" -cp "$tools\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --release --lib $platform --output "$work\dex" "$work\probe.jar"
$archive = [IO.Compression.ZipFile]::Open("$work\base.apk",[IO.Compression.ZipArchiveMode]::Update)
try {
    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,"$work\dex\classes.dex",'classes.dex','Optimal') | Out-Null
} finally { $archive.Dispose() }
Invoke-ProbeBuild "$tools\zipalign.exe" -P 16 -f 4 "$work\base.apk" "$work\aligned.apk"
$oldSecret=$env:DERMAI_SIGNING_SECRET
try {
    $secret = ConvertTo-SecureString ([IO.File]::ReadAllText($credential))
    $env:DERMAI_SIGNING_SECRET = [Net.NetworkCredential]::new('', $secret).Password
    Invoke-ProbeBuild "$bin\java.exe" -jar $signer sign --ks $ks --ks-key-alias dermai --ks-pass env:DERMAI_SIGNING_SECRET --key-pass env:DERMAI_SIGNING_SECRET --v4-signing-enabled false --out "$work\signed.apk" "$work\aligned.apk"
} finally { $env:DERMAI_SIGNING_SECRET = $oldSecret }
Invoke-ProbeBuild "$tools\zipalign.exe" -c -P 16 4 "$work\signed.apk"
Invoke-ProbeBuild "$bin\java.exe" -jar $signer verify --verbose "$work\signed.apk"
Copy-Item -LiteralPath "$work\signed.apk" -Destination $apk -Force
Write-Host "Built test-only APK in $apk"
Write-Host "SHA256 $((Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash)"
