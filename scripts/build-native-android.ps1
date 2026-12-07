param([string]$SdkDirectory='D:/MCFUWUQI/.tools/android-sdk',[string]$JavaDirectory='D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk')
$ErrorActionPreference='Stop'
$project=Join-Path (Split-Path -Parent $PSScriptRoot) 'native-android'
$build=Join-Path $project 'build'
$tools=Join-Path $SdkDirectory 'build-tools/36.0.0'
$android=Join-Path $SdkDirectory 'platforms/android-36/android.jar'
New-Item -ItemType Directory -Path "$build/classes","$build/generated","$build/dex","$project/.signing" -Force | Out-Null
function Run-Tool([string]$Executable,[string[]]$Arguments) {
    $prior=$ErrorActionPreference;$ErrorActionPreference='Continue'
    try { & $Executable @Arguments; if($LASTEXITCODE -ne 0){throw "Build tool failed: $Executable ($LASTEXITCODE)"} } finally {$ErrorActionPreference=$prior}
}
Run-Tool "$tools/aapt2.exe" @('compile','--dir',"$project/app/src/main/res",'-o',"$build/resources.zip")
Run-Tool "$tools/aapt2.exe" @('link','-o',"$build/resources.apk",'--manifest',"$project/app/src/main/AndroidManifest.xml",'-I',$android,'--java',"$build/generated",'--auto-add-overlay',"$build/resources.zip")
$sources=@(Get-ChildItem "$project/app/src/main/java","$build/generated" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
$arguments=@('--release','17','-encoding','UTF-8','-classpath',"$android;$tools/core-lambda-stubs.jar",'-d',"$build/classes")+$sources
Run-Tool "$JavaDirectory/bin/javac.exe" $arguments
Run-Tool "$JavaDirectory/bin/jar.exe" @('cf',"$build/classes.jar",'-C',"$build/classes",'.')
Run-Tool "$JavaDirectory/bin/java.exe" @('-cp',"$tools/lib/d8.jar",'com.android.tools.r8.D8','--release','--min-api','26','--lib',$android,'--output',"$build/dex","$build/classes.jar")
Run-Tool 'node' @("$project/tools/package-apk.cjs")
Run-Tool "$tools/zipalign.exe" @('-f','-p','4',"$build/unsigned.apk","$build/aligned.apk")
$key="$project/.signing/release.jks"
$passwordFile="$project/.signing/password.txt"
if((Test-Path $key) -xor (Test-Path $passwordFile)){throw 'Incomplete signing identity; restore both files.'}
if(-not(Test-Path $key)){
    $random=New-Object byte[] 32;$rng=[Security.Cryptography.RandomNumberGenerator]::Create();try{$rng.GetBytes($random)}finally{$rng.Dispose()}
    [IO.File]::WriteAllText($passwordFile,[Convert]::ToBase64String($random),[Text.UTF8Encoding]::new($false))
    $env:NATIVE_AE_SIGNPASS=[IO.File]::ReadAllText($passwordFile)
    Run-Tool "$JavaDirectory/bin/keytool.exe" @('-genkeypair','-keystore',$key,'-storetype','JKS','-alias','native-ae','-keyalg','RSA','-keysize','3072','-validity','10000','-storepass:env','NATIVE_AE_SIGNPASS','-keypass:env','NATIVE_AE_SIGNPASS','-dname','CN=GTNH Native AE, OU=Android, O=GTNH Native AE','-noprompt')
}
$env:NATIVE_AE_SIGNPASS=[IO.File]::ReadAllText($passwordFile)
$output=Join-Path (Split-Path -Parent $PSScriptRoot) 'build/android-native'
New-Item -ItemType Directory -Path $output -Force | Out-Null
[xml]$manifest=Get-Content -LiteralPath "$project/app/src/main/AndroidManifest.xml" -Raw -Encoding UTF8
$version=$manifest.manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
$result="$output/gtnh-native-ae-$version.apk"
Run-Tool "$JavaDirectory/bin/java.exe" @('-jar',"$tools/lib/apksigner.jar",'sign','--ks',$key,'--ks-key-alias','native-ae','--ks-pass','env:NATIVE_AE_SIGNPASS','--key-pass','env:NATIVE_AE_SIGNPASS','--out',$result,"$build/aligned.apk")
Remove-Item Env:NATIVE_AE_SIGNPASS
Run-Tool "$JavaDirectory/bin/java.exe" @('-jar',"$tools/lib/apksigner.jar",'verify','--verbose','--print-certs',$result)
Run-Tool "$tools/zipalign.exe" @('-c','-p','4',$result)
$hash=(Get-FileHash -LiteralPath $result -Algorithm SHA256).Hash.ToLowerInvariant()
[IO.File]::WriteAllText("$result.sha256",$hash+'  '+[IO.Path]::GetFileName($result)+"`n")
Write-Output "Signed native APK: $result"
