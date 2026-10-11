param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [string]$ServerHost = 'vat-n68.mutong1.com'
)

$ErrorActionPreference = 'Stop'
if ($ServerHost -notmatch '^[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?$') {
    throw 'ServerHost must be a DNS hostname without a port.'
}
$projectRoot = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $projectRoot 'build/libs/singleport-http-probe-0.3.0.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw 'Build the mod with scripts/build-port-probe.ps1 first.' }
$keytool = Join-Path $JavaDirectory 'bin/keytool.exe'
if (-not (Test-Path -LiteralPath $keytool)) { throw "keytool not found: $keytool" }
$bundle = Join-Path $projectRoot 'build/https-probe-test'
$mods = Join-Path $bundle 'mods'
$config = Join-Path $bundle 'config'
New-Item -ItemType Directory -Path $mods, $config -Force | Out-Null
$keys = Join-Path $config 'singleporthttpprobe-tls.p12'
$certificate = Join-Path $projectRoot 'build/libs/singleport-https-test-certificate.pem'
if (-not (Test-Path -LiteralPath $keys)) {
    & $keytool -genkeypair -alias probe-test -keyalg RSA -keysize 2048 -sigalg SHA256withRSA `
        -dname "CN=$ServerHost" -ext "SAN=dns:$ServerHost,dns:localhost,ip:127.0.0.1" `
        -validity 30 -storetype PKCS12 -keystore $keys -storepass probe-only-test -keypass probe-only-test -noprompt
    if ($LASTEXITCODE -ne 0) { throw 'Test certificate generation failed.' }
}
& $keytool -exportcert -rfc -alias probe-test -keystore $keys -storepass probe-only-test -file $certificate
if ($LASTEXITCODE -ne 0) { throw 'Public test certificate export failed.' }
Copy-Item -LiteralPath $jar -Destination $mods -Force
@'
# Temporary self-signed certificate for transport testing only. No account/AE login.
tls {
    B:enabled=true
    S:keyStoreFile=config/singleporthttpprobe-tls.p12
    S:keyStorePassword=probe-only-test
}
'@ | Set-Content -LiteralPath (Join-Path $config 'singleporthttpprobe-tls.cfg') -Encoding utf8NoBOM
@"
同端口 HTTPS 测试包 0.3.0

停止服务器并移出旧的 singleporthttpprobe JAR，然后把 mods/ 和 config/ 中的文件上传到游戏根目录对应文件夹并启动。
不覆盖现有 singleporthttpprobe.cfg，也不修改端口。
测试地址：https://${ServerHost}:21134/api/v1/status
浏览器会提示自签证书，测试页面可以临时继续访问；不导入系统信任库。
此证书与其私钥仅用于探测公网 TLS/HTTP，不用于微软登录或 AE 权限操作。
详细步骤：docs/Single-Port-HTTP-Probe.md
"@ | Set-Content -LiteralPath (Join-Path $bundle '安装说明.txt') -Encoding utf8NoBOM
$archive = Join-Path $projectRoot 'build/libs/singleport-https-test-0.3.0.zip'
Compress-Archive -LiteralPath (Join-Path $bundle 'mods'), (Join-Path $bundle 'config'), (Join-Path $bundle '安装说明.txt') -DestinationPath $archive -Force
Write-Output "HTTPS transport test bundle: $archive"
Write-Output "Public certificate for explicit curl --cacert verification: $certificate"
