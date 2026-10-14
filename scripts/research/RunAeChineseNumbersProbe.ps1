param()
$ErrorActionPreference = 'Stop'
$probeRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$probePrism = 'D:/Game/PrismLauncher'
$probeGame = Join-Path $probePrism 'instances/modTest/.minecraft'
$probeMods = Join-Path $probeGame 'mods'
$probeJava = Join-Path $probePrism 'java/java-runtime-epsilon/bin'
$probeForge = Join-Path $probePrism 'libraries/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
$probeLwjgl = 'C:/Users/MSI-NB/.gradle/caches/modules-2/files-2.1/org.lwjgl.lwjgl/lwjgl/2.9.4-nightly-20150209/697517568c68e78ae0b4544145af031c81082dfe/lwjgl-2.9.4-nightly-20150209.jar'
$probeOutput = Join-Path $probeRoot ('build/verification/ae-chinese-numbers-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
$probeClasses = Join-Path $probeOutput 'classes'
$probeProduct = Join-Path $probeRoot 'build/libs/ae-chinese-numbers-0.1.0.jar'
$probeTemporary = Join-Path $probeMods 'ae-chinese-numbers-probe.jar'
$probeInstalled = Join-Path $probeMods 'ae-chinese-numbers-0.1.0.jar'
if (Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'javaw.exe'" | Where-Object { $_.CommandLine -like "*$probeGame*" }) { throw 'Test instance is already running' }
if (Test-Path -LiteralPath $probeTemporary) { throw 'Temporary probe already exists' }
if (Get-ChildItem -LiteralPath $probeMods -Filter 'ae-chinese-numbers-*.jar') { throw 'Existing Chinese number mod in test copy; review before replacing' }
if (-not (Test-Path -LiteralPath $probeProduct)) { throw 'Build the client mod first' }
New-Item -ItemType Directory -Path $probeClasses -Force | Out-Null
& (Join-Path $probeJava 'javac.exe') --release 8 -encoding UTF-8 -cp "$probeForge;$probeLwjgl" -d $probeClasses (Join-Path $PSScriptRoot 'AeChineseNumbersGameProbe.java')
if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed' }
$probeJar = Join-Path $probeOutput 'ae-chinese-numbers-probe.jar'
& (Join-Path $probeJava 'jar.exe') --create --file $probeJar -C $probeClasses .
if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed' }
# Read only the already-resolved JVM/classpath line; never use launcher account data.
$probeLine = Get-Content -LiteralPath (Join-Path $probePrism 'logs/PrismLauncher-0.log') | Where-Object { $_ -match 'Debug: "-Duser.language=en.*org.prismlauncher.EntryPoint"' } | Select-Object -Last 1
if (-not $probeLine) { throw 'No previous test launch classpath found' }
$probeCommand = [regex]::Match($probeLine, 'Debug: "(.*)" \(unknown:0\)').Groups[1].Value
if ($probeCommand.Contains('--accessToken')) { throw 'Unexpected credentials in JVM command' }
$probeArguments = $probeCommand.Split(' ', [StringSplitOptions]::RemoveEmptyEntries)
$probeArguments[$probeArguments.Length - 1] = 'com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread'
$probeArguments = @('-Daechinesenumbers.probe.output=' + $probeOutput) + $probeArguments + @('--username','AeNumbersProbe','--uuid','00000000000000000000000000000072','--accessToken','0','--version','1.7.10','--gameDir',$probeGame,'--assetsDir',(Join-Path $probePrism 'assets'),'--assetIndex','1.7.10','--userProperties','{}','--userType','legacy','--tweakClass','cpw.mods.fml.common.launcher.FMLTweaker','--width','960','--height','540')
Copy-Item -LiteralPath $probeProduct -Destination $probeInstalled
Copy-Item -LiteralPath $probeJar -Destination $probeTemporary
$probeProcess = $null
try {
    $probeProcess = Start-Process -FilePath (Join-Path $probeJava 'java.exe') -ArgumentList $probeArguments -WorkingDirectory $probeGame -WindowStyle Hidden -RedirectStandardOutput (Join-Path $probeOutput 'stdout.log') -RedirectStandardError (Join-Path $probeOutput 'stderr.log') -PassThru
    Write-Output "PROBE_PROCESS=$($probeProcess.Id)"
    Write-Output "PROBE_OUTPUT=$probeOutput"
    $probeDeadline = (Get-Date).AddMinutes(6)
    while (-not $probeProcess.HasExited) {
        if ((Get-Date) -gt $probeDeadline) { Stop-Process -Id $probeProcess.Id; throw 'Probe exceeded six minutes' }
        Start-Sleep -Seconds 2
        $probeProcess.Refresh()
    }
    if (-not (Test-Path -LiteralPath (Join-Path $probeOutput 'complete.txt'))) { throw "Game probe failed; inspect $probeOutput" }
    Get-Content -LiteralPath (Join-Path $probeOutput 'complete.txt')
} finally {
    if ($null -ne $probeProcess -and -not $probeProcess.HasExited) { Stop-Process -Id $probeProcess.Id }
    Remove-Item -LiteralPath $probeTemporary -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $probeInstalled -ErrorAction SilentlyContinue
}
