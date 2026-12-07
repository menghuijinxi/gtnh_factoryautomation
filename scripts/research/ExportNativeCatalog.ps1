param([string]$ExportDirectoryName='native-catalog-export',[string]$TargetsFile='', [switch]$InspectAllTargets,[string]$ProbeSource='NativeCatalogExport.java')
$ErrorActionPreference='Stop'
$root='D:/MCFUWUQI/gtnh_factoryautomation'
$source='D:/mc/GT_New_Horizons_2.9.2_Java_17-26/.minecraft'
$game="$root/build/native-catalog-client"
$output="$root/build/$ExportDirectoryName"
New-Item -ItemType Directory -Force -Path "$game/mods","$output/classes" | Out-Null
foreach($f in Get-ChildItem "$source/mods" -Filter '*.jar') { $target="$game/mods/$($f.Name)";if(-not(Test-Path -LiteralPath $target)){New-Item -ItemType HardLink -Path $target -Target $f.FullName | Out-Null} }
if(-not(Test-Path "$game/config")){Copy-Item -LiteralPath "$source/config" -Destination "$game/config" -Recurse}
if(-not(Test-Path "$game/scripts") -and (Test-Path "$source/scripts")){Copy-Item -LiteralPath "$source/scripts" -Destination "$game/scripts" -Recurse}
[IO.File]::WriteAllText("$game/options.txt","lang:zh_CN`nmaxFps:120`nrenderDistance:2`nsoundCategory_master:0.0`nenableVsync:false`npauseOnLostFocus:false`n")
$process=Get-CimInstance Win32_Process -Filter "Name='javaw.exe'" | Where-Object {$_.CommandLine -like '*GT_New_Horizons_2.9.2*'} | Select-Object -First 1
if($process){
    $tokens=@([regex]::Matches($process.CommandLine,'"([^"]*)"|(\S+)') | ForEach-Object {if($_.Groups[1].Success){$_.Groups[1].Value}else{$_.Groups[2].Value}})
    $java=Split-Path -Parent $process.ExecutablePath
} elseif(Test-Path "$output/launch.args") {
    # Reuse the prior sanitized offline launch file, never account/launcher credentials.
    $tokens=@(Get-Content "$output/launch.args" | ForEach-Object {$_.Trim('"')})
    $java='C:/Users/33141/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon/bin'
} elseif(Test-Path "$root/build/native-catalog-export/launch.args") {
    $tokens=@(Get-Content "$root/build/native-catalog-export/launch.args" | ForEach-Object {$_.Trim('"')})
    $java='C:/Users/33141/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon/bin'
} else {throw 'A resolved local client classpath is required.'}
$classpath='';for($i=0;$i -lt $tokens.Count;$i++){if($tokens[$i] -in @('-cp','-classpath','--class-path')){$classpath=$tokens[$i+1]}}
if(-not $classpath){throw 'No resolved JVM classpath.'}
$forge=($classpath -split ';' | Where-Object {$_ -like '*forge-1.7.10-*-universal.jar'} | Select-Object -First 1)
& "$java/javac.exe" --release 8 -cp $classpath -d "$output/classes" "$root/scripts/research/$ProbeSource"
if($LASTEXITCODE -ne 0){throw 'Export probe compilation failed'}
& "$java/jar.exe" cf "$game/mods/native-catalog-export.jar" -C "$output/classes" .
$node='C:/Program Files/WindowsApps/OpenAI.CodexPrimaryRuntime.v26-1204-27-0_26.1204.27.0_x64__3k8sg7r9htsxt/dependencies/node/bin/node.exe'
if($TargetsFile){Copy-Item -LiteralPath $TargetsFile -Destination "$output/targets.txt"}else{& $node -e "const fs=require('fs');const rows=JSON.parse(fs.readFileSync('D:/MCFUWUQI/.tools/native-icon-export/catalog.json'));fs.writeFileSync('$output/targets.txt',rows.map(r=>r.key).join('\n'));"}
$args=@('--add-opens=java.base/java.net=ALL-UNNAMED','--add-opens=java.base/java.lang=ALL-UNNAMED','--add-opens=java.base/java.lang.reflect=ALL-UNNAMED','--add-opens=java.base/java.io=ALL-UNNAMED','--add-opens=java.base/java.util=ALL-UNNAMED','--add-opens=java.base/java.nio=ALL-UNNAMED','--add-opens=java.base/java.text=ALL-UNNAMED','--add-opens=java.base/sun.nio.ch=ALL-UNNAMED','--enable-native-access=ALL-UNNAMED','-Djava.system.class.loader=com.gtnewhorizons.retrofuturabootstrap.RfbSystemClassLoader','-Xms512m','-Xmx6g',"-Djava.library.path=D:/mc/GT_New_Horizons_2.9.2_Java_17-26/natives",'-Dfile.encoding=UTF-8','-Duser.language=zh','-Duser.country=CN',"-Dnative.export.output=$output",("-Dnative.export.allAnimations="+$InspectAllTargets.IsPresent.ToString().ToLowerInvariant()),'-cp',$classpath,'com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread','--username','CatalogExport','--uuid','00000000000000000000000000000072','--accessToken','0','--version','1.7.10','--gameDir',$game,'--assetsDir','C:/Users/33141/AppData/Roaming/PrismLauncher/assets','--assetIndex','1.7.10','--userProperties','{}','--userType','legacy','--tweakClass','cpw.mods.fml.common.launcher.FMLTweaker','--width','640','--height','360')
# Argument file avoids the Windows process command length limit and contains no real credentials.
$argFile="$output/launch.args";[IO.File]::WriteAllLines($argFile,($args | ForEach-Object {'"'+$_.Replace('\','/').Replace('"','\"')+'"'}),[Text.UTF8Encoding]::new($false))
$p=Start-Process -FilePath "$java/java.exe" -ArgumentList "@$argFile" -WorkingDirectory $game -WindowStyle Hidden -RedirectStandardOutput "$output/stdout.log" -RedirectStandardError "$output/stderr.log" -PassThru
Write-Output "Isolated catalog exporter PID=$($p.Id), output=$output"
