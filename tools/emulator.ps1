param(
    [Parameter(Mandatory=$true)][ValidatePattern('^emulator-\d+$')][string]$Serial,
    [ValidateSet('ime','shizuku','projection','chain','scan','ocr')][string]$Check='ime'
)
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
function Invoke-EmulatorAdb {
    & "$env:ANDROID_HOME/platform-tools/adb.exe" -s $Serial @args
    if($LASTEXITCODE){throw 'Emulator command failed'}
}
$name=(Invoke-EmulatorAdb emu avd name | Select-Object -First 1)
if($name -notmatch '^Moyu_API(35|36(\.1)?|37)$'){throw 'Use a dedicated empty Moyu_API35/36/37 AVD'}
$tasks=@(':app:assembleDebug',':app:assembleDebugAndroidTest',':app:inventory')
if($Check -in @('scan','ocr')){$tasks+='-PocrEmulator'}
& .\gradlew.bat @tasks
if($LASTEXITCODE){throw 'Assembly failed'}
$app=Get-Content release/artifacts.txt -Raw -Encoding utf8
Invoke-EmulatorAdb install -r "$app/outputs/apk/debug/app-debug.apk"
Invoke-EmulatorAdb install -r "$app/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
$ime='dev.moyu.ime.debug/dev.moyu.keyboard.MoyuIme'
Invoke-EmulatorAdb shell settings put secure show_ime_with_hard_keyboard 1
Invoke-EmulatorAdb shell ime enable $ime
Invoke-EmulatorAdb shell ime set $ime
Invoke-EmulatorAdb shell input keyevent KEYCODE_HOME
Start-Sleep 2
$result=Invoke-EmulatorAdb shell am instrument -w -e check $Check dev.moyu.ime.debug.test/dev.moyu.checks.SmokeRunner
$result
if($result -notmatch 'INSTRUMENTATION_CODE: -1' -and !(($result -join ' ') -match 'INSTRUMENTATION_CODE: -1')){throw 'Smoke test failed'}
