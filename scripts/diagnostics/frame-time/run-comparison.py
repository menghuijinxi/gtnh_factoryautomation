"""Run matching full-frame/GPU experiments, with a 720p control inside each mode."""
import datetime, json, subprocess, sys, time
from pathlib import Path

mode=sys.argv[1]
out=Path('build/diagnostics/frame-time-v3')/mode
java=Path('D:/Game/PrismLauncher/java/java-runtime-epsilon/bin')
client=(out/'client.pid').read_text().strip()
smi=Path('C:/Windows/System32/DriverStore/FileRepository/nvmi.inf_amd64_04189c1b70b93467/nvidia-smi.exe')
events=[]

def command(**kwargs):
    (out/'command.properties').write_text(''.join(f'{k}={str(v).lower() if isinstance(v,bool) else v}\n' for k,v in kwargs.items()),encoding='utf-8')
def phase(name, seconds, **kwargs):
    p=dict(phase=name,motion='fixed',x=-48,y=32,z=-72,pitch=25,metrics=True,width=2560,height=1440)
    p.update(kwargs)
    px=p['x']+(p.get('radius',25) if p['motion']=='orbit' else 0)
    p.setdefault('chat',f"/tp {px} {p['y']} {p['z']}")
    command(**p)
    events.append(dict(phase=name,utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),parameters=p))
    (out/'route-events.json').write_text(json.dumps(events,indent=2))
    print(datetime.datetime.now().isoformat(),mode,name,flush=True)
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        time.sleep(2)

deadline=time.monotonic()+600
next_reconnect=0
while time.monotonic()<deadline:
    status=(out/'status.txt').read_text() if (out/'status.txt').exists() else ''
    if 'dimension=181' in status: break
    if mode=='dedicated':
        log=(out/'server-stdout.log').read_text(errors='replace')
        if 'Done (' in log and time.monotonic()>=next_reconnect:
            command(phase='arrival',motion='manual',reconnect=True,metrics=True)
            next_reconnect=time.monotonic()+60
    time.sleep(2)
else: raise SystemExit('Did not enter dimension 181 in 10 minutes')

phase('warmup_1440',60,motion='spin',speed=90,screenshot='actual-1440')
jfc=str(Path('build/diagnostics/frame-time-v3/detailed.jfc').resolve())
pids=[('client',client)]
if mode=='dedicated': pids.append(('server',(out/'server.pid').read_text().strip()))
for role,pid in pids:
    subprocess.run([str(java/'jcmd.exe'),pid,'JFR.start','name=detailed-frames','settings='+jfc,'filename='+str((out/f'{role}.jfr').resolve())],check=True)

for name,seconds,kwargs in [
    ('spin_1440_a',35,dict(motion='spin',speed=90)),
    ('orbit_1440_a',45,dict(motion='orbit',radius=40,speed=25)),
    ('traverse_1440',45,dict(motion='traverse',radius=75,speed=30)),
    ('spin_720',35,dict(motion='spin',speed=90,width=1280,height=720,screenshot='actual-720')),
    ('orbit_720',45,dict(motion='orbit',radius=40,speed=25,width=1280,height=720)),
    ('spin_1440_b',35,dict(motion='spin',speed=90)),
    ('orbit_1440_b',45,dict(motion='orbit',radius=40,speed=25)),
    ('orbit_1440_minimal',35,dict(motion='orbit',radius=40,speed=25,detail=False)),
]: phase(name,seconds,**kwargs)

phase('finished',4,motion='manual',fps_limit=30)
for role,pid in pids:
    subprocess.run([str(java/'jcmd.exe'),pid,'JFR.stop','name=detailed-frames'],check=True)
if mode=='dedicated':
    command(phase='stopping_server',motion='manual',chat='/stop',fps_limit=30,metrics=True)
    time.sleep(5)
command(phase='closed',motion='manual',shutdown=True,metrics=True)
print('Comparison mode complete:',mode,flush=True)
