param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [string[]]$Tasks = @('test', 'build'),
    [string]$ModVersion = '0.1.0-dev'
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
try {
    $env:JAVA_HOME = $JavaDirectory
    $env:PATH = "$(Join-Path $JavaDirectory 'bin');$previousPath"
    $env:VERSION = $ModVersion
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
}
