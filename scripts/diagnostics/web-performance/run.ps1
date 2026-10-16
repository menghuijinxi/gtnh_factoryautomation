param([string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon')
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$outputDirectory = Join-Path $projectRoot 'build/diagnostics/web-performance'
Push-Location -LiteralPath $projectRoot
try {
    & ./scripts/build.ps1 -JavaDirectory $JavaDirectory -Tasks @(
        'testClasses', 'webPerformanceClasspath', '--offline', '--no-configuration-cache',
        '-I', 'scripts/diagnostics/web-performance/classpath.init.gradle'
    )
    $runtimeClasspath = (Get-Content -LiteralPath (Join-Path $outputDirectory 'runtime-classpath.txt') -Raw).Trim()
    $classesDirectory = Join-Path $outputDirectory 'classes'
    New-Item -ItemType Directory -Path $classesDirectory -Force | Out-Null
    & (Join-Path $JavaDirectory 'bin/javac.exe') --release 8 -encoding UTF-8 -cp $runtimeClasspath -d $classesDirectory (Join-Path $PSScriptRoot 'WebPresentationLatencyProbe.java')
    if ($LASTEXITCODE -ne 0) { throw 'Latency diagnostic compilation failed.' }
    $probeOutput = & (Join-Path $JavaDirectory 'bin/java.exe') '-Djava.awt.headless=true' -cp "$classesDirectory;$runtimeClasspath" dev.gtnh.factoryautomation.client.WebPresentationLatencyProbe
    if ($LASTEXITCODE -ne 0) { throw 'Latency diagnostic failed.' }
    $probeOutput | Set-Content -LiteralPath (Join-Path $outputDirectory 'client-latency.log') -Encoding utf8
    $probeJson = $probeOutput | Where-Object { $_.StartsWith('[{"protocol"') } | Select-Object -Last 1
    if (-not $probeJson) { throw 'Latency diagnostic did not return JSON.' }
    $probeJson | Set-Content -LiteralPath (Join-Path $outputDirectory 'client-latency.json') -Encoding utf8
    $probeJson
} finally {
    Pop-Location
}
