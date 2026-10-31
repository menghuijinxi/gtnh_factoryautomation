$ErrorActionPreference = 'Stop'
$perfJava = 'D:/Game/PrismLauncher/java/java-runtime-epsilon/bin'
$perfOut = Join-Path (Get-Location) 'build/diagnostics/frame-time-v3'
New-Item -ItemType Directory -Path $perfOut -Force | Out-Null
$perfSource = Join-Path (Get-Location) 'scripts/diagnostics/frame-time'
$perfAsm = (Get-ChildItem 'C:/Users/MSI-NB/.gradle/caches/modules-2/files-2.1/org.ow2.asm/asm/9.9' -Recurse -Filter '*.jar' | Select-Object -First 1).FullName
$perfCommons = (Get-ChildItem 'C:/Users/MSI-NB/.gradle/caches/modules-2/files-2.1/org.ow2.asm/asm-commons/9.9' -Recurse -Filter '*.jar' | Select-Object -First 1).FullName
& "$perfJava/javac.exe" --release 8 -encoding UTF-8 -d "$perfOut/bootstrap-classes" "$perfSource/Metrics.java"
if ($LASTEXITCODE -ne 0) { throw 'Bootstrap compilation failed' }
$perfBootstrapName = 'frame-bootstrap-' + (Get-Date -Format 'yyyyMMdd-HHmmssfff') + '.jar'
& "$perfJava/jar.exe" cf "$perfOut/$perfBootstrapName" -C "$perfOut/bootstrap-classes" .
if ($LASTEXITCODE -ne 0) { throw 'Bootstrap packaging failed' }
$perfBootstrapName | Set-Content -LiteralPath "$perfOut/bootstrap-current.txt"
& "$perfJava/javac.exe" --release 8 -encoding UTF-8 -cp "$perfAsm;$perfCommons" -d "$perfOut/agent-classes" "$perfSource/FrameAgent.java"
if ($LASTEXITCODE -ne 0) { throw 'Agent compilation failed' }
$env:FRAME_PROBE_ASM = "$perfAsm;$perfCommons"
@'
import os, pathlib, zipfile
out = pathlib.Path('build/diagnostics/frame-time-v3')
with zipfile.ZipFile(out/'frame-agent.jar', 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nPremain-Class: dev.gtnh.frameagent.FrameAgent\n\n')
    for p in (out/'agent-classes').rglob('*.class'):
        z.write(p, p.relative_to(out/'agent-classes').as_posix())
    for jar in os.environ['FRAME_PROBE_ASM'].split(';'):
        with zipfile.ZipFile(jar) as src:
            for n in src.namelist():
                if n.endswith('.class') and not n.startswith('META-INF/') and n != 'module-info.class': z.writestr(n, src.read(n))
'@ | & 'C:/Users/MSI-NB/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe' -
if ($LASTEXITCODE -ne 0) { throw 'Agent packaging failed' }
