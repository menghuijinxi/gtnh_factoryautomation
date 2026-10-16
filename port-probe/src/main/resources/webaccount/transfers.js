"use strict";
// Icon paths from Lucide (ISC); layout and interaction use the already bundled Dagre and D3.
window.webTransfers = (() => {
  const paths={
    refresh:['M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8','M21 3v5h-5','M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16','M8 16H3v5'],
    fit:['M8 3H5a2 2 0 0 0-2 2v3','M21 8V5a2 2 0 0 0-2-2h-3','M3 16v3a2 2 0 0 0 2 2h3','M16 21h3a2 2 0 0 0 2-2v-3'],
    plus:['M5 12h14','M12 5v14'],minus:['M5 12h14'],
    focus:['M3 7V5a2 2 0 0 1 2-2h2','M17 3h2a2 2 0 0 1 2 2v2','M21 17v2a2 2 0 0 1-2 2h-2','M7 21H5a2 2 0 0 1-2-2v-2'],
    download:['M12 15V3','M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4','m7 10 5 5 5-5']
  };
  const glyph=name=>`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths[name].map(d=>`<path d="${d}"/>`).join('')}</svg>`;
  const kinds={'storage-read':'存储总线读取','storage-write':'存储总线写入',import:'输入总线',export:'输出总线'};
  const navigation=document.createElement('a');
  navigation.href='#transfers';navigation.dataset.page='transfers';
  navigation.innerHTML=glyph('focus')+'<span>网络诊断</span>';
  navigation.querySelector('svg').classList.add('nav-icon');
  document.querySelector('.sidebar [data-page="chain"]')?.after(navigation);
  let context, state, viewport, stage, graph, behavior, observer, layout, searchTimer;
  const states=new Map(), width=202, height=128;
  function leave() {
    observer?.disconnect();observer=null;
    if(viewport)d3.select(viewport).interrupt().on('.zoom',null);
    viewport=stage=graph=behavior=null;layout=null;context=null;clearTimeout(searchTimer);
  }
  function reset(){leave();states.clear();pendingKey='';}
  function select(key){for(const value of states.values()){value.key=key;value.data=null;value.selected='';}pendingKey=key;}
  let pendingKey='';
  const status=edge=>!edge.active?'设备未激活':BigInt(edge.amount || '0')>0?'已观测传输':edge.condition || (edge.observing?'尚未观测到传输':'观察名额已满');
  const edgeClass=edge=>!edge.active?'blocked':BigInt(edge.amount || '0')>0?'observed':edge.condition?'conditional':'idle';
  const tool=(name,title,command)=>`<button data-transfer="${command}" class="transfer-icon-button" aria-label="${title}" title="${title}">${glyph(name)}</button>`;
  function when(value){return Number(value)?new Date(Number(value)).toLocaleTimeString('zh-CN',{hour12:false}):'尚无记录';}
  function inspector(data,ctx) {
    const {esc,icon,presentationName,number}=ctx;
    const edge=data.edges.find(e=>e.id===state.selected), node=data.nodes.find(n=>n.id===state.selected) || data.nodes.find(n=>n.id===data.root);
    const related=edge?[edge]:data.edges.filter(e=>e.from===node?.id || e.to===node?.id), names=new Map(data.nodes.map(n=>[n.id,n]));
    const row=e=>`<button class="transfer-route-row ${state.selected===e.id?'active':''}" data-transfer-edge="${esc(e.id)}"><strong>${esc(names.get(e.from)?.name)} → ${esc(names.get(e.to)?.name)}</strong><span>${esc(kinds[e.kind] || e.kind)}${e.wireless?' · 无线':''}</span><span class="transfer-state ${edgeClass(e)}">${esc(status(e))}</span><span>累计 ${number(e.amount)}${data.resource.fluid?' mB':''}</span></button>`;
    return `<aside class="transfer-inspector"><h2>${edge?'连接详情':'网络与路径'}</h2>${edge?`<div class="transfer-device">${icon(edge.display)}<div><strong>${edge.display?presentationName(edge.display):esc(kinds[edge.kind])}</strong><small>${esc(kinds[edge.kind])}${edge.wireless?' · 无线':''}</small></div></div><dl class="transfer-properties"><div><dt>维度</dt><dd>${esc(edge.dimension)}</dd></div><div><dt>设备坐标</dt><dd>${esc(edge.location)}</dd></div><div><dt>朝向</dt><dd>${esc(({DOWN:'下',UP:'上',NORTH:'北',SOUTH:'南',WEST:'西',EAST:'东'})[edge.side] || edge.side)}</dd></div><div><dt>开始观察</dt><dd>${when(edge.started)}</dd></div><div><dt>最后传输</dt><dd>${when(edge.lastTransfer)}</dd></div></dl>${edge.condition?`<p class="transfer-notice">${esc(edge.condition)}</p>`:''}`:node?`<strong class="transfer-inspected-name">${esc(node.name)}</strong><p class="muted small">维度 ${esc(node.dimension)} · ${esc(node.location)}${node.network?'<br>'+esc(node.network):''}</p>`:''}<div class="transfer-route-list">${related.map(row).join('') || '<p class="muted small">该材料暂无可显示的连接。</p>'}</div></aside>`;
  }
  async function render(ctx) {
    context=ctx;
    if(!states.has(ctx.device))states.set(ctx.device,{key:pendingKey,q:'',page:0,direction:'out',mode:'all',selected:'',data:null,loaded:0,revision:0});
    state=states.get(ctx.device);pendingKey='';
    const local=state,revision=local.revision;
    const current=()=>ctx.current() && local.revision===revision;
    let catalog=await ctx.api('catalog/items',{q:local.q,page:local.page,limit:12,type:'all',grouped:true});
    if(!current())return;
    const last=Math.max(0,Math.ceil(catalog.total/12)-1);
    if(local.page>last){local.page=last;catalog=await ctx.api('catalog/items',{q:local.q,page:local.page,limit:12,type:'all',grouped:true});if(!current())return;}
    const entries=(catalog.items || []).filter(i=>!i.resourceType);
    if(!local.key) {
      const stock=await ctx.view('inventory',{limit:12,filter:'stored'});
      if(!current())return;
      local.key=(stock.items || []).find(i=>!i.resourceType)?.key || entries[0]?.key || '';
    }
    let error='';
    if(local.key && (!local.data || Date.now()-local.loaded>3000)) {
      try{
        const data=await ctx.view('transfers',{key:local.key,direction:local.direction});
        if(!current())return;
        local.data=data;local.loaded=Date.now();
      }catch(failure){if(failure.name==='AbortError')throw failure;if(!current())return;error=failure.message;local.data=null;}
    }
    if(!current())return;
    const {esc,icon,presentationName,number}=ctx,data=local.data;
    const materialButton=i=>`<button data-transfer-material="${esc(i.key)}" class="${i.key===local.key?'active':''}" title="${esc(i.name)} · ${esc(i.registry)}">${icon(i)}<span><strong>${presentationName(i)}</strong><small>${i.fluid?'流体':'物品'} · ${esc(i.mod || '')}</small></span></button>`;
    const groupedMaterials=await window.webCatalogGroups.render('transfers:'+ctx.device,{...catalog,items:entries},{api:ctx.api,q:local.q,limit:12,esc,icon,item:materialButton,current,refresh:ctx.render});
    if(!current())return;
    if(data)window.webPresentations.apply(data);
    const visible=data?filtered(data):null;
    const layoutKey=visible?JSON.stringify([data.root,...visible.nodes.map(n=>n.id),...visible.edges.map(e=>e.id)]):'';
    const material=data?.resource || entries.find(i=>i.key===local.key);
    const picker=`<aside class="transfer-picker"><h2>诊断材料</h2><input id="transfer-search" type="search" value="${esc(local.q)}" placeholder="搜索物品、流体或拼音" aria-label="搜索诊断材料" maxlength="200"><div class="transfer-materials">${groupedMaterials || '<p class="muted small">没有匹配的物品或流体</p>'}</div><div class="transfer-pagination"><button data-transfer="previous" ${local.page?'':'disabled'} aria-label="上一页">←</button><span>${local.page+1} / ${Math.max(1,Math.ceil(catalog.total/12))}</span><button data-transfer="next" ${(local.page+1)*12>=catalog.total?'disabled':''} aria-label="下一页">→</button></div></aside>`;
    const graphNodes=visible?.nodes.map(n=>`<button class="transfer-node ${n.id===data.root?'root':''} ${n.kind==='container'?'container':''}" data-transfer-node="${esc(n.id)}" title="${esc(n.name)} · 维度 ${esc(n.dimension)} · ${esc(n.location)}"><span class="transfer-node-type">${n.id===data.root?'起始网络':n.kind==='network'?'AE 网络':'中间容器'}</span><strong>${esc(n.name)}</strong><small>维度 ${esc(n.dimension)} · ${esc(n.location)}</small><span class="transfer-node-state">${n.kind==='network'?'已授权 · 在线':n.network?esc(n.network):'已加载'}</span></button>`).join('') || '';
    const body=visible?`<div class="transfer-summary"><div class="transfer-selected-material">${icon(material)}<div><strong>${presentationName(material)}</strong><small>${material.fluid?'流体 · mB':'物品'}${material.tagged?' · 精确 NBT 变体':''}</small></div></div><span><b>${data.networkCount}</b> 个网络 · <b>${visible.edges.length}</b> 条连接</span><span class="transfer-live">传输观察中</span></div>${data.limited || data.skipped?`<div class="transfer-notice" role="status">${data.limited?'达到扫描或展示上限，结果不完整。':''}${data.skipped?'有 '+data.skipped+' 处离线、未授权或读取失败的连接被跳过。':''}</div>`:''}<div class="transfer-canvas-wrap"><div id="transfer-viewport" class="transfer-viewport" data-layout="${esc(layoutKey)}" tabindex="0" aria-label="材料跨网络传输关系图"><div class="transfer-stage"><svg class="transfer-lines"><defs><marker id="transfer-arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto-start-reverse"><path d="M0 0L8 4L0 8Z"/></marker></defs><g class="transfer-paths"></g></svg>${graphNodes}</div></div>${!visible.edges.length?'<div class="transfer-empty" role="status">'+(local.mode==='observed'?'尚未记录到该材料的实际传输':'该材料暂无可识别的跨网络连接')+'</div>':''}<div class="transfer-map-controls">${tool('plus','放大','zoom-in')}${tool('minus','缩小','zoom-out')}<span id="transfer-scale">100%</span>${tool('fit','查看全图','fit')}${tool('focus','定位起始网络','focus')}</div></div><div class="transfer-legend"><span class="observed">已观测传输</span><span class="idle">配置路径 · 暂无记录</span><span class="conditional">条件控制</span><span class="blocked">未激活</span></div>`:`<div class="transfer-empty-page" role="status"><h2>${error?'暂时无法读取诊断':'选择诊断材料'}</h2><p>${esc(error || '暂无可用的物品或流体')}</p><button data-transfer="refresh">${glyph('refresh')}重新读取</button></div>`;
    ctx.replace(`<div class="page-heading transfer-heading"><h1>网络诊断</h1><div class="transfer-heading-tools"><label class="sr-only" for="transfer-direction">追踪方向</label><select id="transfer-direction"><option value="out" ${local.direction==='out'?'selected':''}>从当前网络流出</option><option value="in" ${local.direction==='in'?'selected':''}>流入当前网络</option><option value="both" ${local.direction==='both'?'selected':''}>全部上下游</option></select><div class="tabs"><button data-transfer-mode="all" class="${local.mode==='all'?'selected':''}">全部路径</button><button data-transfer-mode="observed" class="${local.mode==='observed'?'selected':''}">已观测传输</button></div>${tool('download','下载诊断数据','download')}${tool('refresh','重新扫描','refresh')}</div></div><div class="transfer-workspace">${picker}<section class="transfer-map">${body}</section>${visible?inspector(visible,ctx):''}</div>`);
    if(visible)mount(document.getElementById('transfer-viewport'),visible);
  }
  function filtered(data){
    if(state.mode==='all')return data;
    const edges=data.edges.filter(e=>BigInt(e.amount || '0')>0),ids=new Set([data.root,...edges.flatMap(e=>[e.from,e.to])]);
    return {...data,edges,nodes:data.nodes.filter(n=>ids.has(n.id))};
  }
  function transform(value,animate=false) {
    if(!viewport)return;
    const selection=d3.select(viewport);
    (animate?selection.transition().duration(180):selection).call(behavior.transform,value);
  }
  function fit(animate=true) {
    if(!viewport || !graph)return;
    const box=graph.graph(),k=Math.max(.15,Math.min(1,(viewport.clientWidth-48)/box.width,(viewport.clientHeight-48)/box.height));
    transform(d3.zoomIdentity.translate((viewport.clientWidth-box.width*k)/2,(viewport.clientHeight-box.height*k)/2).scale(k),animate);
  }
  function focus() {
    if(!viewport || !state.data || !graph.hasNode(state.data.root))return;
    const node=graph.node(state.data.root),k=Math.max(.65,d3.zoomTransform(viewport).k);
    transform(d3.zoomIdentity.translate(viewport.clientWidth/2-node.x*k,viewport.clientHeight/2-node.y*k).scale(k),true);
  }
  function mount(element,data) {
    if(!element)return;
    if(viewport!==element || layout!==element.dataset.layout) {
      observer?.disconnect();
      if(viewport)d3.select(viewport).interrupt().on('.zoom',null);
      viewport=element;stage=element.querySelector('.transfer-stage');layout=element.dataset.layout;
      graph=new dagre.graphlib.Graph({multigraph:true}).setGraph({rankdir:'LR',nodesep:40,ranksep:94,marginx:36,marginy:40}).setDefaultEdgeLabel(()=>({}));
      for(const node of data.nodes)graph.setNode(node.id,{width,height});
      data.edges.forEach(edge=>graph.setEdge(edge.from,edge.to,{edge,width:132,height:38},edge.id));
      dagre.layout(graph);
      for(const node of element.querySelectorAll('.transfer-node')){
        const box=graph.node(node.dataset.transferNode);node.style.left=(box.x-width/2)+'px';node.style.top=(box.y-height/2)+'px';
      }
      const size=graph.graph();stage.style.width=size.width+'px';stage.style.height=size.height+'px';
      const svg=d3.select(element.querySelector('svg')).attr('width',size.width).attr('height',size.height),paths=svg.select('.transfer-paths');paths.selectAll('*').remove();
      const line=d3.line().x(p=>p.x).y(p=>p.y).curve(d3.curveBasis);
      for(const id of graph.edges()){
        const link=graph.edge(id),group=paths.append('g').attr('data-transfer-edge',link.edge.id).attr('role','button').attr('tabindex','0');
        group.append('path').attr('d',line(link.points)).attr('class','transfer-edge-hit');
        group.append('path').attr('d',line(link.points)).attr('class','transfer-edge-line').attr('marker-end','url(#transfer-arrow)');
        group.append('rect').attr('x',link.x-73).attr('y',link.y-20).attr('width',146).attr('height',40).attr('rx',3);
        group.append('text').attr('x',link.x).attr('y',link.y-2).attr('text-anchor','middle').attr('class','transfer-edge-kind');
        group.append('text').attr('x',link.x).attr('y',link.y+14).attr('text-anchor','middle').attr('class','transfer-edge-count');
        group.append('title');
      }
      behavior=d3.zoom().scaleExtent([.15,2]).extent(()=>[[0,0],[element.clientWidth,element.clientHeight]])
        .filter(event=>event.type==='wheel'||!event.target.closest?.('button,[data-transfer-edge]'))
        .on('zoom',event=>{
          if(viewport!==element)return;
          stage.style.transform=`translate(${event.transform.x}px,${event.transform.y}px) scale(${event.transform.k})`;
          const label=document.getElementById('transfer-scale');if(label)label.textContent=Math.round(event.transform.k*100)+'%';
        });
      d3.select(element).call(behavior).on('dblclick.zoom',null);
      const initial=graph.node(data.root),k=.9;
      transform(d3.zoomIdentity.translate(Math.min(180,element.clientWidth*.25)-initial.x*k,element.clientHeight/2-initial.y*k).scale(k));
      let previousWidth=element.clientWidth,previousHeight=element.clientHeight;
      observer=new ResizeObserver(()=>{
        if(viewport!==element || !element.clientWidth)return;
        const current=d3.zoomTransform(element);
        transform(d3.zoomIdentity.translate(current.x+(element.clientWidth-previousWidth)/2,current.y+(element.clientHeight-previousHeight)/2).scale(current.k));
        previousWidth=element.clientWidth;previousHeight=element.clientHeight;
      });observer.observe(element);
    }
    for(const node of element.querySelectorAll('.transfer-node'))node.classList.toggle('selected',node.dataset.transferNode===state.selected);
    const edges=new Map(data.edges.map(e=>[e.id,e]));
    for(const group of element.querySelectorAll('g[data-transfer-edge]')){
      const edge=edges.get(group.dataset.transferEdge);if(!edge)continue;
      group.setAttribute('class',edgeClass(edge)+(state.selected===edge.id?' selected':''));
      group.setAttribute('aria-label',(kinds[edge.kind] || edge.kind)+'，'+status(edge));
      group.querySelector('.transfer-edge-kind').textContent=kinds[edge.kind] || edge.kind;
      group.querySelector('.transfer-edge-count').textContent=BigInt(edge.amount || '0')>0?'累计 '+window.webNumbers.quantity(edge.amount)+(data.resource.fluid?' mB':''):status(edge);
      group.querySelector('title').textContent=status(edge)+'\n累计 '+window.webNumbers.full(edge.amount)+(data.resource.fluid?' mB':'')+'\n维度 '+edge.dimension+' · '+edge.location+' · '+edge.side;
    }
    const scale=document.getElementById('transfer-scale');if(scale)scale.textContent=Math.round(d3.zoomTransform(element).k*100)+'%';
  }
  async function rerender(){if(context?.current())await context.render();}
  document.addEventListener('click',async event=>{
    if(!context?.current())return;
    const button=event.target.closest('[data-transfer],[data-transfer-node],[data-transfer-edge],[data-transfer-material],[data-transfer-mode]');
    if(!button || button.disabled)return;
    if(button.dataset.transferNode || button.dataset.transferEdge){state.selected=button.dataset.transferNode || button.dataset.transferEdge;await rerender();return;}
    if(button.dataset.transferMaterial){state.key=button.dataset.transferMaterial;state.data=null;state.selected='';state.revision++;await rerender();return;}
    if(button.dataset.transferMode){state.mode=button.dataset.transferMode;await rerender();return;}
    switch(button.dataset.transfer) {
      case 'refresh':state.loaded=0;context.fresh();await rerender();break;
      case 'previous':state.page=Math.max(0,state.page-1);await rerender();break;
      case 'next':state.page++;await rerender();break;
      case 'fit':fit();break;
      case 'focus':focus();break;
      case 'zoom-in':case 'zoom-out':if(viewport)d3.select(viewport).transition().duration(160).call(behavior.scaleBy,button.dataset.transfer==='zoom-in'?1.25:.8);break;
      case 'download':if(state.data){const url=URL.createObjectURL(new Blob([JSON.stringify(state.data,null,2)],{type:'application/json'})),a=document.createElement('a');a.href=url;a.download='network-diagnostic-'+Date.now()+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}break;
    }
  });
  document.addEventListener('keydown',event=>{
    if(!context?.current())return;
    const edge=event.target.closest('[data-transfer-edge]');
    if(edge && ['Enter',' '].includes(event.key)){event.preventDefault();edge.dispatchEvent(new MouseEvent('click',{bubbles:true}));}
    else if(event.target===viewport){if(event.key==='+')d3.select(viewport).call(behavior.scaleBy,1.25);if(event.key==='-')d3.select(viewport).call(behavior.scaleBy,.8);}
  });
  document.addEventListener('input',event=>{
    if(event.target.id!=='transfer-search' || !context?.current())return;
    state.q=event.target.value;state.page=0;state.revision++;clearTimeout(searchTimer);
    if(!event.isComposing)searchTimer=setTimeout(rerender,280);
  });
  document.addEventListener('compositionend',event=>{if(event.target.id==='transfer-search' && context?.current()){state.q=event.target.value;state.revision++;clearTimeout(searchTimer);searchTimer=setTimeout(rerender,280);}});
  document.addEventListener('change',async event=>{if(event.target.id==='transfer-direction' && context?.current()){state.direction=event.target.value;state.data=null;state.selected='';state.revision++;await rerender();}});
  window.addEventListener('web-session',event=>{if(!event.detail.authenticated)reset();});
  return {render,leave,reset,select};
})();
