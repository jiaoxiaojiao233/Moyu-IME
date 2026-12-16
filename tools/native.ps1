$ErrorActionPreference='Stop'
$root=if($env:MOYU_NATIVE){$env:MOYU_NATIVE}else{Join-Path $HOME 'moyu-native-83fa8845'}
$src=Join-Path $root 'jni'
$build=Join-Path $root 'out'
$cmakeRoot=Join-Path $env:ANDROID_HOME 'cmake/3.22.1/bin'
$ndk=Join-Path $env:ANDROID_HOME 'ndk/28.2.13676358'
$sourceFile=Join-Path $src 'librime_jni/rime_jni.cc'
if(!(Test-Path $sourceFile)){throw 'Run python tools/upstream.py --native first'}
$cc=[IO.File]::ReadAllText($sourceFile) -replace '(?m)^.*rime_require_module_(lua|octagram|predict)\(\);.*$', ''
[IO.File]::WriteAllText($sourceFile,$cc)
[IO.File]::WriteAllText((Join-Path $src 'cmake/Rime.cmake'),"option(BUILD_TEST `"`" OFF)
option(BUILD_STATIC `"`" ON)
add_subdirectory(librime)
target_compile_options(rime-static PRIVATE -Wno-error=deprecated-declarations)
")
& "$cmakeRoot/cmake.exe" -S $src -B $build -G Ninja "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" "-DCMAKE_MAKE_PROGRAM=$cmakeRoot/ninja.exe" '-DANDROID_ABI=arm64-v8a' '-DANDROID_PLATFORM=android-35' '-DCMAKE_BUILD_TYPE=Release'
if ($LASTEXITCODE) {throw 'Configuration failed'}
& "$cmakeRoot/cmake.exe" --build $build --target rime_jni --parallel 8
if ($LASTEXITCODE) {throw 'Native build failed'}
& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe" -o "$build/librime_jni.so" "$build/librime_jni/librime_jni.so"
if ($LASTEXITCODE) {throw 'Strip failed'}
Get-FileHash "$build/librime_jni.so"
