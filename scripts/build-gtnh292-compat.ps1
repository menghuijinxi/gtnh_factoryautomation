param(
    [string]$ServerDirectory = 'D:/233',
    [string]$JavaDirectory = 'D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk',
    [string]$OriginalJar = '',
    [string]$OutputDirectory = ''
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$sourceDirectory = Join-Path $PSScriptRoot 'compatibility/gtnh292'
if (-not $OriginalJar) { $OriginalJar = Join-Path $ServerDirectory 'mods/factoryautomation-0.9.81-naquadah-fuel.1.jar' }
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $projectRoot 'build/gtnh292-compat' }
$expectedInput = '8ad2a0d4ff9326a26e4e6f200ff938226bd3aeea994d9d12f2935c756787922f'
if ((Get-FileHash -LiteralPath $OriginalJar -Algorithm SHA256).Hash -ne $expectedInput) { throw 'This patch requires the exact documented original JAR.' }
foreach ($file in @('gregtech-5.09.54.277.jar', 'appliedenergistics2-rv3-beta-1104-GTNH.jar', 'ae2fc-1.6.0-gtnh.jar', 'structurelib-1.4.47.jar')) {
    if (-not (Test-Path -LiteralPath (Join-Path $ServerDirectory "mods/$file"))) { throw "Missing target runtime: $file" }
}
$java = Join-Path $JavaDirectory 'bin/java.exe'
$javac = Join-Path $JavaDirectory 'bin/javac.exe'
if (-not (Test-Path -LiteralPath $javac)) { throw "JDK compiler not found: $javac" }
$asm = @(Get-ChildItem -LiteralPath (Join-Path $ServerDirectory 'libraries/org/ow2/asm') -Recurse -Filter '*9.4.jar' | Select-Object -ExpandProperty FullName) -join ';'
if (-not $asm) { throw 'The target server ASM 9.4 libraries are required.' }
$tools = Join-Path $OutputDirectory 'tools'
$helper = Join-Path $OutputDirectory 'helper'
$outputJar = Join-Path $OutputDirectory 'factoryautomation-0.9.81-naquadah-fuel.1-gtnh292.1.jar'
if (Test-Path -LiteralPath $outputJar) { throw "Output already exists; choose a fresh output directory: $outputJar" }
New-Item -ItemType Directory -Path $tools, $helper -Force | Out-Null
& $javac -encoding UTF-8 -cp $asm -d $tools (Join-Path $sourceDirectory 'CompatibilityAudit.java') (Join-Path $sourceDirectory 'PatchFactoryCompatibility.java')
if ($LASTEXITCODE -ne 0) { throw 'Patch tool compilation failed.' }
& $javac --release 8 -Xlint:-options -encoding UTF-8 -d $helper (Join-Path $sourceDirectory 'Gtnh292BlueprintMetadata.java')
if ($LASTEXITCODE -ne 0) { throw 'Metadata adapter compilation failed.' }
$toolClasspath = "$tools;$asm"
& $java -cp $toolClasspath PatchFactoryCompatibility $OriginalJar $outputJar $expectedInput $helper
if ($LASTEXITCODE -ne 0) { throw 'Patching failed.' }
$audit = Join-Path $OutputDirectory 'audit'
& $java -cp $toolClasspath CompatibilityAudit $ServerDirectory $outputJar $audit
if ($LASTEXITCODE -ne 0) { throw 'Native API audit failed.' }
if ((Get-Item -LiteralPath (Join-Path $audit 'native-api-issues.txt')).Length -ne 0) { throw 'Unresolved native API references remain.' }
Write-Output "Built: $outputJar"
Write-Output 'This builds the compatibility JAR only. Full startup and blueprint tests require an isolated server copy.'
