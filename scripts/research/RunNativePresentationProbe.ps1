param([string]$ModVersion = '0.9.10-web-upload.1', [switch]$RecipeCategories)
$ErrorActionPreference = 'Stop'
$probeRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$probePrism = 'D:/Game/PrismLauncher'
$probeGame = Join-Path $probePrism 'instances/modTest/.minecraft'
$probeMods = Join-Path $probeGame 'mods'
$probeJava = Join-Path $probePrism 'java/java-runtime-epsilon/bin'
$probeForge = Join-Path $probePrism 'libraries/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
$probeOutput = Join-Path $probeRoot ('build/verification/native-presentation-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
$probeClasses = Join-Path $probeOutput 'classes'
New-Item -ItemType Directory -Path $probeClasses -Force | Out-Null
& (Join-Path $probeJava 'javac.exe') --release 8 -cp $probeForge -d $probeClasses (Join-Path $PSScriptRoot 'NativePresentationGameProbe.java')
if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed' }
$probeJar = Join-Path $probeOutput 'presentation-render-probe.jar'
& (Join-Path $probeJava 'jar.exe') --create --file $probeJar -C $probeClasses .
if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed' }
$probeProduct = Join-Path $probeRoot ('build/libs/factoryautomation-' + $ModVersion + '.jar')
if (-not (Test-Path -LiteralPath $probeProduct)) { throw "Build product missing: $probeProduct" }
$probeBackup = Join-Path $probeGame ('factoryautomation-mod-backups/native-presentations-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $probeBackup -Force | Out-Null
foreach ($probeOld in Get-ChildItem -LiteralPath $probeMods -Filter 'factoryautomation-*.jar') {
    if (-not $probeOld.FullName.StartsWith([IO.Path]::GetFullPath($probeMods), [StringComparison]::OrdinalIgnoreCase)) { throw 'Unexpected backup path' }
    Move-Item -LiteralPath $probeOld.FullName -Destination $probeBackup
}
Copy-Item -LiteralPath $probeProduct -Destination $probeMods
Copy-Item -LiteralPath $probeJar -Destination $probeMods
# Reuse the test instance's already resolved JVM/classpath; no saved account data or tokens are read.
$probeLog = Get-Content -LiteralPath (Join-Path $probePrism 'logs/PrismLauncher-0.log')
$probeLine = $probeLog | Where-Object { $_ -match 'Debug: "-Duser.language=en.*org.prismlauncher.EntryPoint"' } | Select-Object -Last 1
if (-not $probeLine) { throw 'No existing test launch classpath found' }
$probeCommand = [regex]::Match($probeLine, 'Debug: "(.*)" \(unknown:0\)').Groups[1].Value
if ($probeCommand.Contains('--accessToken')) { throw 'Unexpected game credentials in JVM command' }
$probeArguments = $probeCommand.Split(' ', [StringSplitOptions]::RemoveEmptyEntries)
$probeArguments[$probeArguments.Length-1] = 'com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread'
$probeArguments = @('-Dpresentation.probe.output=' + $probeOutput) + $probeArguments + @('--username','WebIconProbe','--uuid','00000000000000000000000000000071','--accessToken','0','--version','1.7.10','--gameDir',$probeGame,'--assetsDir',(Join-Path $probePrism 'assets'),'--assetIndex','1.7.10','--userProperties','{}','--userType','legacy','--tweakClass','cpw.mods.fml.common.launcher.FMLTweaker','--width','960','--height','540')
if ($RecipeCategories) { $probeArguments = @('-Dpresentation.probe.categories=true') + $probeArguments }
$probeProcess = Start-Process -FilePath (Join-Path $probeJava 'java.exe') -ArgumentList $probeArguments -WorkingDirectory $probeGame -WindowStyle Hidden -RedirectStandardOutput (Join-Path $probeOutput 'stdout.log') -RedirectStandardError (Join-Path $probeOutput 'stderr.log') -PassThru
Write-Output "PROBE_PROCESS=$($probeProcess.Id)"
Write-Output "PROBE_OUTPUT=$probeOutput"
Write-Output "PROBE_TEMP_MOD=$(Join-Path $probeMods 'presentation-render-probe.jar')"
