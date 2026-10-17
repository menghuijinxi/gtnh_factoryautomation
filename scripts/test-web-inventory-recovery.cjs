"use strict";
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const pending=()=>{let resolve,reject;const promise=new Promise((ok,no)=>{resolve=ok;reject=no;});return{promise,resolve,reject};};
const row=n=>({key:'k'+n,presentationKey:'p'+n,name:'库存 '+n,count:String(n+1),description:[]});
function fixture(){
 const events=[],window={dispatchEvent:event=>events.push(event),webPresentations:{apply:row=>row}};
 vm.runInNewContext(fs.readFileSync('port-probe/src/main/resources/webaccount/inventory.js','utf8'),{window,Map,Set,DOMException,AbortController,CustomEvent:class{constructor(type,options){this.type=type;this.detail=options?.detail;}},document:{},fetch:async()=>({ok:true,text:async()=>''})});
 window.webInventory.reset({authenticated:true,uuid:'fixture'});return{cache:window.webInventory,events};
}
const page=(extra={})=>({inventorySync:1,epoch:'network',version:'1',presentationEpoch:'texts',presentationVersion:'1',full:false,more:false,items:[],removed:[],...extra});
const flush=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
 const {cache,events}=fixture(),later=pending();let calls=0;
 const fetch=()=>++calls===1?Promise.resolve(page({reset:true,full:true,more:true,cursor:1,until:2,types:2,items:[row(0)]})):calls===2?later.promise:Promise.resolve(page());
 const initial=cache.view('network',{},fetch);
 await flush();
 const first=await Promise.race([initial,new Promise((_,reject)=>setTimeout(()=>reject(new Error('First inventory view waits for every page instead of showing its first batch')),200))]);
 assert.equal(first.items.length,1);assert.equal(first.syncing,true);
 later.reject(new TypeError('Failed to fetch'));await flush();
 let resumed;
 const complete=async params=>{resumed=params;return page({full:true,until:2,types:2,items:[row(1)]});};
 await cache.refresh('network',async params=>params.cursor!==undefined?complete(params):page());
 const restored=await cache.view('network',{},fetch);
 assert.equal(resumed.cursor,1,'Retry resumes the saved full cursor');assert.equal(restored.total,2);assert.equal(restored.syncing,false);
 assert.ok(events.some(event=>event.type==='web-inventory-updated'));
 // A cancelled old request must never evict a replacement cache for the same device.
 const old=pending();cache.drop('network');const abandoned=cache.view('network',{},()=>old.promise).catch(error=>error);
 await flush();cache.drop('network');
 await cache.view('network',{},async()=>page({reset:true,items:[row(8)]}));
 old.reject(new DOMException('signal is aborted without reason','AbortError'));await abandoned;await flush();
 const retained=await cache.view('network',{},async()=>{throw new Error('Replacement cache was deleted by an old request');});
 assert.equal(retained.items[0].key,'k8');
 // A steady stream of changes must not keep a refresh waiting for the live head forever.
 let deltaCalls=0;
 await cache.refresh('network',async params=>{
  assert.ok(++deltaCalls<8,'Delta synchronization chases the moving head indefinitely');
  return page({version:String(deltaCalls+1),through:params.through||'3',more:params.through===undefined,items:[{...row(8),count:String(deltaCalls+8)}]});
 });
 assert.equal(deltaCalls,2);
 const failed=fixture().cache;
 await assert.rejects(failed.view('network',{},()=>{throw new Error('offline');}),/offline/);
 const recovered=await failed.view('network',{},async()=>page({reset:true,items:[row(3)]}));
 assert.equal(recovered.items[0].key,'k3','Failure before the first reply must remain retryable');
 console.log('PASS: first batch visible, interrupted full sync resumes, old abort cannot evict new cache, bounded delta round');
})().catch(error=>{console.error(error);process.exitCode=1;});
