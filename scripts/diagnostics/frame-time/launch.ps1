param([switch]$ClientOnly, [switch]$ServerOnly,
    [string]$OutputDirectory = 'build/diagnostics/frame-time',
    [ValidateSet('dedicated','integrated')][string]$Mode = 'dedicated',
    [int]$Width = 1280, [int]$Height = 720, [string]$World = 'FPS-1440-v3')
$ErrorActionPreference = 'Stop'
$perfRoot = 'D:/CMakeProject/gtnh_mod'
$perfPrism = 'D:/Game/PrismLauncher'
$perfInstance = Join-Path $perfPrism 'instances/fpsInvestigation-20261019'
$perfGame = Join-Path $perfInstance '.minecraft'
$perfServer = Join-Path $perfInstance 'server'
$perfOutput = [IO.Path]::GetFullPath((Join-Path $perfRoot $OutputDirectory))
$perfInstruments = Join-Path $perfRoot 'build/diagnostics/frame-time-v3'
New-Item -ItemType Directory -Path $perfOutput -Force | Out-Null
$perfBootstrap = (Get-Content -LiteralPath (Join-Path $perfInstruments 'bootstrap-current.txt') -Raw).Trim()
$perfAgent = @(('-Xbootclasspath/a:' + (Join-Path $perfInstruments $perfBootstrap)), ('-javaagent:' + (Join-Path $perfInstruments 'frame-agent.jar')))
$perfJava = Join-Path $perfPrism 'java/java-runtime-epsilon/bin/java.exe'
$perfLine = Get-Content -LiteralPath (Join-Path $perfPrism 'logs/PrismLauncher-0.log') | Where-Object { $_ -match 'Debug: "-Duser.language=en.*org.prismlauncher.EntryPoint"' } | Select-Object -Last 1
if (-not $perfLine) { throw 'Resolved JVM classpath missing' }
$perfCommand = [regex]::Match($perfLine, 'Debug: "(.*)" \(unknown:0\)').Groups[1].Value
if ($perfCommand.Contains('--accessToken')) { throw 'Unexpected credentials in JVM argument template' }
$perfBase = @($perfCommand.Split(' ', [StringSplitOptions]::RemoveEmptyEntries) | Where-Object { $_ -notmatch '^-Xm[sx]|^-XX:HeapDumpPath=' })
$perfBase[$perfBase.Length - 1] = 'com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread'
$perfBase = @('-Xms2g', '-Xmx8g', '-Djava.net.preferIPv4Stack=true', '-Dorg.lwjgl.util.Debug=false') + $perfBase
if (-not $ClientOnly -and $Mode -eq 'dedicated') {
    if (-not (Test-Path -LiteralPath $perfServer)) { throw 'Prepare disposable server folder first' }
    $perfServerBase = @($perfBase | ForEach-Object { $_.Replace('D:/Game/PrismLauncher/libraries/com/mojang/minecraft/1.7.10/minecraft-1.7.10-client.jar', (Join-Path $perfServer 'minecraft_server.1.7.10.jar')) })
    $perfArgs = $perfAgent + @('-Dframe.probe.server=true', ('-Dframe.probe.trace=' + (Join-Path $perfOutput 'server-spans.bin'))) + $perfServerBase + @('--tweakClass','cpw.mods.fml.common.launcher.FMLServerTweaker','nogui')
    $perfProcess = Start-Process -FilePath $perfJava -ArgumentList $perfArgs -WorkingDirectory $perfServer -WindowStyle Hidden -RedirectStandardOutput (Join-Path $perfOutput 'server-stdout.log') -RedirectStandardError (Join-Path $perfOutput 'server-stderr.log') -PassThru
    $perfProcess.Id | Set-Content -LiteralPath (Join-Path $perfOutput 'server.pid')
    Write-Output "SERVER_PID=$($perfProcess.Id)"
}
if (-not $ServerOnly) {
    Copy-Item -LiteralPath (Join-Path $perfRoot 'build/libs/frame-time-probe.jar') -Destination (Join-Path $perfGame 'mods/frame-time-probe.jar') -Force
    $perfArgs = $perfAgent + @(('-Dframe.probe.output=' + $perfOutput), ('-Dframe.probe.trace=' + (Join-Path $perfOutput 'client-spans.bin')), ('-Dframe.probe.mode=' + $Mode), ('-Dframe.probe.world=' + $World)) + $perfBase + @('--username','FrameProbe','--uuid','00000000000000000000000000000081','--accessToken','0','--version','1.7.10','--gameDir',$perfGame,'--assetsDir',(Join-Path $perfPrism 'assets'),'--assetIndex','1.7.10','--userProperties','{}','--userType','legacy','--tweakClass','cpw.mods.fml.common.launcher.FMLTweaker','--width',"$Width",'--height',"$Height")
    $perfProcess = Start-Process -FilePath $perfJava -ArgumentList $perfArgs -WorkingDirectory $perfGame -WindowStyle Hidden -RedirectStandardOutput (Join-Path $perfOutput 'client-stdout.log') -RedirectStandardError (Join-Path $perfOutput 'client-stderr.log') -PassThru
    $perfProcess.Id | Set-Content -LiteralPath (Join-Path $perfOutput 'client.pid')
    Write-Output "CLIENT_PID=$($perfProcess.Id)"
}
