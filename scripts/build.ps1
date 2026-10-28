param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [string[]]$Tasks = @('test', 'build'),
    [string]$ModVersion = '0.9.74-assembly-concentration.1'
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$javaExecutable = Join-Path $JavaDirectory 'bin/java.exe'
if (-not (Test-Path -LiteralPath $javaExecutable)) {
    throw "Java executable not found: $javaExecutable"
}

$previousJavaDirectory = $env:JAVA_HOME
$previousPath = $env:PATH
$previousModVersion = $env:VERSION
$previousJavaOptions = $env:JAVA_TOOL_OPTIONS
try {
    $env:JAVA_HOME = $JavaDirectory
    $env:PATH = "$(Join-Path $JavaDirectory 'bin');$previousPath"
    $env:VERSION = $ModVersion
    # Also applies to forked compiler/test/style workers; the daemon-only JVM option does not reach them.
    $env:JAVA_TOOL_OPTIONS = "$previousJavaOptions -Djava.net.preferIPv4Stack=true".Trim()
    Push-Location -LiteralPath $projectRoot
    try {
        & ./gradlew.bat @Tasks --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Gradle exited with code $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
} finally {
    $env:JAVA_HOME = $previousJavaDirectory
    $env:PATH = $previousPath
    $env:VERSION = $previousModVersion
    $env:JAVA_TOOL_OPTIONS = $previousJavaOptions
}
