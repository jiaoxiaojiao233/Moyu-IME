$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
if (!(Test-Path "$HOME/.android/moyu/moyu.p12")) { throw 'Configure signing outside the checkout first.' }
& .\gradlew.bat clean testDebugUnitTest lintDebug :app:assembleDebugAndroidTest :app:assembleDebug :app:assembleRelease :app:inventory
if ($LASTEXITCODE) {throw 'Build failed'}
python tools/package_release.py
if ($LASTEXITCODE) {throw 'Verification or packaging failed'}
