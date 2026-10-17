"use strict";
// Session memory only. Server-side permission checks and crafting validation remain authoritative.
window.webInventory=(()=>{
  const states=new Map(), readings=new Map();
  let identity='', generation=0, dictionary;
  const normalize=value=>String(value??'').replace(/§./g,'').replace(/[üÜǖǘǚǜǕǗǙǛ]/g,'v').normalize('NFKD').replace(/\p{M}/gu,'').toLowerCase().replace(/[\s'’_-]+/g,'');
  function reset(session){const next=session?.authenticated?session.uuid:'';if(next===identity)return;identity=next;generation++;for(const state of states.values())state.controller.abort();states.clear();}
  function drop(device){const state=states.get(device);states.delete(device);state?.controller.abort();}
  function notify(state,error){if(states.get(state.device)===state)window.dispatchEvent(new CustomEvent('web-inventory-updated',{detail:{device:state.device,error}}));}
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
  function synchronize(state,fetchView,force){
    if(state.pending)return state.pending;
    if(state.ready&&!force)return Promise.resolve();
    const stamp=generation;
    const pending=(async()=>{
      let rounds=0;
      try{
      do {
        const params={sync:'1',batch:state.ready?'1':'0',...(state.epoch?{epoch:state.epoch,version:state.version,presentationEpoch:state.presentationEpoch||'',presentationVersion:state.presentationVersion||'0'}:{}),...(state.cursor!==undefined?{cursor:state.cursor,until:state.until}:{}),...(state.through!==undefined?{through:state.through,presentationThrough:state.presentationThrough}:{}),...seen(state)};
        const data=await fetchView(params,state.controller.signal);
        if(stamp!==generation||states.get(state.device)!==state)throw new DOMException('Inventory view changed','AbortError');
        if(data.inventorySync!==1){state.legacy=true;state.ready=true;state.loaded=true;state.first.resolve();return;}
        let changed=!!data.reset;
        if(data.reset){state.rows.clear();state.byPresentation.clear();state.epoch=data.epoch;state.loaded=false;}
        // Response arrays can contain repeated changes; server sends a single final state per identity.
        for(const key of data.removed||[])changed=forget(state,key)||changed;
        for(const row of data.items||[])changed=remember(state,row)||changed;
        for(const row of data.presentations||[])changed=remember(state,row)||changed;
        state.version=data.version;state.presentationEpoch=data.presentationEpoch;state.presentationVersion=data.presentationVersion;state.types=data.types??state.rows.size;if(changed){state.revision++;state.selection=null;}
        state.cursor=data.cursor;state.until=data.until;
        state.through=data.full?undefined:data.through;state.presentationThrough=data.full?undefined:data.presentationThrough;
        state.ready=true;state.error=null;state.first.resolve();notify(state);
        if(!data.more&&!data.full)break;
        // Replay changes since the first page before publishing a complete snapshot.
        if(++rounds>1000)throw new Error('库存变化过快，请稍后重试。');
      }while(true);
      state.through=undefined;state.presentationThrough=undefined;state.loaded=true;state.checked=Date.now();notify(state);
      }catch(error){
        if(stamp===generation&&states.get(state.device)===state){
          if([401,403,404].includes(error.status))drop(state.device);
          else{state.error=error;if(state.ready)notify(state,error);}
        }
        throw error;
      }
    })();
    state.pending=pending;
    // After the first page the UI no longer awaits this work; keep failures handled until the next retry.
    const finished=()=>{if(state.pending===pending)state.pending=null;};pending.then(finished,finished);
    return pending;
  }
  async function view(device,params,fetchView,force=false){
    if(!states.has(device)){if(states.size>=4)drop(states.keys().next().value);let resolve;const promise=new Promise(done=>resolve=done);states.set(device,{device,rows:new Map(),byPresentation:new Map(),visible:[],version:'0',revision:0,checked:0,ready:false,loaded:false,controller:new AbortController(),first:{promise,resolve}});}
    const state=states.get(device),stamp=generation;
    const pending=synchronize(state,fetchView,force);
    if(!state.ready)await Promise.race([pending,state.first.promise]);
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
    return {items,selected,total:rows.length,types:state.types??state.rows.size,received:state.rows.size,syncing:!state.loaded,syncError:!!state.error};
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
