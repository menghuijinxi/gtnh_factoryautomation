"""Create publication-style figures and a compact inline interactive trace viewer."""
import json
from pathlib import Path
import numpy as np
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.font_manager import FontProperties

root=Path('docs/research/dimension-181-1440-comparison-20261019/final')
raw=json.loads((root/'viewer-data.json').read_text(encoding='utf-8'))
result=json.loads((root/'results.json').read_text(encoding='utf-8'))
font=FontProperties(fname='C:/Windows/Fonts/msyh.ttc')
plt.rcParams['axes.unicode_minus']=False
plt.rcParams['font.sans-serif']=['Microsoft YaHei']
fig,axes=plt.subplots(3,2,figsize=(14,10),sharey='row')
colors=['#294D70','#E28F33','#37866C','#946CA6','#B74E73']
for row,phase in enumerate(['spin_1440_b','orbit_1440_b','traverse_1440']):
    for col,mode in enumerate(['dedicated','integrated']):
        ax=axes[row,col];d=raw['modes'][mode][phase];a=np.asarray(d['curve'])
        for idx,label,color in zip([1,3,4,7,9],['整帧','客户端 tick','世界渲染','画面更新','GPU 场景计时间隔'],colors):
            ax.plot(a[:,0],a[:,idx],label=label,lw=.8 if idx!=1 else 1.2,color=color,alpha=.85,ls='--' if idx==9 else '-')
        name={'spin_1440_b':'原地旋转','orbit_1440_b':'绕厂移动','traverse_1440':'横穿工厂'}[phase]
        ax.set_title(('独立服务端 + 客户端' if mode=='dedicated' else '单人模式')+' · '+name,fontproperties=font)
        ax.set_xlabel('连续运动时间（秒）',fontproperties=font);ax.set_ylabel('耗时（ms，10 ms 以上对数）',fontproperties=font)
        ax.grid(alpha=.18);ax.set_xlim(a[0,0],a[-1,0]);ax.set_yscale('symlog',linthresh=10)
        ax.text(.98,.97,f"1% Low {d['stats']['one_percent_low']:.1f}",ha='right',va='top',transform=ax.transAxes)
for row,phase in enumerate(['spin_1440_b','orbit_1440_b','traverse_1440']):
    maximum=max(r[1] for mode in ['dedicated','integrated'] for r in raw['modes'][mode][phase]['curve'])
    axes[row,0].set_ylim(0,maximum*1.12)
axes[0,0].legend(prop=font,loc='upper left',fontsize=9)
fig.suptitle('同一存档 · 实际 2560×1440 · 13700H / RTX 4060 Laptop',fontproperties=font,y=.995)
fig.tight_layout();fig.savefig(root/'frame-time-curves.png',dpi=150);plt.close(fig)

# Select the largest real loop frame and a distinct tick-dominated frame in each mode.
fig,axes=plt.subplots(2,2,figsize=(14,8))
for row,mode in enumerate(['dedicated','integrated']):
    cases=[c for p,v in result[mode].items() if p not in ['arrival','warmup_1440','finished','orbit_1440_minimal'] for c in v['slow_frames']]
    candidates=[max(cases,key=lambda c:c['metrics']['game_loop']),max(cases,key=lambda c:c['metrics']['client_tick'])]
    for col,c in enumerate(candidates):
        ax=axes[row,col]
        lanes=[('整帧',[24]),('客户端 tick',[13]),('监视器 / 等待',[]),('网络 / 区块',[28,18,19]),('世界渲染',[0]),('方块实体',[6]),('主线程队列',[4]),('HUD',[33]),('画面更新',[20]),('服务端 tick',[30])]
        main_thread=next(s[1] for s in c['spans'] if s[0]==1 and s[2]==24)
        for j,(label,ids) in enumerate(lanes):
            for pid,tid,metric,start,duration in c['spans']:
                if metric in ids and (metric==30 or (pid==1 and tid==main_thread)):
                    a=max(0,start);b=min(c['frame_ms'],start+duration)
                    if b>a:ax.broken_barh([(a,b-a)],(j-.32,.64),facecolors=colors[j%len(colors)],alpha=.8)
            if label=='监视器 / 等待':
                for event in c['waits']:
                    a=max(0,event['start_ms']);b=min(c['frame_ms'],event['start_ms']+event['duration_ms'])
                    if b>a:ax.broken_barh([(a,b-a)],(j-.32,.64),facecolors='#B74E73',alpha=.8)
        for g in c['gc']:ax.axvspan(max(0,g['start_ms']),min(c['frame_ms'],g['start_ms']+g['duration_ms']),color='#CC3333',alpha=.12)
        ax.set_yticks(range(len(lanes)),[l[0] for l in lanes],fontproperties=font);ax.invert_yaxis();ax.set_xlim(0,c['frame_ms']);ax.set_xlabel('帧内墙钟时间（ms）',fontproperties=font);ax.grid(axis='x',alpha=.15)
        title=('独立服' if mode=='dedicated' else '单人')+f" · 帧 {c['frame_id']} · {c['frame_ms']:.2f} ms"
        ax.set_title(title,fontproperties=font)
fig.suptitle('慢帧内部时间线：嵌套阶段不可相加，淡红色为 GC 暂停',fontproperties=font)
fig.tight_layout();fig.savefig(root/'slow-frame-timelines.png',dpi=150);plt.close(fig)

# Keep the inline dataset under 1 MB; complete records remain in results/CSV/Perfetto artifacts.
ui=dict(names=raw['names'],modes={})
allowed=['spin_1440_a','orbit_1440_a','traverse_1440','spin_720','orbit_720','spin_1440_b','orbit_1440_b']
for mode,phases in raw['modes'].items():
    ui['modes'][mode]={}
    for phase in allowed:
        d=phases[phase]
        curve=[]
        for i in range(0,len(d['curve']),2):
            rows=d['curve'][i:i+2];curve.append([rows[0][0]]+[round(max(r[j] for r in rows),3) for j in range(1,12)])
        cases=[]
        for c in d['cases'][:5]:
            c=dict(c);c['samples']=[(s[:3200],n) for s,n in c['samples'][:3]]
            c['waits']=[dict(w,stack=w['stack'][:3200]) for w in c['waits']]
            cases.append(c)
        ui['modes'][mode][phase]=dict(stats={k:d['stats'][k] for k in ['frames','average_fps','one_percent_low','p99_ms']},curve=curve,cases=cases)
template=Path('scripts/diagnostics/frame-time/timeline-template.html').read_text(encoding='utf-8')
html=template.replace('__FRAME_DATA__',json.dumps(ui,ensure_ascii=False,separators=(',',':')).replace('</','<\\/'))
viz=Path('C:/Users/MSI-NB/.codex/visualizations/2026/10/19/01a152a5-c1d3-72e0-91da-c5bd52e7e9aa/gtnh-frame-timeline.html')
viz.write_text(html,encoding='utf-8');assert viz.stat().st_size<1_000_000,viz.stat().st_size
print('Inline viewer',viz,'bytes',viz.stat().st_size)
