param(
    [string]$EmulatorSerial = 'emulator-5554',
    [string]$AndroidSdkDirectory = (Join-Path $env:LOCALAPPDATA 'Android/Sdk')
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$shellRoot = Join-Path $projectRoot 'android-web-shell'
$adb = Join-Path $AndroidSdkDirectory 'platform-tools/adb.exe'
if (-not (Test-Path $adb)) { throw 'Android platform-tools are required.' }
# These tests clear the shell's saved servers, so they must only run on an emulator.
if ($EmulatorSerial -notmatch '^emulator-[0-9]+$') { throw 'Choose an isolated Android emulator, not a physical phone.' }
$qemu = & $adb -s $EmulatorSerial shell getprop ro.kernel.qemu
if ($LASTEXITCODE -ne 0 -or ($qemu -join '').Trim() -ne '1') { throw 'The selected device is not an Android emulator.' }
$booted = & $adb -s $EmulatorSerial shell getprop sys.boot_completed
if (($booted -join '').Trim() -ne '1') { throw 'Wait for the emulator to finish booting.' }

& (Join-Path $PSScriptRoot 'build-android-web-shell.ps1') -AndroidSdkDirectory $AndroidSdkDirectory `
    -Tasks @('assembleDebug', 'assembleDebugAndroidTest')
# Reset this isolated emulator's shell installation, including a previously installed release signature.
$installed = & $adb -s $EmulatorSerial shell pm list packages dev.gtnh.webshell
foreach ($package in @('dev.gtnh.webshell.test', 'dev.gtnh.webshell')) {
    if ($installed -contains "package:$package") {
        & $adb -s $EmulatorSerial uninstall $package
        if ($LASTEXITCODE -ne 0) { throw "Could not reset emulator package: $package" }
    }
}
& $adb -s $EmulatorSerial install -r (Join-Path $shellRoot 'app/build/outputs/apk/debug/app-debug.apk')
if ($LASTEXITCODE -ne 0) { throw 'Debug APK installation failed.' }
& $adb -s $EmulatorSerial install -r (Join-Path $shellRoot 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')
if ($LASTEXITCODE -ne 0) { throw 'Test APK installation failed.' }
$testOutput = & $adb -s $EmulatorSerial shell am instrument -w `
    'dev.gtnh.webshell.test/dev.gtnh.webshell.ShellSmokeInstrumentation'
$testOutput | Write-Output
$reportDirectory = Join-Path $projectRoot 'build/android/device-test'
New-Item -ItemType Directory -Force -Path $reportDirectory | Out-Null
$testOutput | Set-Content -LiteralPath (Join-Path $reportDirectory 'result.txt') -Encoding utf8
if (($testOutput -join "`n") -notmatch 'PASS: [0-9]+ device assertions') {
    throw 'Android device smoke tests failed. See build/android/device-test/result.txt.'
}
foreach ($image in @('01-first-launch.png', '02-webview.png', '03-servers.png', '04-connection-error.png', '05-https-certificate.png')) {
    & $adb -s $EmulatorSerial pull "/sdcard/Android/data/dev.gtnh.webshell/files/smoke-screenshots/$image" `
        (Join-Path $reportDirectory $image)
    if ($LASTEXITCODE -ne 0) { throw "Screenshot pull failed: $image" }
}
