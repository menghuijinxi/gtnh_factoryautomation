param(
    [string]$RuntimeDirectory = 'D:/MCFUWUQI/compatibility-233/test-server',
    [string]$JavaDirectory = 'D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk',
    [string]$ProductJar = '',
    [string]$OutputDirectory = ''
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not $ProductJar) { $ProductJar = Join-Path $root 'build/naquadah-fuel/factoryautomation-0.9.82-naquadah-distortion.1-gtnh292.1.jar' }
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $root ('build/verification/naquadah-fuel-' + (Get-Date -Format 'yyyyMMdd-HHmmss')) }
if (Test-Path -LiteralPath $OutputDirectory) { throw 'Choose a new test output directory.' }
if (-not (Test-Path -LiteralPath $ProductJar)) { throw 'Build the product first.' }
$runtime = Join-Path $OutputDirectory 'runtime'
$classes = Join-Path $OutputDirectory 'probe-classes'
$mods = Join-Path $runtime 'mods'
New-Item -ItemType Directory -Force -Path $runtime, $classes, $mods | Out-Null
$java = Join-Path $JavaDirectory 'bin/java.exe'
$javac = Join-Path $JavaDirectory 'bin/javac.exe'
$forge = Join-Path $RuntimeDirectory 'forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
& $javac --release 8 -Xlint:-options -encoding UTF-8 -cp $forge -d $classes (Join-Path $PSScriptRoot 'naquadah-fuel/NaquadahFuelProbe.java')
if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed.' }
& (Join-Path $JavaDirectory 'bin/jar.exe') cf (Join-Path $mods 'naquadah-fuel-probe.jar') -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed.' }
# Only the disposable output is writable by this JVM; never attach a production world.
New-Item -ItemType Junction -Path (Join-Path $runtime 'libraries') -Target (Join-Path $RuntimeDirectory 'libraries') | Out-Null
foreach ($file in Get-ChildItem -LiteralPath $RuntimeDirectory -File) {
    if ($file.Extension -eq '.jar' -or $file.Name -in @('java9args.txt', 'GregTech.lang')) { Copy-Item -LiteralPath $file.FullName -Destination $runtime }
}
Copy-Item -LiteralPath (Join-Path $RuntimeDirectory 'config') -Destination $runtime -Recurse
foreach ($folder in @('scripts', 'nestedmods')) {
    if (Test-Path -LiteralPath (Join-Path $RuntimeDirectory $folder)) { Copy-Item -LiteralPath (Join-Path $RuntimeDirectory $folder) -Destination $runtime -Recurse }
}
foreach ($file in Get-ChildItem -LiteralPath (Join-Path $RuntimeDirectory 'mods') -File) {
    if ($file.Name -notmatch '^factoryautomation-|probe') { New-Item -ItemType HardLink -Path (Join-Path $mods $file.Name) -Target $file.FullName | Out-Null }
}
Copy-Item -LiteralPath $ProductJar -Destination $mods
Set-Content -LiteralPath (Join-Path $runtime 'eula.txt') -Value 'eula=true'
Set-Content -LiteralPath (Join-Path $runtime 'server.properties') -Value @('server-ip=127.0.0.1', 'server-port=25589', 'online-mode=false', 'level-name=world')
$arguments = @('-Xms1G', '-Xmx6G', '-Dfile.encoding=UTF-8', "-Dnaquadah.probe.output=$OutputDirectory", '@java9args.txt', '-jar', 'lwjgl3ify-forgePatches.jar', 'nogui')
$process = Start-Process -FilePath $java -ArgumentList $arguments -WorkingDirectory $runtime -WindowStyle Hidden -RedirectStandardOutput (Join-Path $OutputDirectory 'stdout.log') -RedirectStandardError (Join-Path $OutputDirectory 'stderr.log') -PassThru
$state = [ordered]@{ processId = $process.Id; output = $OutputDirectory; runtime = $runtime; product = $ProductJar; sha256 = (Get-FileHash -LiteralPath $ProductJar -Algorithm SHA256).Hash }
$state | ConvertTo-Json | Set-Content (Join-Path $OutputDirectory 'run.json')
$state | ConvertTo-Json -Compress
