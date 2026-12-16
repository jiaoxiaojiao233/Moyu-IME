$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
if (!$env:JAVA_HOME -or !(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))) {
    throw 'JAVA_HOME must point to JDK 17.'
}
$jdkRelease=Join-Path $env:JAVA_HOME 'release'
if (!(Test-Path -LiteralPath $jdkRelease) -or !(Get-Content -LiteralPath $jdkRelease | Select-String '^JAVA_VERSION="17(\.|\")')) {
    throw 'Release builds require JDK 17; update JAVA_HOME first.'
}
if (!(Test-Path "$HOME/.android/moyu/moyu.p12")) { throw 'Configure signing outside the checkout first.' }
$releaseTasks=@()
# Explicit paths keep the independent, locally included probe out of release tasks.
foreach($module in @('app','core','keyboard','ai','capture','overlay')) {
    $releaseTasks+=":${module}:clean"
}
foreach($module in @('app','core','keyboard','ai','capture','overlay')) {
    $releaseTasks+=":${module}:testDebugUnitTest"
    $releaseTasks+=":${module}:lintDebug"
}
$releaseTasks+=@(':app:assembleDebugAndroidTest',':app:assembleDebug',':app:assembleRelease',':app:inventory')
& .\gradlew.bat @releaseTasks '-PreleaseDir=release/alpha03'
if ($LASTEXITCODE) {throw 'Build failed'}
python tools/package_release.py --output release/alpha03
if ($LASTEXITCODE) {throw 'Verification or packaging failed'}
