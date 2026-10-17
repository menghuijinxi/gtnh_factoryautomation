"use strict";
// Run the shipped cache against a versioned fixture; no game server or player account is contacted.
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),{performance}=require('node:perf_hooks');
const window={dispatchEvent(){},webPresentations:{apply(row){if(row.presentationKey==='p0'){row.name='电路装配线';row.description=['高级机器'];row.presentationRevision='new';}}}};
const context=vm.createContext({window,Map,Set,DOMException,AbortController,CustomEvent:class{},document:{},fetch:async()=>({ok:true,text:async()=>fs.readFileSync('port-probe/src/main/resources/webaccount/pinyin.tsv','utf8')})});
vm.runInContext(fs.readFileSync('port-probe/src/main/resources/webaccount/inventory.js','utf8'),context);
const cache=window.webInventory,source=Array.from({length:10000},(_,n)=>({key:'k'+n,presentationKey:'p'+n,name:'测试物品 '+n,registry:'fixture:item'+n,count:String(BigInt(Number.MAX_SAFE_INTEGER)+BigInt(n)),craftable:n%2===0,description:[]}));
source[0].count='9223372036854775807';source[1].count='9223372036854775806';
let requests=0,revision='1',full=0;
async function server(params){
 requests++;
 const batch=params.batch==='1'?1024:256;
 if(!params.epoch){full++;return {inventorySync:1,epoch:'network-1',version:revision,reset:true,full:true,until:source.length,cursor:batch,more:true,items:source.slice(0,batch),removed:[]};}
 if(params.cursor!==undefined){const end=Math.min(source.length,params.cursor+batch);return{inventorySync:1,epoch:'network-1',version:revision,full:true,until:source.length,...(end<source.length?{cursor:end}:{}),more:end<source.length,items:source.slice(params.cursor,end),removed:[]};}
 return{inventorySync:1,epoch:'network-1',version:revision,full:false,more:false,items:revision==='2'?[{...source[2],count:'9223372036854775807'}]:[],removed:revision==='2'?['k0']:[],presentations:revision==='3'?[{...source[8000],name:'超导电路装配线',description:['后台补齐中文']}]:[]};
}
(async()=>{
 cache.reset({authenticated:true,uuid:'account-1'});
 const begin=performance.now();await cache.view('network', {sort:'count',limit:60},server);await cache.refresh('network',server);
 const first=await cache.view('network', {sort:'count',limit:60},server);
 assert.equal(first.total,10000);assert.equal(first.items[0].key,'k0');assert.equal(first.items[1].key,'k1');assert.equal(full,1);
 const fetched=requests;
 for(let n=0;n<10;n++){const page=await cache.view('network',{sort:'count',offset:n*60,limit:60},server);assert.equal(page.items.length,60);}
 assert.equal(requests,fetched,'Local sort/paging must perform no inventory HTTP request');
 let found=await cache.view('network',{q:'ceshiwupin',limit:60},server);assert.equal(found.total,10000);
 found=await cache.view('network',{q:'cswp',filter:'craftable',limit:60},server);assert.equal(found.total,5000);
 cache.presentations(['p0']);found=await cache.view('network',{q:'dianluzhuangpeixian',limit:60},server);assert.equal(found.total,1);assert.equal(found.items[0].key,'k0');
 found=await cache.view('network',{q:'dlzpx',limit:60},server);assert.equal(found.total,1);
 assert.equal(requests,fetched,'Search and new presentation indices stay local');
 revision='2';await cache.refresh('network',server);
 const updated=await cache.view('network',{sort:'count',limit:60},server);assert.equal(updated.total,9999);assert.equal(updated.items[0].key,'k2');assert.equal(full,1);
 revision='3';await cache.refresh('network',server);
 const metadataRequests=requests;found=await cache.view('network',{q:'chaodaodianluzhuangpeixian',limit:60},server);
 assert.equal(found.total,1);assert.equal(found.items[0].key,'k8000');assert.equal(requests,metadataRequests,'Offscreen text updates invalidate local search without requesting inventory again');
 // Deduplicate two readers in the same page while a delta is in flight.
 let release,calls=0;const delayed=()=>{calls++;return new Promise(resolve=>release=resolve);};
 const a=cache.refresh('network',delayed),b=cache.refresh('network',delayed);assert.equal(calls,1);
 release({inventorySync:1,epoch:'network-1',version:'2',full:false,more:false,items:[],removed:[]});await Promise.all([a,b]);
 cache.reset({authenticated:false});cache.reset({authenticated:true,uuid:'account-2'});
 await cache.view('network',{limit:1},server);assert.equal(full,2,'A different account requires a new authorized snapshot');
 // Switching sessions while waiting must discard the old asynchronous reply.
 cache.drop('network');let finish;const pending=cache.view('network',{},()=>new Promise(resolve=>finish=resolve));
 cache.reset({authenticated:false});finish({inventorySync:1,epoch:'old',version:'1',reset:true,full:false,more:false,items:source.slice(0,1),removed:[]});
 await assert.rejects(pending,error=>error.name==='AbortError');
 console.log(JSON.stringify({status:'PASS',rows:source.length,initialRequests:fetched,localRequests:0,elapsedMs:Math.round(performance.now()-begin),checks:'BigInt, Chinese/pinyin, presentation index, delta removal, deduplication, session isolation'}));
})().catch(error=>{console.error(error);process.exitCode=1;});
