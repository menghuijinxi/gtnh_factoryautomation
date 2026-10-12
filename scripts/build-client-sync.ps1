param(
    [string]$JavaDirectory = 'D:/Game/PrismLauncher/java/java-runtime-epsilon',
    [string]$VisualStudioDirectory = 'C:/Program Files/Microsoft Visual Studio/2022/Community'
)
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'build-updater.ps1') -VisualStudioDirectory $VisualStudioDirectory
& (Join-Path $PSScriptRoot 'build.ps1') -JavaDirectory $JavaDirectory -Tasks @('spotlessCheck', 'testPortProbe', 'portProbeJar', '--offline')
if ($LASTEXITCODE -ne 0) { throw 'Server update mod or cross-language tests failed' }
$projectRoot = Split-Path -Parent $PSScriptRoot
$delivery = Join-Path $projectRoot 'build/client-sync-delivery-0.1.6'
New-Item -ItemType Directory -Path $delivery -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $projectRoot 'build/libs/gtnh-mod-sync-0.1.6.exe') -Destination $delivery
$serverJarMatch = [regex]::Match((Get-Content -LiteralPath (Join-Path $projectRoot 'build.gradle.kts') -Raw), 'archiveFileName\.set\("(singleport-http-probe-[^"]+\.jar)"\)')
if (-not $serverJarMatch.Success) { throw 'Cannot determine the built server update JAR name' }
Copy-Item -LiteralPath (Join-Path $projectRoot "build/libs/$($serverJarMatch.Groups[1].Value)") -Destination $delivery
Copy-Item -LiteralPath (Join-Path $projectRoot 'updater/updater.example.json') -Destination $delivery
Copy-Item -LiteralPath (Join-Path $projectRoot 'docs/Client-Mod-Sync.md') -Destination $delivery
Copy-Item -LiteralPath (Join-Path $projectRoot 'updater/THIRD-PARTY.md') -Destination $delivery
Copy-Item -LiteralPath (Join-Path $projectRoot 'updater/vendor/miniz/LICENSE') -Destination (Join-Path $delivery 'miniz-LICENSE.txt')
Copy-Item -LiteralPath (Join-Path $projectRoot 'updater/vendor/nlohmann/LICENSE.MIT') -Destination (Join-Path $delivery 'json-LICENSE.txt')
Get-ChildItem -LiteralPath $delivery -File | Where-Object { $_.Name -ne 'SHA256SUMS.txt' } | Get-FileHash -Algorithm SHA256 | ForEach-Object { "$($_.Hash.ToLowerInvariant())  $(Split-Path $_.Path -Leaf)" } | Set-Content -LiteralPath (Join-Path $delivery 'SHA256SUMS.txt')
Compress-Archive -LiteralPath $delivery -DestinationPath (Join-Path $projectRoot 'build/libs/gtnh-client-sync-0.1.6.zip') -Force
Write-Host 'Delivered: build/libs/gtnh-client-sync-0.1.6.zip'
