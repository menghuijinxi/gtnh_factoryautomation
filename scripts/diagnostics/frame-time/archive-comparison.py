"""Keep reproducible evidence outside Gradle build output and validate ZIP CRCs."""
import hashlib, json, zipfile
from pathlib import Path

raw=Path('build/diagnostics/frame-time-v3')
archive=Path('D:/Game/PrismLauncher/instances/fpsInvestigation-20261019/measurements/frame-time-1440-comparison-20261019.zip')
if archive.exists():raise SystemExit('Evidence archive already exists; refusing to overwrite')
files=[]
for role in ['dedicated','integrated']:
    for p in (raw/role).rglob('*'):
        if p.is_file() and (p.suffix in ['.csv','.bin','.jfr','.log','.txt','.properties','.json','.png']):
            files.append((p,Path('raw')/p.relative_to(raw)))
for p in raw.iterdir():
    if p.is_file() and (p.suffix in ['.jar','.csv','.json','.jfc','.txt']):files.append((p,Path('runtime')/p.name))
files.append((Path('build/libs/frame-time-probe.jar'),Path('runtime/frame-time-probe.jar')))
for folder in [Path('scripts/diagnostics/frame-time'),Path('docs/research/dimension-181-1440-comparison-20261019/final')]:
    for p in folder.rglob('*'):
        if p.is_file() and '__pycache__' not in p.parts: files.append((p,p))
report=Path('docs/GTNH-1440p-Client-Server-Frame-Timeline.md');files.append((report,report))
viewer=Path('C:/Users/MSI-NB/.codex/visualizations/2026/10/19/01a152a5-c1d3-72e0-91da-c5bd52e7e9aa/gtnh-frame-timeline.html')
files.append((viewer,Path('viewer/gtnh-frame-timeline.html')))
manifest=[]
archive.parent.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,compresslevel=5) as z:
    for p,n in files:
        z.write(p,str(n).replace('\\','/'))
        manifest.append(dict(path=str(n).replace('\\','/'),bytes=p.stat().st_size,sha256=hashlib.file_digest(p.open('rb'),'sha256').hexdigest()))
    z.writestr('manifest.json',json.dumps(manifest,indent=2))
with zipfile.ZipFile(archive) as z:
    bad=z.testzip();assert bad is None,bad
result=dict(path=str(archive),files=len(files)+1,bytes=archive.stat().st_size,sha256=hashlib.file_digest(archive.open('rb'),'sha256').hexdigest(),crc_verified=True)
Path('docs/research/dimension-181-1440-comparison-20261019/final/archive.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
