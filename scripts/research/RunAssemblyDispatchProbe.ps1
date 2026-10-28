param([string]$ModVersion = '0.9.41-assembly.1', [switch]$Early, [switch]$PreferCanonicalMclib, [switch]$StandardLine,
    [switch]$Production, [int]$Lines = 32, [int]$Crafts = 16, [string]$Recipe = 'Energy_Cluster', [switch]$Cpu, [switch]$Batch, [switch]$RemovalAudit, [switch]$AllRemovalAudit, [switch]$QuantumBlueprintAudit, [switch]$WirelessMultiWorldAudit, [switch]$WirelessConservationAudit, [switch]$WirelessBlueprintAudit, [switch]$DistributionAudit, [int]$DistributionStart = 0, [switch]$DistributionRegression, [switch]$ConcentrationAudit)
$ErrorActionPreference = 'Stop'
$probeRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$probePrism = 'D:/Game/PrismLauncher'
$probeGame = Join-Path $probePrism 'instances/modTest/.minecraft'
$probeMods = Join-Path $probeGame 'mods'
$probeJava = Join-Path $probePrism 'java/java-runtime-epsilon/bin'
$probeForge = Join-Path $probePrism 'libraries/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
$probeOutput = Join-Path $probeRoot ('build/verification/assembly-dispatch-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
$probeClasses = Join-Path $probeOutput 'classes'
$probeTemporary = Join-Path $probeMods 'assembly-dispatch-probe.jar'
$probeProduct = Join-Path $probeRoot ('build/libs/factoryautomation-' + $ModVersion + '.jar')
if (Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'javaw.exe'" | Where-Object { $_.CommandLine -like "*$probeGame*" }) { throw 'Test instance already running' }
if (Test-Path -LiteralPath $probeTemporary) { throw 'Temporary probe already exists' }
if (-not (Test-Path -LiteralPath $probeProduct)) { throw 'Build product missing' }
New-Item -ItemType Directory -Path $probeClasses -Force | Out-Null
$probeTestedProduct = Join-Path $probeOutput ('tested-' + [IO.Path]::GetFileName($probeProduct))
Copy-Item -LiteralPath $probeProduct -Destination $probeTestedProduct
Get-FileHash -LiteralPath $probeTestedProduct -Algorithm SHA256 | Format-List Algorithm,Hash | Out-String | Set-Content (Join-Path $probeOutput 'tested-product-sha256.txt')
$probeSources = Join-Path $probeOutput 'audit-sources'
New-Item -ItemType Directory -Path $probeSources -Force | Out-Null
foreach ($probeSource in @(
    'scripts/research/RunAssemblyDispatchProbe.ps1',
    'scripts/research/assembly-production.init.gradle',
    'scripts/research/assembly-production/AssemblyProductionProbe.java',
    'scripts/research/assembly-production/AssemblyDistributionAudit.java',
    'src/main/java/dev/gtnh/factoryautomation/assembly/AssemblyLineState.java',
    'src/main/java/dev/gtnh/factoryautomation/assembly/AssemblyRuntime.java',
    'src/main/java/dev/gtnh/factoryautomation/mixin/AccessorAssemblyLine.java',
    'src/main/java/dev/gtnh/factoryautomation/mixin/MixinAssemblyLineDispatch.java'
)) { Copy-Item -LiteralPath (Join-Path $probeRoot $probeSource) -Destination $probeSources }
$probeJar = Join-Path $probeOutput 'assembly-dispatch-probe.jar'
if ($Production) {
    $probeBuiltJar = Join-Path $probeRoot 'build/libs/assembly-production-probe.jar'
    if (-not (Test-Path -LiteralPath $probeBuiltJar)) { throw 'Build assemblyProductionJar first' }
    Copy-Item -LiteralPath $probeBuiltJar -Destination $probeJar
} else {
    & (Join-Path $probeJava 'javac.exe') --release 8 -encoding UTF-8 -cp $probeForge -d $probeClasses (Join-Path $PSScriptRoot 'AssemblyDispatchGameProbe.java')
    if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed' }
    & (Join-Path $probeJava 'jar.exe') --create --file $probeJar -C $probeClasses .
    if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed' }
}
# Reuse only the resolved JVM/classpath; no account data or credentials.
$probeLine = Get-Content -LiteralPath (Join-Path $probePrism 'logs/PrismLauncher-0.log') | Where-Object { $_ -match 'Debug: "-Duser.language=en.*org.prismlauncher.EntryPoint"' } | Select-Object -Last 1
if (-not $probeLine) { throw 'No resolved JVM classpath found' }
$probeCommand = [regex]::Match($probeLine, 'Debug: "(.*)" \(unknown:0\)').Groups[1].Value
if ($probeCommand.Contains('--accessToken')) { throw 'Unexpected credentials in JVM command' }
$probeArguments = $probeCommand.Split(' ', [StringSplitOptions]::RemoveEmptyEntries)
$probeArguments[$probeArguments.Length - 1] = 'com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread'
$probeArguments = @('-Dassembly.probe.output=' + $probeOutput) + $probeArguments + @('--username','AssemblyProbe','--uuid','00000000000000000000000000000073','--accessToken','0','--version','1.7.10','--gameDir',$probeGame,'--assetsDir',(Join-Path $probePrism 'assets'),'--assetIndex','1.7.10','--userProperties','{}','--userType','legacy','--tweakClass','cpw.mods.fml.common.launcher.FMLTweaker','--width','960','--height','540')
if ($Early) { $probeArguments = @('-Dassembly.probe.early=true') + $probeArguments }
if ($PreferCanonicalMclib) { $probeArguments = @('-Dassembly.probe.preferCanonicalMclib=true') + $probeArguments }
if ($Production) { $probeArguments = @("-Dassembly.probe.lines=$Lines", "-Dassembly.probe.crafts=$Crafts", "-Dassembly.probe.recipe=$Recipe") + $probeArguments }
if ($Cpu) { $probeArguments = @('-Dassembly.probe.cpu=true') + $probeArguments }
if ($Batch) { $probeArguments = @('-Dassembly.probe.batch=true') + $probeArguments }
if ($StandardLine) {
    if (-not $Production) { throw 'Ordinary assembly line production requires the production probe' }
    if ($RemovalAudit -or $AllRemovalAudit) { throw 'Pipeline stage removal audits require an advanced assembly line' }
    $probeArguments = @('-Dassembly.probe.standardLine=true') + $probeArguments
}
if ($RemovalAudit) { $probeArguments = @('-Dassembly.probe.removalAudit=true') + $probeArguments }
if ($AllRemovalAudit) { $probeArguments = @('-Dassembly.probe.allRemovalAudit=true') + $probeArguments }
if ($QuantumBlueprintAudit) {
    if (-not $Production) { throw 'Quantum blueprint audit requires the production probe' }
    $probeArguments = @('-Dassembly.probe.quantumBlueprintAudit=true') + $probeArguments
}
if ($WirelessMultiWorldAudit) {
    if (-not $Production) { throw 'Wireless multiworld audit requires the production probe' }
    $probeArguments = @('-Dassembly.probe.wirelessMultiWorldAudit=true') + $probeArguments
}
if ($WirelessConservationAudit) {
    if (-not $Production) { throw 'Wireless conservation audit requires the production probe' }
    $probeArguments = @('-Dassembly.probe.wirelessConservationAudit=true') + $probeArguments
}
if ($WirelessBlueprintAudit) {
    if (-not $Production) { throw 'Wireless blueprint audit requires the production probe' }
    $probeArguments = @('-Dassembly.probe.wirelessBlueprintAudit=true') + $probeArguments
}
if ($DistributionAudit) {
    $probeExpectedLines = if ($ConcentrationAudit) { 32 } else { 2 }
    if (-not $Production -or -not $Cpu -or $StandardLine -or $Lines -ne $probeExpectedLines) {
        throw "Distribution audit requires -Production -Cpu -Lines $probeExpectedLines and advanced assembly lines"
    }
    $probeArguments = @('-Dassembly.probe.distributionAudit=true', "-Dassembly.probe.distributionStart=$DistributionStart") + $probeArguments
}
if ($ConcentrationAudit) {
    if (-not $DistributionAudit) { throw 'Concentration audit requires -DistributionAudit' }
    $probeArguments = @('-Dassembly.probe.concentrationAudit=true') + $probeArguments
}
if ($DistributionRegression) {
    if (-not $DistributionAudit) { throw 'Distribution regression requires -DistributionAudit' }
    $probeArguments = @('-Dassembly.probe.distributionRegression=true') + $probeArguments
}
$probeBackup = Join-Path $probeOutput 'previous-mods'
New-Item -ItemType Directory -Path $probeBackup -Force | Out-Null
foreach ($probeOld in Get-ChildItem -LiteralPath $probeMods -Filter 'factoryautomation-*.jar') {
    if (-not $probeOld.FullName.StartsWith([IO.Path]::GetFullPath($probeMods), [StringComparison]::OrdinalIgnoreCase)) { throw 'Unexpected backup path' }
    Move-Item -LiteralPath $probeOld.FullName -Destination $probeBackup
}
$probeInstalled = Join-Path $probeMods ([IO.Path]::GetFileName($probeProduct))
$probeProcess = $null
$probeTstConfig = Join-Path $probeGame 'config/TwistSpaceTechnology.cfg'
$probeOriginalTstConfig = $null
try {
    if ($Production) {
        $probeOriginalTstConfig = [IO.File]::ReadAllBytes($probeTstConfig)
        [IO.File]::WriteAllBytes((Join-Path $probeOutput 'TwistSpaceTechnology.cfg.original'), $probeOriginalTstConfig)
        $probeTstText = [IO.File]::ReadAllText($probeTstConfig).Replace('B:Enable_MegaCraftingCenter=true', 'B:Enable_MegaCraftingCenter=false')
        [IO.File]::WriteAllText($probeTstConfig, $probeTstText)
        'Temporary test-only configuration: TST Mega Crafting Center disabled to avoid its null-recipe startup failure; original bytes restored in finally.' | Set-Content (Join-Path $probeOutput 'test-configuration.txt')
    }
    Copy-Item -LiteralPath $probeTestedProduct -Destination $probeInstalled
    Copy-Item -LiteralPath $probeJar -Destination $probeTemporary
    $probeProcess = Start-Process -FilePath (Join-Path $probeJava 'java.exe') -ArgumentList $probeArguments -WorkingDirectory $probeGame -WindowStyle Hidden -RedirectStandardOutput (Join-Path $probeOutput 'stdout.log') -RedirectStandardError (Join-Path $probeOutput 'stderr.log') -PassThru
    Write-Output "PROBE_PROCESS=$($probeProcess.Id)"
    Write-Output "PROBE_OUTPUT=$probeOutput"
    $probeDeadline = (Get-Date).AddMinutes(20)
    while (-not $probeProcess.HasExited) {
        if ((Get-Date) -gt $probeDeadline) { Stop-Process -Id $probeProcess.Id; throw 'Probe exceeded twenty minutes' }
        Start-Sleep -Seconds 2
        $probeProcess.Refresh()
    }
    if (-not (Test-Path -LiteralPath (Join-Path $probeOutput 'complete.txt'))) { throw "Game smoke probe failed: $probeOutput" }
    Get-Content -LiteralPath (Join-Path $probeOutput 'complete.txt')
} finally {
    if ($null -ne $probeProcess -and -not $probeProcess.HasExited) { Stop-Process -Id $probeProcess.Id }
    if ($null -ne $probeProcess) { $probeProcess.WaitForExit(30000) | Out-Null }
    $probeRetired = Join-Path $probeOutput 'retired-runtime'
    New-Item -ItemType Directory -Path $probeRetired -Force | Out-Null
    if (Test-Path -LiteralPath $probeTemporary) { Move-Item -LiteralPath $probeTemporary -Destination $probeRetired }
    if (Test-Path -LiteralPath $probeInstalled) { Move-Item -LiteralPath $probeInstalled -Destination $probeRetired }
    foreach ($probeOld in Get-ChildItem -LiteralPath $probeBackup -Filter '*.jar') { Move-Item -LiteralPath $probeOld.FullName -Destination $probeMods }
    if ($null -ne $probeOriginalTstConfig) { [IO.File]::WriteAllBytes($probeTstConfig, $probeOriginalTstConfig) }
}
