#Requires -Version 7.0
[CmdletBinding()]
param([string]$Jdk,[string]$Sdk)
$ErrorActionPreference='Stop'
$android=Split-Path -Parent $PSScriptRoot
$root=Split-Path -Parent $android
if(!$Jdk){$Jdk=Join-Path $root 'runtime/android-jdk'}
if(!$Sdk){$Sdk=Join-Path $root 'runtime/android-sdk'}
$javac=Join-Path $Jdk 'bin/javac.exe'
$java=Join-Path $Jdk 'bin/java.exe'
$src=Join-Path $android 'app/src/main/java/cn/dermai/app'
$out=Join-Path $root 'runtime/unit-tests'
$cp="$(Join-Path $Sdk 'platforms/android-35/android.jar');$(Join-Path $android 'libs/onnxruntime-1.22.0.jar')"
New-Item -ItemType Directory -Path $out -Force | Out-Null
& $javac --release 8 -encoding UTF-8 -classpath $cp -d $out "$src/Triage.java" "$src/Vision.java" "$PSScriptRoot/TriageTest.java" "$PSScriptRoot/VisionTest.java"
if($LASTEXITCODE){throw "Cannot compile Android tests"}
foreach($case in 'TriageTest','cn.dermai.app.VisionTest'){
    & $java -cp "$out;$cp" $case
    if($LASTEXITCODE){throw "$case failed"}
}
