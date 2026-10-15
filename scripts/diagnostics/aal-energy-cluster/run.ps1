param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [ValidateSet('cluster', 'recipes')][string]$Probe = 'cluster',
    [ValidateRange(1, 1000)][int]$Trials = 100
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$resultDirectory = Join-Path $projectRoot 'build/diagnostics/aal-energy-cluster'
$devJar = Join-Path $resultDirectory 'programmablehatches-0.2.0p25-dev.jar'
$expectedHash = '79536E1B64D6899DEB615C6A0565ADD866C057ACCB139694978A1CCA4EB03A2A'
$javaExecutable = Join-Path $JavaDirectory 'bin/java.exe'
$compilerExecutable = Join-Path $JavaDirectory 'bin/javac.exe'
New-Item -ItemType Directory -Path $resultDirectory -Force | Out-Null
if (-not (Test-Path -LiteralPath $devJar)) {
    Invoke-WebRequest -Uri 'https://github.com/reobf/Programmable-Hatches-Mod/releases/download/v0.2.0p25-beta/programmablehatches-0.2.0p25-dev.jar' -OutFile $devJar
}
if ((Get-FileHash -LiteralPath $devJar -Algorithm SHA256).Hash -ne $expectedHash) {
    throw 'ProgrammableHatches development JAR does not match the investigated p25 artifact.'
}

Push-Location -LiteralPath $projectRoot
try {
    # Existing headless fixtures initialize only the registries needed by this native-method probe.
    # Full modpack files and saved worlds are never opened by this script.
    & ./scripts/build.ps1 -JavaDirectory $JavaDirectory -Tasks @(
        'testClasses', 'aalDiagnosticClasspath', '--offline', '--no-configuration-cache',
        '-I', 'scripts/diagnostics/aal-energy-cluster/classpath.init.gradle'
    )
    $runtimeClasspath = (Get-Content -LiteralPath (Join-Path $resultDirectory 'runtime-classpath.txt') -Raw).Trim() + ';' + $devJar
    $classesDirectory = Join-Path $resultDirectory 'classes'
    $diagnosticSources = @(
        (Join-Path $PSScriptRoot 'AalEnergyClusterProbe.java'),
        (Join-Path $PSScriptRoot 'AalRecipeComparisonProbe.java')
    )
    & $compilerExecutable -encoding UTF-8 -cp $runtimeClasspath -d $classesDirectory @diagnosticSources 2>&1 |
        Out-File -LiteralPath (Join-Path $resultDirectory 'compile.log') -Encoding utf8
    if ($LASTEXITCODE -ne 0) { throw 'Diagnostic probe compilation failed; see compile.log.' }
    $logConfiguration = Join-Path $PSScriptRoot 'log4j2.xml'
    $probeClass = if ($Probe -eq 'recipes') { 'AalRecipeComparisonProbe' } else { 'AalEnergyClusterProbe' }
    $probeArguments = if ($Probe -eq 'recipes') { @($Trials, $resultDirectory) } else { @() }
    $logFilename = if ($Probe -eq 'recipes') { 'recipe-comparison.log' } else { 'probe.log' }
    & $javaExecutable "-Dlog4j.configurationFile=$logConfiguration" -cp "$classesDirectory;$runtimeClasspath" $probeClass @probeArguments 2>&1 |
        Tee-Object -FilePath (Join-Path $resultDirectory $logFilename)
    if ($LASTEXITCODE -ne 0) { throw "Diagnostic probe assertion failed; see $logFilename." }
} finally {
    Pop-Location
}
