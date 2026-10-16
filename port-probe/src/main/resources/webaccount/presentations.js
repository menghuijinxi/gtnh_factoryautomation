"use strict";
// Only the visible item presentations are requested. Inventory/permissions/amounts stay server-owned.
window.webPresentations = (() => {
  const cache=new Map(), observed=new Set(), visible=new Set();
  let session=null, controller=null, running=false, generation=0, cursor=0, scheduled=false;
  const retryTimers=new Map();
  const hash=/^[a-f0-9]{64}$/, iconPath=/^\/api\/v1\/icons\/[a-f0-9]{64}$/;
  const observer=new IntersectionObserver(entries=>entries.forEach(entry=>{
    if(entry.isIntersecting)visible.add(entry.target);else visible.delete(entry.target);
    schedule();
  }),{rootMargin:'80px'});
  function reset(value) {
    if(session?.uuid===value?.uuid && session?.authenticated===value?.authenticated){session=value;return;}
    controller?.abort();generation++;running=false;session=value;cache.clear();cursor=0;
    observer.disconnect();observed.clear();visible.clear();
    for(const timer of retryTimers.values())clearTimeout(timer);retryTimers.clear();
  }
  function remember(row) {
    if(!hash.test(row.presentationKey || '') || typeof row.name!=='string')return false;
    const previous=cache.get(row.presentationKey);
    cache.set(row.presentationKey,row);
    while(cache.size>8192)cache.delete(cache.keys().next().value);
    return !previous || previous.name!==row.name || previous.icon!==row.icon || previous.presentationRevision!==row.presentationRevision || JSON.stringify(previous.description)!==JSON.stringify(row.description);
  }
  // Fresh server responses seed the cache immediately; an older browser entry must not replace them.
  function accept(value,seen=new WeakSet()) {
    if(!value || typeof value!=='object' || seen.has(value))return value;
    seen.add(value);if(value.presentationKey)remember(value);
    for(const child of Object.values(value))accept(child,seen);
    return value;
  }
  function schedule() {
    if(scheduled)return;scheduled=true;
    queueMicrotask(()=>{scheduled=false;poll();});
  }
  function apply(value,seen=new WeakSet()) {
    if(!value || typeof value!=='object' || seen.has(value))return value;
    seen.add(value);
    if(value.presentationKey){const row=cache.get(value.presentationKey);if(row){value.name=row.name;value.description=row.description;value.icon=row.icon;value.presentationRevision=row.presentationRevision;}}
    for(const child of Object.values(value))apply(child,seen);
    return value;
  }
  function scan(demand=true) {
    for(const element of observed)if(!element.isConnected){observer.unobserve(element);observed.delete(element);visible.delete(element);}
    for(const element of document.querySelectorAll('[data-presentation-key]'))if(!observed.has(element)){observed.add(element);observer.observe(element);}
    patch();
    if(demand)schedule();
  }
  function patch() {
    for(const element of document.querySelectorAll('[data-presentation-name]')){
      const row=cache.get(element.dataset.presentationName);if(row && element.textContent!==row.name)element.textContent=row.name;
    }
    for(const element of document.querySelectorAll('[data-presentation-key]')){
      const row=cache.get(element.dataset.presentationKey);if(!row)continue;
      if(iconPath.test(row.icon || '')){
        if(element.tagName==='IMG'){
          if(element.getAttribute('src')?.split('?')[0]!==row.icon){element.dataset.iconRetries='0';element.style.opacity='';element.setAttribute('src',row.icon);}
        }
        else {const image=document.createElement('img');for(const attr of element.attributes)if(attr.name!=='aria-hidden')image.setAttribute(attr.name,attr.value);image.classList.remove('item-icon');image.src=row.icon;image.alt='';image.loading='lazy';element.replaceWith(image);}
      } else if(element.tagName==='IMG') {
        const placeholder=document.createElement('span');for(const attr of element.attributes)if(!['src','alt','loading'].includes(attr.name))placeholder.setAttribute(attr.name,attr.value);placeholder.className='item-icon';placeholder.textContent='?';element.replaceWith(placeholder);
      }
    }
    for(const element of document.querySelectorAll('[data-presentation-title]')){
      const row=cache.get(element.dataset.presentationTitle);if(!row)continue;
      element.title=[row.name,element.dataset.presentationQuantity || '',element.dataset.presentationIdentity || '',...(row.description || [])].filter(Boolean).join('\n');
    }
  }
  async function poll() {
    scan(false);if(!session?.authenticated || running || document.hidden)return;
    const keys=[...new Set([...visible].filter(el=>el.isConnected).map(el=>el.dataset.presentationKey).filter(key=>hash.test(key || '')))];
    if(!keys.length)return;
    const start=cursor%keys.length,batch=keys.concat(keys).slice(start,start+Math.min(64,keys.length));cursor=start+batch.length;
    const stamp=generation;running=true;controller=new AbortController();
    try {
      const response=await fetch('/api/v1/catalog/presentations',{method:'POST',credentials:'same-origin',cache:'no-store',signal:controller.signal,headers:{'Content-Type':'application/json','X-CSRF-Token':session.csrf},body:JSON.stringify({keys:batch})});
      if(!response.ok)return;
      const data=await response.json();if(stamp!==generation)return;
      let changed=false,groupsChanged=false;const changedKeys=[];
      for(const row of data.items || []){
        if(JSON.stringify(cache.get(row.presentationKey)?.catalogGroup)!==JSON.stringify(row.catalogGroup))groupsChanged=true;
        if(remember(row)){changed=true;changedKeys.push(row.presentationKey);}
      }
      if(changed)window.dispatchEvent(new CustomEvent('web-presentations-updated',{detail:{groupsChanged,keys:changedKeys}}));
      patch();
    } catch(error) {if(error.name!=='AbortError')console.debug('Item presentation lookup deferred');}
    finally {if(stamp===generation)running=false;}
  }
  document.addEventListener('error',event=>{
    const element=event.target;
    if(element.tagName!=='IMG' || !element.dataset.presentationKey || retryTimers.has(element))return;
    const source=element.getAttribute('src')?.split('?')[0];if(!iconPath.test(source || ''))return;
    const attempts=Number(element.dataset.iconRetries || 0);if(attempts>=4)return;
    element.style.opacity='0';
    const stamp=generation;
    retryTimers.set(element,setTimeout(()=>{
      retryTimers.delete(element);if(stamp!==generation || !element.isConnected || !session?.authenticated)return;
      element.dataset.iconRetries=String(attempts+1);
      element.src=source+'?retry='+(attempts+1);
    },[250,1000,3000,10000][attempts]));
  },true);
  document.addEventListener('load',event=>{if(event.target.tagName==='IMG' && event.target.dataset.presentationKey)event.target.style.opacity='';},true);
  document.addEventListener('visibilitychange',()=>{if(!document.hidden)schedule();});
  setInterval(poll,1000);
  return {reset,accept,apply,scan,patch};
})();
