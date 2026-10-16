"use strict";
// Session memory only. Server-side permission checks and crafting validation remain authoritative.
window.webInventory=(()=>{
  const states=new Map(), readings=new Map();
  let identity='', generation=0, dictionary;
  const normalize=value=>String(value??'').replace(/§./g,'').replace(/[üÜǖǘǚǜǕǗǙǛ]/g,'v').normalize('NFKD').replace(/\p{M}/gu,'').toLowerCase().replace(/[\s'’_-]+/g,'');
  function reset(session){const next=session?.authenticated?session.uuid:'';if(next===identity)return;identity=next;generation++;states.clear();}
  function drop(device){states.delete(device);}
  async function loadDictionary(){
    if(!dictionary)dictionary=fetch('/webaccount/pinyin.tsv',{credentials:'same-origin'}).then(response=>{if(!response.ok)throw new Error('拼音词典读取失败');return response.text();}).then(text=>{
      for(const line of text.split('\n')){if(!line||line.startsWith('#'))continue;const [character,values]=line.trim().split('\t');if(values)readings.set(character,values.split(','));}
    }).catch(error=>{dictionary=null;throw error;});
    return dictionary;
  }
  function index(row){
    const raw=normalize([row.name,row.registry,row.mod,row.meta,row.search,...(row.description||[])].join('\n'));
    if(row._search?.raw===raw)return row._search;
    let full='',initial='';for(const character of raw){const syllable=readings.get(character)?.[0];full+=syllable||character;initial+=syllable?.[0]||character;}
    return row._search={raw,full,initial};
  }
  function matches(row,query){
    const {raw,full,initial}=index(row);
    if(raw.includes(query)||full.includes(query)||initial.includes(query))return true;
    if(!/[\u3400-\u9fff]/.test(raw))return false;
    const memo=new Map();
    function match(at,q){
      if(q===query.length)return true;if(at===raw.length)return false;
      const key=at+':'+q;if(memo.has(key))return memo.get(key);
      let found=query[q]===raw[at]&&match(at+1,q+1);
      if(!found)for(const value of readings.get(raw[at])||[])if(query.startsWith(value,q)&&match(at+1,q+value.length)||query[q]===value[0]&&match(at+1,q+1)){found=true;break;}
      memo.set(key,found);return found;
    }
    for(let at=0;at<raw.length;at++)if(match(at,0))return true;
    return false;
  }
  function remember(state,row){
    const existing=state.rows.get(row.key),updated={...existing,...row};
    if(existing?._search)updated._search=existing._search;
    state.rows.set(row.key,updated);
    if(!state.byPresentation.has(row.presentationKey))state.byPresentation.set(row.presentationKey,new Set());
    state.byPresentation.get(row.presentationKey).add(row.key);
    return !existing||['count','craftable','name','icon','presentationRevision','search'].some(key=>existing[key]!==updated[key])||JSON.stringify(existing.description)!==JSON.stringify(updated.description);
  }
  function forget(state,key){const row=state.rows.get(key);if(row){const group=state.byPresentation.get(row.presentationKey);group?.delete(key);if(!group?.size)state.byPresentation.delete(row.presentationKey);state.rows.delete(key);return true;}return false;}
  function seen(state){const params={};for(let i=0;i<state.visible.length;i+=3)params['seen'+(i/3)]=state.visible.slice(i,i+3).join(',');return params;}
  async function synchronize(state,fetchView,force){
    if(state.pending)return state.pending;
    if(state.loaded&&!force)return;
    const stamp=generation;
    const pending=(async()=>{
      let cursor,until,rounds=0;
      do {
        const params={sync:'1',...(state.epoch?{epoch:state.epoch,version:state.version,presentationEpoch:state.presentationEpoch||'',presentationVersion:state.presentationVersion||'0'}:{}),...(cursor!==undefined?{cursor,until}:{}),...seen(state)};
        const data=await fetchView(params);
        if(stamp!==generation||states.get(state.device)!==state)return;
        if(data.inventorySync!==1){state.legacy=true;state.loaded=true;return;}
        let changed=!!data.reset;
        if(data.reset){state.rows.clear();state.byPresentation.clear();state.epoch=data.epoch;}
        // Response arrays can contain repeated changes; server sends a single final state per identity.
        for(const key of data.removed||[])changed=forget(state,key)||changed;
        for(const row of data.items||[])changed=remember(state,row)||changed;
        for(const row of data.presentations||[])changed=remember(state,row)||changed;
        state.version=data.version;state.presentationEpoch=data.presentationEpoch;state.presentationVersion=data.presentationVersion;if(changed){state.revision++;state.selection=null;}
        cursor=data.cursor;until=data.until;
        if(!data.more&&!data.full)break;
        // Replay changes since the first page before publishing a complete snapshot.
        if(!data.more){cursor=undefined;until=undefined;}
        if(++rounds>1000)throw new Error('库存变化过快，请稍后重试。');
      }while(true);
      state.loaded=true;state.checked=Date.now();
    })();
    state.pending=pending;
    try{await pending;}catch(error){drop(state.device);throw error;}finally{if(state.pending===pending)state.pending=null;}
  }
  async function view(device,params,fetchView,force=false){
    if(!states.has(device)){if(states.size>=4)states.delete(states.keys().next().value);states.set(device,{device,rows:new Map(),byPresentation:new Map(),visible:[],version:'0',revision:0,checked:0,loaded:false});}
    const state=states.get(device),stamp=generation;
    await synchronize(state,fetchView,force);
    if(stamp!==generation||states.get(device)!==state)throw new DOMException('Inventory view changed','AbortError');
    if(state.legacy)return fetchView(params);
    const q=normalize(params.q),filter=params.filter||'all',sort=params.sort||'name';
    if(q)await loadDictionary();
    if(stamp!==generation||states.get(device)!==state)throw new DOMException('Inventory view changed','AbortError');
    const signature=JSON.stringify([q,filter,sort,state.revision]);
    if(state.selection?.signature!==signature){
      const rows=[...state.rows.values()].filter(row=>(filter!=='stored'||BigInt(row.count||'0')!==0n)&&(filter!=='craftable'||row.craftable)&&(!q||matches(row,q)));
      rows.sort(sort==='count'?(a,b)=>{const x=BigInt(a.count||'0'),y=BigInt(b.count||'0');return x===y?a.key.localeCompare(b.key):x>y?-1:1;}:(a,b)=>String(a.name).localeCompare(String(b.name),'zh-CN')||a.key.localeCompare(b.key));
      state.selection={signature,rows};
    }
    const rows=state.selection.rows,offset=Number(params.offset||0),limit=Number(params.limit||60),items=rows.slice(offset,offset+limit);
    const selected=state.rows.get(params.selected)||null;
    state.visible=[...new Set([...items.map(row=>row.key),...(selected?[selected.key]:[])])].slice(0,72);
    return {items,selected,total:rows.length,types:state.rows.size};
  }
  function presentations(keys){
    if(!keys?.length)return;
    const changed=new Set(keys);
    for(const state of states.values()){
      let updated=false;
      for(const key of changed)for(const id of state.byPresentation.get(key)||[]){window.webPresentations.apply(state.rows.get(id));updated=true;}
      if(updated){state.revision++;state.selection=null;}
    }
  }
  async function refresh(device,fetchView){const state=states.get(device);if(state&&!state.legacy)await synchronize(state,fetchView,true);}
  return {reset,drop,view,refresh,presentations,loadDictionary};
})();
window.webGraphLibraries=(()=>{
  let pending;
  function script(name){return new Promise((resolve,reject)=>{const element=document.createElement('script');element.src='/webaccount/'+name;element.onload=resolve;element.onerror=()=>{element.remove();reject(new Error('图形组件加载失败，请重试。'));};document.head.append(element);});}
  return ()=>pending||(pending=Promise.all([window.d3?null:script('d3.js'),window.dagre?null:script('dagre.js')]).catch(error=>{pending=null;throw error;}));
})();
