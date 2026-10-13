param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [string]$PrismDirectory = 'D:/Game/PrismLauncher',
    [string[]]$JarPaths = @()
)

$ErrorActionPreference = 'Stop'
$researchRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$researchOutput = Join-Path $researchRoot 'build/verification/native-render-research'
$researchCache = Join-Path $env:USERPROFILE '.gradle/caches/modules-2/files-2.1'
$researchForge = Join-Path $PrismDirectory 'libraries/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
$researchAsm = @(Get-ChildItem (Join-Path $researchCache 'org.ow2.asm') -Recurse -Filter '*9.10.1.jar' | ForEach-Object FullName)
$researchLaunch = Get-ChildItem (Join-Path $researchCache 'net.minecraft/launchwrapper/1.12') -Recurse -Filter '*.jar' | Select-Object -First 1 -ExpandProperty FullName
$researchJava = Join-Path $JavaDirectory 'bin/java.exe'
$researchSource = Join-Path $researchRoot 'scripts/research/NativeRenderSideProbe.java'
if ($researchAsm.Count -lt 2) { throw 'ASM 9.10.1 is not cached; run the normal project build first.' }
foreach ($required in @($researchForge, $researchLaunch, $researchJava, $researchSource)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing research dependency: $required" }
}
if ($JarPaths.Count -eq 0) {
    # Test fixtures, not a production compatibility list. Arbitrary JARs can be passed with -JarPaths.
    $researchMods = Join-Path $PrismDirectory 'instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods'
    $JarPaths = @(
        (Join-Path $researchMods 'industrialcraft-2-2.2.828-experimental.jar'),
        (Join-Path $researchMods 'gregtech-5.09.54.183.jar'),
        (Join-Path $researchMods 'appliedenergistics2-rv3-beta-1073-GTNH.jar'),
        (Join-Path $researchRoot 'build/rfg/recompiled_minecraft-1.7.10.jar')
    )
}
foreach ($researchJar in $JarPaths) {
    if (-not (Test-Path -LiteralPath $researchJar -PathType Leaf)) { throw "Missing input JAR: $researchJar" }
}
New-Item -ItemType Directory -Path $researchOutput -Force | Out-Null
$researchClasspath = (@($researchAsm) + @($researchLaunch, $researchForge)) -join ';'
foreach ($researchSide in @('SERVER', 'CLIENT')) {
    & $researchJava '-Djava.awt.headless=true' '-cp' $researchClasspath $researchSource $researchOutput $researchSide @JarPaths |
        Tee-Object -FilePath (Join-Path $researchOutput ($researchSide.ToLower() + '-side-probe.log'))
    if ($LASTEXITCODE -ne 0) { throw "Forge side experiment failed: $researchSide" }
}
$JarPaths | Get-FileHash -Algorithm SHA256 | Select-Object Path, Hash |
    Export-Csv (Join-Path $researchOutput 'inputs-sha256.csv') -NoTypeInformation
