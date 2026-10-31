"""Create two new, identical save copies; only diagnostic player/game settings change."""
import gzip, io, struct, zipfile, hashlib, json
from pathlib import Path

root = Path('D:/Game/PrismLauncher/instances/fpsInvestigation-20261019')
targets = [root/'server/World1440-v3', root/'.minecraft/saves/FPS-1440-v3']
archive = Path('C:/Users/MSI-NB/Downloads/2026-10-19-13-42-18.zip')

def read_string(f): return f.read(struct.unpack('>H', f.read(2))[0]).decode('utf-8')
def string(s):
    b=s.encode('utf-8'); return struct.pack('>H',len(b))+b
def read(f,t):
    if t in range(1,7): return f.read({1:1,2:2,3:4,4:8,5:4,6:8}[t])
    if t==8: return read_string(f)
    if t in (7,11,12):
        n=struct.unpack('>i',f.read(4))[0]; return (n,f.read(n*{7:1,11:4,12:8}[t]))
    if t==9:
        k,n=struct.unpack('>bi',f.read(5)); return (k,[read(f,k) for _ in range(n)])
    if t==10:
        d={}
        while (k:=f.read(1)[0]):
            name=read_string(f); d[name]=(k,read(f,k))
        return d
    raise ValueError(t)
def write(t,v):
    if t in range(1,7): return v
    if t==8: return string(v)
    if t in (7,11,12): return struct.pack('>i',v[0])+v[1]
    if t==9: return struct.pack('>bi',v[0],len(v[1]))+b''.join(write(v[0],x) for x in v[1])
    if t==10: return b''.join(bytes([k])+string(n)+write(k,x) for n,(k,x) in v.items())+b'\0'
def load(p):
    f=io.BytesIO(gzip.decompress(p.read_bytes())); k=f.read(1)[0]; n=read_string(f); return n,read(f,k)
def save(p,n,v): p.write_bytes(gzip.compress(b'\x0a'+string(n)+write(10,v)))

if any(p.exists() for p in targets): raise SystemExit('Comparison worlds already exist; refusing to overwrite')
with zipfile.ZipFile(archive) as z:
    for target in targets:
        target.mkdir(parents=True)
        for info in z.infolist():
            parts=Path(info.filename).parts
            if not parts or parts[0]!='World' or info.is_dir(): continue
            dst=(target/Path(*parts[1:])).resolve()
            if not dst.is_relative_to(target.resolve()): raise ValueError(info.filename)
            dst.parent.mkdir(parents=True,exist_ok=True); dst.write_bytes(z.read(info))
        pn,player=load(target/'playerdata/cbc90d67-266b-498e-8aaa-b67fe67e3b9a.dat')
        player['playerGameType']=(3,struct.pack('>i',1))
        cap=player.setdefault('abilities',(10,{}))[1]
        for k in ['flying','mayfly','invulnerable']: cap[k]=(1,b'\x01')
        for uuid in ['00000000-0000-0000-0000-000000000081','5292f12a-e6a5-3d0c-b407-16bd5525fb28']:
            save(target/f'playerdata/{uuid}.dat',pn,player)
        name,level=load(target/'level.dat'); data=level['Data'][1]
        data['Player']=(10,player); data['allowCommands']=(1,b'\x01'); data['GameType']=(3,struct.pack('>i',1))
        save(target/'level.dat',name,level)
        print(target, 'files',sum(1 for p in target.rglob('*') if p.is_file()), flush=True)
props=root/'server/server.properties'
props.write_text(__import__('re').sub(r'(?m)^level-name=.*$', 'level-name=World1440-v3', props.read_text()))
hashes=[]
for target in targets:
    h=hashlib.sha256()
    for p in sorted((target/'PERSONAL_DIM_181').rglob('*.mca')): h.update(p.name.encode());h.update(p.read_bytes())
    hashes.append(h.hexdigest())
assert hashes[0]==hashes[1]
Path('build/diagnostics/frame-time-v3/world-comparison.json').write_text(json.dumps({'worlds':[str(p) for p in targets],'dimension181_sha256':hashes},indent=2))
print('Factory region SHA256',hashes[0])
