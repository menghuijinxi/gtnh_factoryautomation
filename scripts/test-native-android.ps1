param([switch]$AllAnimations,[string]$AnimationIdentity='')
$ErrorActionPreference='Stop'
if($AnimationIdentity -and -not $AllAnimations){throw 'AnimationIdentity requires AllAnimations.'}
$project=Join-Path (Split-Path -Parent $PSScriptRoot) 'native-android'
$build="$project/build/device-tests"
$sdk='D:/MCFUWUQI/.tools/android-sdk'
$tools="$sdk/build-tools/36.0.0"
$java='D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk/bin'
$adb="$sdk/platform-tools/adb.exe"
$serial='emulator-5556'
New-Item -ItemType Directory -Path "$build/classes","$build/dex" -Force | Out-Null
function Run-Tool([string]$Executable,[string[]]$Arguments){$prior=$ErrorActionPreference;$ErrorActionPreference='Continue';try{& $Executable @Arguments;if($LASTEXITCODE -ne 0){throw "Test tool failed: $Executable ($LASTEXITCODE)"}}finally{$ErrorActionPreference=$prior}}
Run-Tool "$tools/aapt2.exe" @('link','-o',"$build/tests-unsigned.apk",'--manifest',"$project/app/src/androidTest/AndroidManifest.xml",'-I',"$sdk/platforms/android-36/android.jar")
Run-Tool "$java/javac.exe" (@('--release','17','-encoding','UTF-8','-classpath',"$sdk/platforms/android-36/android.jar;$project/build/classes",'-d',"$build/classes")+@(Get-ChildItem "$project/app/src/androidTest/java" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName))
Run-Tool "$java/jar.exe" @('cf',"$build/tests.jar",'-C',"$build/classes",'.')
Run-Tool "$java/java.exe" @('-cp',"$tools/lib/d8.jar",'com.android.tools.r8.D8','--release','--min-api','26','--lib',"$sdk/platforms/android-36/android.jar",'--classpath',"$project/build/classes.jar",'--output',"$build/dex","$build/tests.jar")
Run-Tool "$java/jar.exe" @('uf',"$build/tests-unsigned.apk",'-C',"$build/dex",'classes.dex')
$env:NATIVE_AE_SIGNPASS=[IO.File]::ReadAllText("$project/.signing/password.txt")
Run-Tool "$java/java.exe" @('-jar',"$tools/lib/apksigner.jar",'sign','--ks',"$project/.signing/release.jks",'--ks-key-alias','native-ae','--ks-pass','env:NATIVE_AE_SIGNPASS','--key-pass','env:NATIVE_AE_SIGNPASS','--out',"$build/tests.apk","$build/tests-unsigned.apk")
Remove-Item Env:NATIVE_AE_SIGNPASS
[xml]$manifest=Get-Content -LiteralPath "$project/app/src/main/AndroidManifest.xml" -Raw -Encoding UTF8
$version=$manifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
Run-Tool $adb @('-s',$serial,'install','-r',"$project/../build/android-native/gtnh-native-ae-$version.apk")
Run-Tool $adb @('-s',$serial,'install','-r',"$build/tests.apk")
$runner=if($AllAnimations){'dev.gtnh.nativeae.AllAnimationAudit'}else{'dev.gtnh.nativeae.NativeSmoke'}
$instrumentationArguments=@('-s',$serial,'shell','am','instrument','-w')
if($AnimationIdentity){$instrumentationArguments+=@('-e','only',$AnimationIdentity)}
$instrumentationArguments+="dev.gtnh.nativeae.tests/$runner"
$instrumentation=@(& $adb @instrumentationArguments)
$instrumentation | Write-Output
if($LASTEXITCODE -ne 0 -or -not($instrumentation -match '^INSTRUMENTATION_RESULT: result=PASS$')){throw 'Native instrumentation checks did not pass.'}
