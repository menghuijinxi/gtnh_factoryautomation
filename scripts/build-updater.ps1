param([string]$VisualStudioDirectory = 'C:/Program Files/Microsoft Visual Studio/2022/Community')
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$cmake = Join-Path $VisualStudioDirectory 'Common7/IDE/CommonExtensions/Microsoft/CMake/CMake/bin/cmake.exe'
$ctest = Join-Path $VisualStudioDirectory 'Common7/IDE/CommonExtensions/Microsoft/CMake/CMake/bin/ctest.exe'
$buildDir = Join-Path $projectRoot 'build/updater'
& $cmake -S (Join-Path $projectRoot 'updater') -B $buildDir -G 'Visual Studio 17 2022' -A x64
if ($LASTEXITCODE -ne 0) { throw 'Updater configure failed' }
& $cmake --build $buildDir --config Release --parallel 4
if ($LASTEXITCODE -ne 0) { throw 'Updater build failed' }
& $ctest --test-dir $buildDir -C Release --output-on-failure
if ($LASTEXITCODE -ne 0) { throw 'Updater tests failed' }
$artifactDir = Join-Path $projectRoot 'build/libs'
New-Item -ItemType Directory -Path $artifactDir -Force | Out-Null
$updaterExe = Join-Path $buildDir 'bin/Release/gtnh-mod-sync.exe'
$artifactExe = Join-Path $artifactDir 'gtnh-mod-sync-0.1.6.exe'
Copy-Item -LiteralPath $updaterExe -Destination $artifactExe
$artifactHash = (Get-FileHash -LiteralPath $artifactExe -Algorithm SHA256).Hash
if ($artifactHash -ne (Get-FileHash -LiteralPath $updaterExe -Algorithm SHA256).Hash) { throw 'Delivered EXE differs from the built EXE' }
$toolchain = Get-ChildItem -LiteralPath (Join-Path $VisualStudioDirectory 'VC/Tools/MSVC') -Directory | Sort-Object Name -Descending | Select-Object -First 1
$dumpbin = Join-Path $toolchain.FullName 'bin/Hostx64/x64/dumpbin.exe'
$imports = (& $dumpbin /DEPENDENTS $artifactExe | Out-String)
if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect delivered EXE dependencies' }
$imports | Set-Content -LiteralPath (Join-Path $buildDir 'dependencies.txt')
if ($imports -match '(?i)VCRUNTIME|MSVCP\d|ucrtbase|libgcc|libstdc\+\+|Qt\d|libssl|libcrypto') { throw 'Updater has an external runtime DLL dependency' }
$allowedDlls = @('shell32.dll', 'ole32.dll', 'comctl32.dll', 'winhttp.dll', 'bcrypt.dll', 'crypt32.dll', 'kernel32.dll', 'user32.dll', 'gdi32.dll', 'advapi32.dll', 'ntdll.dll')
$dependencies = [regex]::Matches($imports, '(?im)^\s+(\S+\.dll)\s*$')
if ($dependencies.Count -eq 0) { throw 'Cannot read delivered EXE import table' }
foreach ($dependency in $dependencies) {
    if ($dependency.Groups[1].Value.ToLowerInvariant() -notin $allowedDlls) { throw "Unexpected DLL dependency: $($dependency.Groups[1].Value)" }
}
$headers = (& $dumpbin /HEADERS $artifactExe | Out-String)
if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect delivered EXE headers' }
$headers | Set-Content -LiteralPath (Join-Path $buildDir 'pe-headers.txt')
if ($headers -notmatch '(?im)^\s+0 \[\s+0\] RVA \[size\] of Delay Import Directory\s*$') { throw 'Unexpected delay imports; review before distributing' }
$audit = [ordered]@{
    artifact = $artifactExe
    sha256 = $artifactHash.ToLowerInvariant()
    runtime = 'MSVC Release /MT; no external runtime DLL imports'
    dependencies = @($dependencies | ForEach-Object { $_.Groups[1].Value })
    delayImports = $false
}
$audit | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $buildDir 'link-audit.json')
Write-Host "Built static-runtime updater: $artifactDir/gtnh-mod-sync-0.1.6.exe"
