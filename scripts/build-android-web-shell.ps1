param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [string]$AndroidSdkDirectory = (Join-Path $env:LOCALAPPDATA 'Android/Sdk'),
    [string[]]$Tasks = @('testDebugUnitTest', 'lintRelease', 'assembleRelease')
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$shellRoot = Join-Path $projectRoot 'android-web-shell'
$javaExecutable = Join-Path $JavaDirectory 'bin/java.exe'
if (-not (Test-Path -LiteralPath $javaExecutable)) { throw "Java executable not found: $javaExecutable" }
if (-not (Test-Path -LiteralPath (Join-Path $AndroidSdkDirectory 'platforms/android-36/android.jar'))) {
    throw 'Install Android SDK platform 36, build-tools 36.0.0 and platform-tools before building.'
}

# The distribution key is local and reusable. Never sign a release with the debug key.
$signingDirectory = Join-Path $shellRoot '.signing'
$keyFile = Join-Path $signingDirectory 'release.jks'
$propertiesFile = Join-Path $shellRoot 'signing.properties'
if ((Test-Path $keyFile) -xor (Test-Path $propertiesFile)) {
    throw 'Incomplete release signing identity. Restore BOTH .signing/release.jks and signing.properties from backup.'
}

$previousJava = $env:JAVA_HOME
$previousSdk = $env:ANDROID_HOME
$previousPath = $env:PATH
$previousKeyPassword = $env:WEB_SHELL_KEY_PASSWORD
try {
    $env:JAVA_HOME = $JavaDirectory
    $env:ANDROID_HOME = $AndroidSdkDirectory
    $env:PATH = "$(Join-Path $JavaDirectory 'bin');$previousPath"
    $sdkProperty = $AndroidSdkDirectory.Replace('\', '/').Replace(':', '\:')
    [System.IO.File]::WriteAllText((Join-Path $shellRoot 'local.properties'), "sdk.dir=$sdkProperty`n",
        [System.Text.UTF8Encoding]::new($false))
    if (-not (Test-Path $keyFile)) {
        New-Item -ItemType Directory -Force -Path $signingDirectory | Out-Null
        $randomBytes = [byte[]]::new(32)
        $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $random.GetBytes($randomBytes) } finally { $random.Dispose() }
        $password = [Convert]::ToBase64String($randomBytes)
        $env:WEB_SHELL_KEY_PASSWORD = $password
        & (Join-Path $JavaDirectory 'bin/keytool.exe') -genkeypair -keystore $keyFile -storetype JKS `
            -alias web-shell -keyalg RSA -keysize 3072 -validity 10000 `
            -storepass:env WEB_SHELL_KEY_PASSWORD -keypass:env WEB_SHELL_KEY_PASSWORD `
            -dname 'CN=GTNH Web Shell, OU=Distribution, O=GTNH Web Shell' -noprompt
        if ($LASTEXITCODE -ne 0) { throw "Release key generation failed: $LASTEXITCODE" }
        [System.IO.File]::WriteAllText($propertiesFile,
            "storeFile=.signing/release.jks`nstorePassword=$password`nkeyAlias=web-shell`nkeyPassword=$password`n",
            [System.Text.UTF8Encoding]::new($false))
    }
    & (Join-Path $shellRoot 'gradlew.bat') -p $shellRoot @Tasks --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Android build failed: $LASTEXITCODE" }

    if ($Tasks -contains 'assembleRelease') {
        $apk = Join-Path $shellRoot 'app/build/outputs/apk/release/app-release.apk'
        if (-not (Test-Path -LiteralPath $apk)) { throw 'Signed release APK was not produced.' }
        $verification = & (Join-Path $AndroidSdkDirectory 'build-tools/36.0.0/apksigner.bat') verify --verbose $apk
        $verification | Write-Output
        if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
        $metadata = Get-Content (Join-Path (Split-Path $apk) 'output-metadata.json') -Raw | ConvertFrom-Json
        $version = $metadata.elements[0].versionName
        $outputDirectory = Join-Path $projectRoot 'build/android'
        New-Item -ItemType Directory -Force -Path $outputDirectory | Out-Null
        $outputApk = Join-Path $outputDirectory "gtnh-web-shell-$version.apk"
        Copy-Item -LiteralPath $apk -Destination $outputApk -Force
        $hash = (Get-FileHash -LiteralPath $outputApk -Algorithm SHA256).Hash.ToLowerInvariant()
        [System.IO.File]::WriteAllText("$outputApk.sha256", "$hash  $(Split-Path $outputApk -Leaf)`n")
        Write-Output "Signed APK: $outputApk"
        Write-Output 'Keep .signing/release.jks and signing.properties together for future updates.'
    }
} finally {
    $env:JAVA_HOME = $previousJava
    $env:ANDROID_HOME = $previousSdk
    $env:PATH = $previousPath
    $env:WEB_SHELL_KEY_PASSWORD = $previousKeyPassword
}
