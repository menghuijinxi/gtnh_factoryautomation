"use strict";
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http'),crypto=require('node:crypto'),{chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',rows=Array.from({length:135},(_,n)=>{const key=crypto.createHash('sha256').update(String(n)).digest('hex');return{key,presentationKey:key,name:'电路 '+String(n).padStart(3,'0'),registry:'fixture:item'+n,count:n===0?'9223372036854775807':String(1000+n),craftable:true,description:[],icon:''};});
let snapshots=0,queries=0,revision='1',revoked=false,transientFailure=false;
let releaseFirst,releaseFull;
const firstGate=new Promise(resolve=>releaseFirst=resolve);
const fullGate=new Promise(resolve=>releaseFull=resolve);
const assets=[];
const server=http.createServer(async(req,res)=>{
 const url=new URL(req.url,'http://localhost'),params=Object.fromEntries(url.searchParams);
 const json=(value,status=200)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(value));};
 if(url.pathname==='/api/v1/devices')return json({devices:revoked?[]:[{id:'network',type:'factoryautomation:ae',name:'测试网络',canCraft:true,canEdit:true}],diagnostics:[]});
 if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
 if(url.pathname.endsWith('/views/interfaces'))return json({interfaces:[],total:0});
 if(url.pathname.endsWith('/views/inventory')){
  queries++;if(revoked)return json({error:'forbidden'},403);
  if(transientFailure)return json({error:'web_busy'},503);
  assert.equal(params.sync,'1');
  if(!params.epoch){snapshots++;await firstGate;return json({inventorySync:1,epoch:'network',version:revision,reset:true,full:true,more:true,cursor:70,until:135,items:rows.slice(0,70),removed:[]});}
  if(params.cursor){await fullGate;return json({inventorySync:1,epoch:'network',version:revision,full:true,more:false,until:135,items:rows.slice(70),removed:[]});}
  return json({inventorySync:1,epoch:'network',version:revision,full:false,more:false,items:revision==='2'?[{...rows[0],count:'17'}]:[],removed:[]});
 }
 if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
 if(url.pathname==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
 const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
 if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){
  assets.push(url.pathname);res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':file.endsWith('.tsv')?'text/plain':'text/html');return res.end(fs.readFileSync(file));
 }
 res.writeHead(404);res.end();
});
(async()=>{let browser;
 try{
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));browser=await chromium.launch({headless:true,channel:'msedge'});
  const page=await browser.newPage({viewport:{width:1440,height:900}}),errors=[];page.on('pageerror',error=>errors.push(error.message));
  await page.goto('http://127.0.0.1:'+server.address().port);await page.locator('#search-inventory').waitFor();
  await page.locator('#search-inventory').fill('dianlu');
  await page.evaluate(()=>window.dispatchEvent(new CustomEvent('web-session',{detail:window.webSession})));
  await page.waitForTimeout(350);releaseFirst();await page.locator('.item-card').first().waitFor();
  assert.equal(await page.locator('[data-inventory-sync]').getAttribute('data-inventory-sync'),'pending','First batch is displayed before the final full page arrives');
  await page.locator('#search-inventory').fill('dianlu');await page.waitForTimeout(350);
  assert.equal(await page.locator('.item-card').count(),60,'Searching while a full page is pending must retain the received stock');
  await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')));
  await page.locator('.sidebar [data-page="interfaces"]').click();
  await page.waitForFunction(()=>document.querySelector('#content').dataset.page==='interfaces'&&document.querySelector('#content').getAttribute('aria-busy')==='false');
  await page.locator('.sidebar [data-page="inventory"]').click();await page.locator('.item-card').first().waitFor();
  releaseFull();await page.waitForFunction(()=>document.querySelector('[data-inventory-sync]')?.dataset.inventorySync==='complete');
  assert.ok(!/abort|cancel/i.test(await page.locator('#toast').textContent()),'Normal page/search changes must not show raw cancellation errors');
  assert.equal(snapshots,1);assert.equal(queries,3);assert.ok(!assets.some(url=>/\/(d3|dagre)\.js$/.test(url)),'Stock view must not download graph libraries');
  await page.selectOption('#sort','count');await page.waitForFunction(key=>document.querySelector('.item-card').dataset.key===key,rows[0].key);
  const count=queries;
  await page.locator('[data-do="next"]').first().click();await page.locator('[data-do="prev"]').first().click();
  await page.locator('#search-inventory').fill('dianlu');await page.waitForTimeout(400);assert.equal(await page.locator('.item-card').count(),60);assert.equal(queries,count);
  await page.locator('#search-inventory').fill('');await page.waitForTimeout(350);
  await page.locator('#craft-amount').fill('23');await page.locator('#craft-amount').focus();
  revision='2';await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')));
  await page.waitForFunction(()=>document.querySelector('.detail .properties').textContent.includes('17'));
  assert.equal(await page.locator('#craft-amount').inputValue(),'23');assert.equal(await page.evaluate(()=>document.activeElement.id),'craft-amount');assert.equal(snapshots,1);
  transientFailure=true;await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')));
  await page.waitForFunction(()=>document.querySelector('#toast').textContent.includes('服务器忙'));
  assert.equal(await page.locator('.item-card').count(),60,'A transient refresh failure must keep received inventory visible');
  transientFailure=false;await page.locator('[data-do="refresh"]').first().click();
  await page.waitForFunction(()=>!document.querySelector('[data-inventory-sync]').textContent.includes('中断'));
  assert.equal(snapshots,1,'Retrying after an interruption must use the existing snapshot');
  revoked=true;await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')));
  await page.waitForFunction(()=>document.querySelectorAll('.item-card').length===0);
  assert.equal(await page.evaluate(()=>window.webInventory.view('network',{},async()=>{throw new Error('forbidden');}).then(()=>false,()=>true)),true,'Revocation must clear the local inventory');
  fs.mkdirSync('build/verification/web-inventory',{recursive:true});await page.screenshot({path:'build/verification/web-inventory/revoked.png'});
  assert.deepEqual(errors,[]);console.log('PASS: first batch visible before full sync, search/navigation during delayed sync, no abort toast, snapshot+delta, local pinyin/sort/paging, input/focus retained, revoked permission clears stock');
 }finally{releaseFirst();releaseFull();await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
