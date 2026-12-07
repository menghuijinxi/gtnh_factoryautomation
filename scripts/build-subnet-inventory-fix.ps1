param(
    [string]$JavaDirectory = 'D:/MCFUWUQI/.tools/microsoft-jdk-17-build-support/jdk-17.0.21.1+2',
    [string]$GradleCacheDirectory = 'D:/MCFUWUQI/.tools/gradle-home',
    [string]$OriginalJar = '',
    [Parameter(Mandatory = $true)][string]$FeatureJar,
    [string]$OutputDirectory = '',
    [switch]$Sidebar
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if (-not $OriginalJar) {
    $baseVersion = if ($Sidebar) { '0.9.84-subnet-inventory-fix.1' } else { '0.9.83-subnet-inventory.1' }
    $OriginalJar = Join-Path $root "build/subnet-inventory/factoryautomation-$baseVersion-gtnh292.1.jar"
}
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $root 'build/subnet-inventory' }
$releaseVersion = if ($Sidebar) { '0.9.85-subnet-sidebar.1' } else { '0.9.84-subnet-inventory-fix.1' }
$outputJar = Join-Path $OutputDirectory "factoryautomation-$releaseVersion-gtnh292.1.jar"
$manifest = "$outputJar.manifest.json"
if ((Test-Path -LiteralPath $outputJar) -or (Test-Path -LiteralPath $manifest)) { throw 'Output JAR or manifest already exists; refusing to overwrite.' }
foreach ($inputJar in @($OriginalJar, $FeatureJar)) {
    if (-not (Test-Path -LiteralPath $inputJar -PathType Leaf)) { throw "Missing input JAR: $inputJar" }
}
$expectedHash = if ($Sidebar) { 'ee616130f787d88dc9f52b45feea4a3c225f7c28c33667e7b6c711523bb8ec51' }
    else { 'aa223dfa49f0d5d6e78e9ec7982324cf3b2b5d08abcbd2f2595df5eb8ebd9923' }
if ((Get-FileHash -LiteralPath $OriginalJar -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expectedHash) {
    throw "Unverified base JAR; the retained base release for $releaseVersion is required."
}
$java = Join-Path $JavaDirectory 'bin/java.exe'
$javac = Join-Path $JavaDirectory 'bin/javac.exe'
if (-not (Test-Path -LiteralPath $java) -or -not (Test-Path -LiteralPath $javac)) { throw 'The local Java 17 JDK is required.' }
$javacVersion = (& $javac -version 2>&1 | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or $javacVersion -notmatch '^javac 17\.') { throw "Expected javac 17, found: $javacVersion" }
$asmRoot = Join-Path $GradleCacheDirectory 'caches/modules-2/files-2.1/org.ow2.asm/asm-debug-all/5.0.3'
$gsonRoot = Join-Path $GradleCacheDirectory 'caches/modules-2/files-2.1/com.google.code.gson/gson/2.13.2'
$asm = @(Get-ChildItem -LiteralPath $asmRoot -Recurse -Filter 'asm-debug-all-5.0.3.jar' | Select-Object -ExpandProperty FullName)
$gson = @(Get-ChildItem -LiteralPath $gsonRoot -Recurse -Filter 'gson-2.13.2.jar' | Select-Object -ExpandProperty FullName)
if ($asm.Count -ne 1 -or $gson.Count -ne 1) { throw 'Exactly one cached ASM 5.0.3 and Gson 2.13.2 JAR are required.' }
$classes = Join-Path $root 'build/tmp/subnet-inventory-packager'
New-Item -ItemType Directory -Force -Path $classes, $OutputDirectory | Out-Null
$dependencies = "$($asm[0]);$($gson[0])"
& $javac --release 17 -encoding UTF-8 -cp $dependencies -d $classes (Join-Path $PSScriptRoot 'research/PackageSubnetInventoryFix.java')
if ($LASTEXITCODE -ne 0) { throw 'Incremental packaging tool compilation failed.' }
$packageArguments = @($OriginalJar, $FeatureJar, $outputJar)
if ($Sidebar) { $packageArguments += '--sidebar' }
& $java -cp "$classes;$dependencies" PackageSubnetInventoryFix @packageArguments
if ($LASTEXITCODE -ne 0) { throw 'Incremental packaging or preservation validation failed.' }
Write-Output "Built: $outputJar"
Write-Output "Manifest: $manifest"
