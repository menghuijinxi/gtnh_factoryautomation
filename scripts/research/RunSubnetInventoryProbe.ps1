param(
    [string]$RuntimeDirectory = 'D:/MCFUWUQI/compatibility-233/test-server',
    [string]$JavaDirectory = 'C:/Program Files/Java/jdk-25.0.5.1',
    [string]$CompilerDirectory = 'D:/MCFUWUQI/.tools/microsoft-jdk-17-build-support/jdk-17.0.21.1+2',
    [Parameter(Mandatory = $true)][string]$ProductJar,
    [string]$OutputDirectory = ''
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $root ('build/verification/subnet-inventory-' + (Get-Date -Format 'yyyyMMdd-HHmmss')) }
if (Test-Path -LiteralPath $OutputDirectory) { throw 'Choose a new test output directory.' }
if (-not (Test-Path -LiteralPath $ProductJar)) { throw 'Build the product first.' }
$runtime = Join-Path $OutputDirectory 'runtime'
$classes = Join-Path $OutputDirectory 'probe-classes'
$mods = Join-Path $runtime 'mods'
New-Item -ItemType Directory -Force -Path $runtime, $classes, $mods | Out-Null
$java = Join-Path $JavaDirectory 'bin/java.exe'
$javac = Join-Path $CompilerDirectory 'bin/javac.exe'
$forge = Join-Path $RuntimeDirectory 'forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
$asm = @(Get-ChildItem (Join-Path $RuntimeDirectory 'libraries/org/ow2/asm') -Recurse -Filter '*9.4.jar' | Select-Object -ExpandProperty FullName) -join ';'
if (-not $asm) { throw 'The runtime ASM libraries are required.' }
& $javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$forge;$asm" -d $classes (Join-Path $PSScriptRoot 'subnet-inventory/SubnetInventoryProbe.java')
if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed.' }
& (Join-Path $CompilerDirectory 'bin/jar.exe') cf (Join-Path $mods 'subnet-inventory-probe.jar') -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed.' }
# Reuse libraries and immutable mod JARs, but copy all writable configuration.
# No existing save, player data or production server is attached to this process.
New-Item -ItemType Junction -Path (Join-Path $runtime 'libraries') -Target (Join-Path $RuntimeDirectory 'libraries') | Out-Null
foreach ($file in Get-ChildItem -LiteralPath $RuntimeDirectory -File) {
    if ($file.Extension -eq '.jar' -or $file.Name -in @('java9args.txt', 'GregTech.lang')) { Copy-Item -LiteralPath $file.FullName -Destination $runtime }
}
& robocopy (Join-Path $RuntimeDirectory 'config') (Join-Path $runtime 'config') /E /R:1 /W:1 /MT:16 /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw 'Isolated configuration copy failed.' }
foreach ($folder in @('scripts', 'nestedmods')) {
    if (Test-Path -LiteralPath (Join-Path $RuntimeDirectory $folder)) { Copy-Item -LiteralPath (Join-Path $RuntimeDirectory $folder) -Destination $runtime -Recurse }
}
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $RuntimeDirectory 'mods') -File) {
    if ($file.Name -notmatch '^factoryautomation-|probe') { New-Item -ItemType HardLink -Path (Join-Path $mods $file.Name) -Target $file.FullName | Out-Null }
}
Copy-Item -LiteralPath $ProductJar -Destination $mods
Set-Content -LiteralPath (Join-Path $runtime 'eula.txt') -Value 'eula=true'
Set-Content -LiteralPath (Join-Path $runtime 'server.properties') -Value @('server-ip=127.0.0.1', 'server-port=25589', 'online-mode=false', 'level-name=world')
$arguments = @('-Xms1G', '-Xmx6G', '-Dfile.encoding=UTF-8', "-Dsubnet.probe.output=`"$OutputDirectory`"", '-Dmixin.debug.export=true', '-Dmixin.debug.export.filter=appeng.container.implementations.ContainerMEMonitorable', '@java9args.txt', '-jar', 'lwjgl3ify-forgePatches.jar', 'nogui')
$process = Start-Process -FilePath $java -ArgumentList $arguments -WorkingDirectory $runtime -WindowStyle Hidden -RedirectStandardOutput (Join-Path $OutputDirectory 'stdout.log') -RedirectStandardError (Join-Path $OutputDirectory 'stderr.log') -PassThru
$state = [ordered]@{ processId = $process.Id; output = $OutputDirectory; runtime = $runtime; product = $ProductJar; sha256 = (Get-FileHash -LiteralPath $ProductJar -Algorithm SHA256).Hash }
$state | ConvertTo-Json | Set-Content (Join-Path $OutputDirectory 'run.json')
$state | ConvertTo-Json -Compress
