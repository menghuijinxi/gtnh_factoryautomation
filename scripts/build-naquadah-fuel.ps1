param(
    [string]$RuntimeDirectory = 'D:/MCFUWUQI/compatibility-233/test-server',
    [string]$JavaDirectory = 'D:/MCFUWUQI/ae2-stock-lock-fix/tools/jdk',
    [string]$OriginalJar = 'D:/MCFUWUQI/delivery/FactoryAutomation-GTNH-2.9.2/factoryautomation-0.9.81-naquadah-fuel.1-gtnh292.1.jar',
    [string]$OutputDirectory = ''
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $root 'build/naquadah-fuel' }
$recipePath = 'dev/gtnh/factoryautomation/compat/NaquadahFuelRecipes.java'
$outputJar = Join-Path $OutputDirectory 'factoryautomation-0.9.82-naquadah-distortion.1-gtnh292.1.jar'
if (Test-Path -LiteralPath $outputJar) { throw "Output already exists: $outputJar" }
# Preserve the verified final compatibility build and every unrelated entry.
$inputHash = (Get-FileHash -LiteralPath $OriginalJar -Algorithm SHA256).Hash.ToLowerInvariant()
if ($inputHash -ne 'e4c27c681357c9b7a4f5b89ec04aa21cf90b1e04e141795a71c2aa9116ff59b3') { throw 'Unverified original JAR; use the retained final GTNH 2.9.2 compatibility build.' }
$classes = Join-Path $OutputDirectory 'classes'
$staging = Join-Path $OutputDirectory 'srg-source'
$tools = Join-Path $OutputDirectory 'tools'
New-Item -ItemType Directory -Force -Path $classes, $staging, $tools | Out-Null
$java = Join-Path $JavaDirectory 'bin/java.exe'
$javac = Join-Path $JavaDirectory 'bin/javac.exe'
$minecraft = Join-Path $root 'build/rfg/srg_merged_minecraft.jar'
if (-not (Test-Path -LiteralPath $minecraft)) { throw 'The existing RFG SRG Minecraft compile JAR is required.' }
$forge = Join-Path $RuntimeDirectory 'forge-1.7.10-10.13.4.1614-1.7.10-universal.jar'
$jars = @($minecraft, $forge, $OriginalJar) + @(Get-ChildItem (Join-Path $RuntimeDirectory 'mods') -Filter '*.jar' | Where-Object { $_.Name -notmatch 'probe|factoryautomation' } | Select-Object -ExpandProperty FullName) + @(Get-ChildItem (Join-Path $RuntimeDirectory 'libraries') -Recurse -Filter '*.jar' | Select-Object -ExpandProperty FullName)
$source = [IO.File]::ReadAllText((Join-Path $root "src/main/java/$recipePath"))
# Compile only this recipe integration against the runtime API; do not rebuild the older whole repository.
$srg = $source.Replace('byproduct.copy()', 'byproduct.func_77946_l()').Replace('centrifuge.mOutputs[index].copy()', 'centrifuge.mOutputs[index].func_77946_l()').Replace('stack.copy()', 'stack.func_77946_l()').Replace('.stackSize', '.field_77994_a').Replace('ItemStack.areItemStacksEqual', 'ItemStack.func_77989_b')
$stagedSource = Join-Path $staging 'NaquadahFuelRecipes.java'
[IO.File]::WriteAllText($stagedSource, $srg, [Text.UTF8Encoding]::new($false))
$compileArgs = @('--release', '8', '-Xlint:-options', '-encoding', 'UTF-8', '-cp', ($jars -join ';'), '-d', $classes, $stagedSource)
$argFile = Join-Path $OutputDirectory 'compile.args'
[IO.File]::WriteAllLines($argFile, ($compileArgs | ForEach-Object { '"' + $_.Replace('\', '/') + '"' }), [Text.UTF8Encoding]::new($false))
& $javac "@$argFile"
if ($LASTEXITCODE -ne 0) { throw 'Recipe compilation failed.' }
$asm = @(Get-ChildItem (Join-Path $RuntimeDirectory 'libraries/org/ow2/asm') -Recurse -Filter '*9.4.jar' | Select-Object -ExpandProperty FullName) -join ';'
& $javac -encoding UTF-8 -cp $asm -d $tools (Join-Path $PSScriptRoot 'research/naquadah-fuel/PackageNaquadahFuel.java')
if ($LASTEXITCODE -ne 0) { throw 'Packaging tool compilation failed.' }
& $java -cp "$tools;$asm" PackageNaquadahFuel $OriginalJar $outputJar $classes $inputHash
if ($LASTEXITCODE -ne 0) { throw 'Package validation failed.' }
Write-Output "Built: $outputJar"
