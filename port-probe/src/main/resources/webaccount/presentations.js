"use strict";
// Only the visible item presentations are requested. Inventory/permissions/amounts stay server-owned.
window.webPresentations = (() => {
  const cache=new Map(), observed=new Set(), visible=new Set();
  let session=null, controller=null, running=false, generation=0, cursor=0;
  const hash=/^[a-f0-9]{64}$/, iconPath=/^\/api\/v1\/icons\/[a-f0-9]{64}$/;
  const observer=new IntersectionObserver(entries=>entries.forEach(entry=>{
    if(entry.isIntersecting)visible.add(entry.target);else visible.delete(entry.target);
  }),{rootMargin:'80px'});
  function reset(value) {
    if(session?.uuid===value?.uuid && session?.authenticated===value?.authenticated){session=value;return;}
    controller?.abort();generation++;running=false;session=value;cache.clear();cursor=0;
    observer.disconnect();observed.clear();visible.clear();
  }
  function apply(value,seen=new WeakSet()) {
    if(!value || typeof value!=='object' || seen.has(value))return value;
    seen.add(value);
    if(value.presentationKey){const row=cache.get(value.presentationKey);if(row){value.name=row.name;value.description=row.description;value.icon=row.icon;value.presentationRevision=row.presentationRevision;}}
    for(const child of Object.values(value))apply(child,seen);
    return value;
  }
  function scan() {
    for(const element of observed)if(!element.isConnected){observer.unobserve(element);observed.delete(element);visible.delete(element);}
    for(const element of document.querySelectorAll('[data-presentation-key]'))if(!observed.has(element)){observed.add(element);observer.observe(element);}
    patch();
  }
  function patch() {
    for(const element of document.querySelectorAll('[data-presentation-name]')){
      const row=cache.get(element.dataset.presentationName);if(row && element.textContent!==row.name)element.textContent=row.name;
    }
    for(const element of document.querySelectorAll('[data-presentation-key]')){
      const row=cache.get(element.dataset.presentationKey);if(!row)continue;
      if(iconPath.test(row.icon || '')){
        if(element.tagName==='IMG'){if(element.getAttribute('src')!==row.icon)element.setAttribute('src',row.icon);}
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
    scan();if(!session?.authenticated || running || document.hidden)return;
    const keys=[...new Set([...visible].filter(el=>el.isConnected).map(el=>el.dataset.presentationKey).filter(key=>hash.test(key || '')))];
    if(!keys.length)return;
    const start=cursor%keys.length,batch=keys.concat(keys).slice(start,start+Math.min(64,keys.length));cursor=start+batch.length;
    const stamp=generation;running=true;controller=new AbortController();
    try {
      const response=await fetch('/api/v1/catalog/presentations',{method:'POST',credentials:'same-origin',cache:'no-store',signal:controller.signal,headers:{'Content-Type':'application/json','X-CSRF-Token':session.csrf},body:JSON.stringify({keys:batch})});
      if(!response.ok)return;
      const data=await response.json();if(stamp!==generation)return;
      for(const row of data.items || [])if(hash.test(row.presentationKey || '') && typeof row.name==='string')cache.set(row.presentationKey,row);
      while(cache.size>8192)cache.delete(cache.keys().next().value);
      window.dispatchEvent(new CustomEvent('web-presentations-updated'));
      patch();
    } catch(error) {if(error.name!=='AbortError')console.debug('Item presentation lookup deferred');}
    finally {if(stamp===generation)running=false;}
  }
  setInterval(poll,3000);
  return {reset,apply,scan,patch};
})();
