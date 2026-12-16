param(
    [Parameter(Mandatory=$true)][ValidatePattern('^emulator-\d+$')][string]$Serial,
    [ValidateSet('ime','shizuku','projection','chain','scan','ocr','panel','qa','engine','keyboard','settings','touch','focus')][string]$Check='ime'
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
$stable='dev.moyu.ime/dev.moyu.keyboard.MoyuIme'
$rebind=$Check -eq 'ime' -and ((Invoke-EmulatorAdb shell getprop ro.build.version.sdk) -eq '35') -and ((Invoke-EmulatorAdb shell ime list -s) -contains $stable)
if($rebind){Invoke-EmulatorAdb shell ime set $stable} else {Invoke-EmulatorAdb shell ime set $ime}
Invoke-EmulatorAdb shell input keyevent KEYCODE_HOME
Start-Sleep 2
if($rebind){
    # On API 35 starting instrumentation can unbind the IME if it owns the test process.
    $worker=Start-Job -ArgumentList $Serial -ScriptBlock {
        param($device)
        & "$env:ANDROID_HOME/platform-tools/adb.exe" -s $device shell am instrument -w -e check ime dev.moyu.ime.debug.test/dev.moyu.checks.SmokeRunner
    }
    try{
        for($i=0;$i -lt 40;$i++){
            Start-Sleep -Milliseconds 250
            if((Invoke-EmulatorAdb shell dumpsys window) -match 'mCurrentFocus=.*dev.moyu.ime.debug/dev.moyu.app.TestEditor'){
                Invoke-EmulatorAdb shell ime set $ime
                break
            }
        }
        $result=Receive-Job -Job $worker -Wait
    }finally {Remove-Job -Job $worker -Force}
}else{
    $result=Invoke-EmulatorAdb shell am instrument -w -e check $Check dev.moyu.ime.debug.test/dev.moyu.checks.SmokeRunner
}
$result
if(!(($result -join ' ') -match 'INSTRUMENTATION_CODE: -1')){throw 'Smoke test failed'}
