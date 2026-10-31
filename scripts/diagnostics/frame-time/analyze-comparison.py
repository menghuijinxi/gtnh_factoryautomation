"""Produce frame-correlated evidence, a local timeline, and Perfetto-compatible traces."""
import array, bisect, collections, csv, gzip, json, math, re, sys
from pathlib import Path
import numpy as np

root=Path('build/diagnostics/frame-time-v3')
dest=Path('docs/research/dimension-181-1440-comparison-20261019/final');dest.mkdir(parents=True,exist_ok=True)
names=re.findall(r'"([a-z_]+)"',Path('scripts/diagnostics/frame-time/Metrics.java').read_text().split('NAMES = {')[1].split('};')[0])
keys=['nano_time','frame_id','frame_ms','thread_cpu_ms','width','height','x','y','z','yaw','loaded_tiles']+[n+'_ms' for n in names]+[n+'_count' for n in names]
dtype=np.dtype([('start','>i8'),('duration','>i8'),('id','>i4'),('thread','>i8')])
data={}; reports={}; ui={}; traces={}

def rnd(x): return round(float(x),4)
def stats(a):
    a=np.asarray(a);n=len(a);tail=np.sort(a)[-max(1,math.ceil(n*.01)):]
    return dict(frames=n,seconds=rnd(a.sum()/1000),average_fps=rnd(1000/a.mean()),one_percent_low=rnd(1000/tail.mean()),p99_ms=rnd(np.percentile(a,99,method='higher')),max_ms=rnd(a.max()),over33=int((a>33.333).sum()),over50=int((a>50).sum()))
def binary(path):
    size=path.stat().st_size//dtype.itemsize
    return np.fromfile(path,dtype=dtype,count=size)

for mode in (sys.argv[1:] or ['dedicated','integrated']):
    folder=root/mode
    if not (folder/'frames.csv').exists(): continue
    values=array.array('d'); phases=[]
    with (folder/'frames.csv').open(encoding='utf-8') as f:
        reader=csv.reader(f);header=next(reader);indices=[header.index(k) for k in keys]; pi=header.index('phase')
        for row in reader:
            if len(row)!=len(header):continue
            try:values.extend(float(row[i]) for i in indices)
            except ValueError:continue
            phases.append(row[pi])
    a=np.frombuffer(values,dtype=np.float64).reshape(-1,len(keys));col={k:a[:,i] for i,k in enumerate(keys)}
    p=np.asarray(phases);ends=col['nano_time'];starts=ends-col['frame_ms']*1e6
    frame_lookup={int(x):i for i,x in enumerate(col['frame_id'])}
    gpu=np.zeros((len(a),4)); gpu_count=np.zeros(len(a),dtype=int); gpu_scope={25:0,5:1,6:2,35:3}
    with (folder/'gpu-timestamps.csv').open() as f:
        for r in csv.DictReader(f):
            try:i=frame_lookup.get(int(r['frame_id']));j=gpu_scope[int(r['id'])];v=float(r['gpu_ms'])
            except (ValueError,TypeError,KeyError):continue
            if i is not None:gpu[i,j]+=v;gpu_count[i]+=1
    main_trace=binary(folder/'client-spans.bin'); parts=[(1,main_trace)]
    if (folder/'server-spans.bin').exists():parts.append((2,binary(folder/'server-spans.bin')))
    traces[mode]=parts
    anchor=np.loadtxt(root/'clock-anchor.csv',delimiter=','); offset=anchor[1]-anchor[0]
    loads=None
    if (folder/'cpu-load.csv').exists():
        loads=np.genfromtxt(folder/'cpu-load.csv',delimiter=',',names=True)
    samples=collections.defaultdict(collections.Counter); leaves=collections.defaultdict(collections.Counter); allstacks=collections.defaultdict(collections.Counter)
    netty_stacks=collections.defaultdict(collections.Counter);server_stacks=collections.defaultdict(collections.Counter)
    gc=[]; server_gc=[]; waits=[]; frame_samples=collections.defaultdict(collections.Counter)
    for role in ['client','server']:
        jf=folder/(role+'-events.tsv')
        if not jf.exists():continue
        with jf.open(encoding='utf-8') as f:
            for e in csv.DictReader(f,delimiter='\t'):
                t=int(e['epoch_ns'])-offset; dur=float(e['duration_ms']); idx=int(np.searchsorted(ends,t))
                if idx>=len(a):continue
                phase=phases[idx];event=e['event'];stack=e.get('stack','');thread=e['thread']
                if event in ['jdk.ExecutionSample','jdk.NativeMethodSample'] and thread.startswith('Netty'):
                    netty_stacks[phase][role+': '+stack]+=1
                if event in ['jdk.ExecutionSample','jdk.NativeMethodSample'] and thread=='Server thread':
                    server_stacks[phase][role+': '+stack]+=1
                if event=='jdk.GCPhasePause' and role=='client':gc.append((t,t+dur*1e6,dur))
                if event=='jdk.GCPhasePause' and role=='server':server_gc.append((t,t+dur*1e6,dur))
                if event in ['jdk.ExecutionSample','jdk.NativeMethodSample'] and thread=='Client thread' and role=='client':
                    samples[phase][event]+=1;leaves[phase][stack.split(';')[0]]+=1;allstacks[phase][stack]+=1
                    if 'glfwSwapBuffers' in stack: samples[phase]['swap_buffers']+=1
                    if 'glfwPollEvents' in stack:samples[phase]['poll_events']+=1
                    if 'renderBlockEntities' in stack:samples[phase]['block_entities']+=1
                    if 'LightingEngine' in stack:samples[phase]['lighting']+=1
                    if 'func_71407_l' in stack or '.runTick' in stack:samples[phase]['client_tick']+=1
                    if 'processReceivedPackets' in stack or '.func_74428_b' in stack:samples[phase]['network_poll']+=1
                    if 'processTasks' in stack:samples[phase]['deferred_queue']+=1
                    if 'FramePacer' in stack or 'RenderAheadManager' in stack:samples[phase]['frame_pacer']+=1
                    frame_samples[idx][stack]+=1
                elif thread=='Client thread' and dur>0 and role=='client' and event not in ['jdk.GarbageCollection']:
                    waits.append(dict(start=t,duration=dur,event=event,stack=stack))
    gc.sort();gc_start=np.array([g[0] for g in gc]);gc_end=np.array([g[1] for g in gc])
    result={}; ui[mode]={}
    for phase in dict.fromkeys(phases):
        ix=np.flatnonzero(p==phase)
        if len(ix)<50:continue
        ix=ix[ends[ix]>=ends[ix[0]]+5e9]
        if len(ix)<50:continue
        ft=col['frame_ms'][ix]; tail=ix[np.argsort(ft)[-max(1,math.ceil(len(ix)*.01)):]]
        r=stats(ft);r['resolution']=list(map(int,a[ix[0],[keys.index('width'),keys.index('height')]]))
        gap=col['frame_ms'][ix]-col['game_loop_ms'][ix]
        r['loop_only']=stats(col['game_loop_ms'][ix])
        r['outside_loop_ms']=dict(mean=rnd(gap.mean()),max=rnd(gap.max()),over5=int((gap>5).sum()))
        if loads is not None:
            lc=loads[(loads['epoch_ns']-offset>=starts[ix[0]])&(loads['epoch_ns']-offset<=ends[ix[-1]])]
            if len(lc):r['machine_cpu_load']=dict(mean=rnd(lc['machine_total'].mean()),max=rnd(lc['machine_total'].max()))
        r['average_ms']={k:rnd(col[k][ix].mean()) for k in keys if k.endswith('_ms')}
        r['tail_ms']={k:rnd(col[k][tail].mean()) for k in keys if k.endswith('_ms')}
        r['counts_per_second']={n:rnd(col[n+'_count'][ix].sum()/(ft.sum()/1000)) for n in names}
        valid=ix[gpu_count[ix]>0];gtail=tail[gpu_count[tail]>0]
        r['gpu_average_ms']={n:(rnd(gpu[valid,j].mean()) if len(valid) else None) for j,n in enumerate(['scene','terrain','tiles','blit'])}
        r['gpu_tail_ms']={n:(rnd(gpu[gtail,j].mean()) if len(gtail) else None) for j,n in enumerate(['scene','terrain','tiles','blit'])}
        r['jfr_samples']=dict(samples[phase]);r['jfr_leaves']=leaves[phase].most_common(25);r['jfr_stacks']=allstacks[phase].most_common(12)
        r['client_gc_ms']=[rnd(g[2]) for g in gc if g[0]<ends[ix[-1]] and g[1]>starts[ix[0]]]
        r['server_gc_ms']=[rnd(g[2]) for g in server_gc if g[0]<ends[ix[-1]] and g[1]>starts[ix[0]]]
        r['netty_stacks']=netty_stacks[phase].most_common(15);r['server_stacks']=server_stacks[phase].most_common(12)
        server=[]
        for pid,tr in parts:
            mask=(tr['id']==30)&(tr['start']>=starts[ix[0]])&(tr['start']<=ends[ix[-1]])
            server.extend(tr['duration'][mask]/1e6)
        if server:r['server_tick_ms']=dict(mean=rnd(np.mean(server)),p99=rnd(np.percentile(server,99)),max=rnd(max(server)),count=len(server))
        case_indices=ix[np.argsort(ft)[-12:][::-1]]
        cases=[]
        for i in case_indices:
            lo=starts[i];hi=ends[i];spans=[]
            for pid,tr in parts:
                mask=(tr['start']<hi)&(tr['start']+tr['duration']>lo)
                for s in tr[mask]:
                    spans.append([pid,int(s['thread']),int(s['id']),rnd((int(s['start'])-lo)/1e6),rnd(int(s['duration'])/1e6)])
            gcs=[dict(start_ms=rnd((g[0]-lo)/1e6),duration_ms=rnd(g[2])) for g in gc if g[0]<hi and g[1]>lo]
            ws=[dict(start_ms=rnd((w['start']-lo)/1e6),duration_ms=rnd(w['duration']),event=w['event'],stack=w['stack']) for w in waits if w['start']<hi and w['start']+w['duration']*1e6>lo]
            case=dict(frame_id=int(col['frame_id'][i]),t=rnd((hi-ends[ix[0]])/1e9),frame_ms=rnd(ft[np.searchsorted(ix,i)]),metrics={n:rnd(col[n+'_ms'][i]) for n in names},gpu_ms=list(map(rnd,gpu[i])),spans=spans,gc=gcs,waits=ws,samples=frame_samples[i].most_common(12))
            cases.append(case)
        r['slow_frames']=cases
        result[phase]=r
        # 100 ms buckets preserve maximum frame spikes while keeping the local viewer compact.
        bucket=((ends[ix]-ends[ix[0]])//1e8).astype(int);curve=[]
        for b in np.unique(bucket):
            ib=ix[bucket==b]; frame=col['frame_ms'][ib]
            fields=['client_tick_ms','world_render_ms','tile_render_ms','main_queue_ms','display_update_ms','hud_ms']
            curve.append([rnd(b*.1),rnd(frame.max()),rnd(frame.mean())]+[rnd(col[k][ib].max()) for k in fields]+[rnd(gpu[ib,0].max()),rnd(col['chunk_packet_count'][ib].sum()),rnd(col['schedule_rebuild_count'][ib].sum())])
        ui[mode][phase]=dict(stats={k:v for k,v in r.items() if k not in ['slow_frames','jfr_stacks']},curve=curve,cases=cases)
        print(mode,phase, r['frames'],r['average_fps'],r['one_percent_low'],r['p99_ms'],r['max_ms'], 'GPUscene',r['gpu_average_ms']['scene'],flush=True)
    reports[mode]=result;data[mode]=(col,p,gpu)
    pooled={}
    for family in ['spin_1440','orbit_1440']:
        indices=[]
        for suffix in ['_a','_b']:
            ix=np.flatnonzero(p==family+suffix)
            if len(ix):indices.extend(ix[ends[ix]>=ends[ix[0]]+5e9].tolist())
        if indices:pooled[family]=stats(col['frame_ms'][indices])
    (dest/(mode+'-pooled.json')).write_text(json.dumps(pooled,indent=2))
    # Each file imports locally into Chrome/Perfetto; never sent to an external service by this script.
    base=min(int(tr['start'].min()) for _,tr in parts if len(tr))
    with gzip.open(dest/f'{mode}-cpu-trace.json.gz','wt',encoding='utf-8') as f:
        f.write('{"traceEvents":[');sep=''
        def emit(event):
            global sep
            f.write(sep+json.dumps(event,separators=(',',':')));sep=','
        client_thread=int(collections.Counter(main_trace['thread'][main_trace['id']==24]).most_common(1)[0][0])
        for pid,tr in parts:
            emit(dict(name='process_name',ph='M',pid=pid,tid=0,args=dict(name='Game JVM' if pid==1 else 'Dedicated server JVM')))
            for tid in np.unique(tr['thread']):
                ids=set(tr['id'][tr['thread']==tid]);name='Client thread' if 24 in ids else ('Server thread' if 30 in ids else 'Worker '+str(tid))
                emit(dict(name='thread_name',ph='M',pid=pid,tid=int(tid),args=dict(name=name)))
        for phase in dict.fromkeys(phases):
            i=phases.index(phase)
            emit(dict(name='phase: '+phase,ph='i',s='t',pid=1,tid=client_thread,ts=round((int(starts[i])-base)/1000,1)))
        for begin,end,duration in gc:
            emit(dict(name='Client JVM GC pause',ph='X',pid=1,tid=999900,ts=round((begin-base)/1000,1),dur=duration*1000))
        for begin,end,duration in server_gc:
            emit(dict(name='Server JVM GC pause',ph='X',pid=2,tid=999900,ts=round((begin-base)/1000,1),dur=duration*1000))
        for w in waits:
            emit(dict(name=w['event'],ph='X',pid=1,tid=client_thread,ts=round((w['start']-base)/1000,1),dur=w['duration']*1000,args=dict(stack=w['stack'])))
        for pid,tr in parts:
            for s in tr:
                event=dict(name=names[int(s['id'])],cat='CPU wall time',ph='X',pid=pid,tid=int(s['thread']),ts=round((int(s['start'])-base)/1000,1),dur=round(int(s['duration'])/1000,1))
                emit(event)
        f.write('],"displayTimeUnit":"ms"}')

(dest/'results.json').write_text(json.dumps(reports,ensure_ascii=False,indent=2),encoding='utf-8')
(dest/'viewer-data.json').write_text(json.dumps(dict(names=names,modes=ui),ensure_ascii=False,separators=(',',':')),encoding='utf-8')
# A small NPZ is useful for faithful charts without reparsing hundreds of megabytes of CSV.
np.savez_compressed(root/'comparison-arrays.npz',**{mode+'_'+k:v for mode,(c,p,g) in data.items() for k,v in dict(c,phase=p,gpu=g).items()})
