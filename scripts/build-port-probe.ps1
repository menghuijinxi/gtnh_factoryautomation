param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon'
)

$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'build.ps1') -JavaDirectory $JavaDirectory -Tasks @('spotlessCheck', 'testPortProbe', 'portProbeJar', '--offline')
