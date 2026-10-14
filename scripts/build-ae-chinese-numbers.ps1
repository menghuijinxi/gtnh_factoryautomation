param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon'
)

$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'build.ps1') -JavaDirectory $JavaDirectory -Tasks @('spotlessCheck', 'checkstyleAeChineseNumbers', 'checkstyleAeChineseNumbersTest', 'testAeChineseNumbers', 'aeChineseNumbersJar', '--offline')
if ($LASTEXITCODE -ne 0) { throw 'AE Chinese Numbers build failed' }
Write-Host 'Client mod: build/libs/ae-chinese-numbers-0.2.1.jar'
