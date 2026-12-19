# Windows host. See README.md for pinned source archives and install directories.
param(
    [ValidateSet('arm64-v8a','x86_64')][string[]]$Abi = @('x86_64','arm64-v8a'),
    [ValidateRange(1,24)][int]$Jobs = 12
)
$ErrorActionPreference = 'Stop'
$android = Split-Path -Parent $PSScriptRoot
$base = Join-Path (Split-Path -Parent $android) 'runtime/llm-dev'
$llama = Join-Path $base 'llama.cpp-b13171'
$ndk = Join-Path $base 'android-ndk-r28c'
$cmake = Join-Path $base 'cmake/bin/cmake.exe'
$ninja = Join-Path $base 'cmake/bin/ninja.exe'
$readelf = Join-Path $ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe'

foreach ($arch in $Abi) {
    $build = Join-Path $base "out-$arch"
    $destination = Join-Path $android "app/src/main/jniLibs/$arch"
    $lib = Join-Path $build 'libdermai_llm.so'
    $argsCmake = @('-S',$PSScriptRoot,'-B',$build,'-G','Ninja',
        "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake",
        "-DCMAKE_MAKE_PROGRAM=$ninja", "-DLLAMA_DIR:PATH=$llama",
        "-DANDROID_ABI=$arch",'-DANDROID_PLATFORM=android-26','-DANDROID_STL=c++_static',
        '-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON','-DCMAKE_BUILD_TYPE=Release')
    & $cmake @argsCmake
    if ($LASTEXITCODE -ne 0) { throw "CMake configure failed for $arch" }
    & $cmake --build $build --parallel $Jobs --target dermai_llm
    if ($LASTEXITCODE -ne 0) { throw "Build failed for $arch" }

    $info = & $readelf -l -W $lib
    $loads = @($info | Where-Object {$_ -match '^\s*LOAD\s'})
    if (!$loads.Count -or ($loads | Where-Object { $_ -notmatch '0x4000\s*$' })) {
        throw "Invalid ELF load alignment for $arch"
    }
    $syms = & $readelf --dyn-syms -W $lib
    foreach ($entry in 'infer','release') {
        if (!($syms -match "Java_cn_dermai_app_NativeLlm_$entry")) { throw "Missing JNI function $entry" }
    }
    New-Item -ItemType Directory -Force -Path $destination | Out-Null
    Copy-Item -LiteralPath $lib -Destination $destination -Force
    Get-FileHash -LiteralPath $lib -Algorithm SHA256 | Format-List
}
