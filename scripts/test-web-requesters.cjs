"use strict";
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',output='build/verification/web-requester-search';
const item=(key,name,extra={})=>({key,name,count:'1',registry:'test:'+key,meta:0,...extra});
const materials=[item('dust','铟合金粉'),item('water','水',{fluid:true}),item('air','风之源质',{resourceType:'essentia',unit:'源质'})];
let canEdit=true,canCraft=true,denied=false,forcedError='',writes=[],revision=1,reads=0;
let slots=[{slot:0,item:materials[0],quantity:'2000000',batch:'1000000',enabled:true,state:'Idle'},...Array.from({length:4},(_,i)=>({slot:i+1}))];
const rows=()=>Array.from({length:24},(_,i)=>({id:'r'+i,name:i?'ME 请求器 '+i:'原料补货',location:(10+i)+', 7, -5',dimension:0,active:i!==2,slots:slots.map(s=>({...s,revision:'revision-'+revision}))}));
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=(data,status=200)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'验证网络',location:'13, 7, -5',canEdit,canCraft}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
  if(url.pathname==='/api/v1/catalog/items'){
    assert.equal(url.searchParams.get('type'),'all');
    const q=url.searchParams.get('q')||'',items=materials.filter(i=>i.name.includes(q));
    return json({items,total:items.length});
  }
  if(url.pathname.endsWith('/views/requesters')){
    reads++;if(denied)return json({error:'forbidden'},403);
    const q=url.searchParams.get('q')||'',filtered=rows().filter(r=>r.name.includes(q)||r.slots.some(s=>s.item?.name.includes(q)));
    const offset=Number(url.searchParams.get('offset')||0),limit=Number(url.searchParams.get('limit')||20);
    return json({requesters:filtered.slice(offset,offset+limit),total:filtered.length});
  }
  if(url.pathname.endsWith('/actions/requester-update')){
    let body='';for await(const part of req)body+=part;const data=JSON.parse(body);writes.push(data);
    await new Promise(resolve=>setTimeout(resolve,160));
    if(!canEdit||!canCraft)return json({error:'forbidden'},403);
    if(forcedError)return json({error:forcedError},409);
    if(data.revision!=='revision-'+revision)return json({error:'requester_changed'},409);
    slots[data.slot]=data.operation==='clear'?{slot:data.slot}:{slot:data.slot,item:materials.find(i=>i.key===data.key),quantity:data.quantity,batch:data.batch,enabled:data.enabled,state:data.enabled?'Idle':'None'};
    revision++;return json({ok:true});
  }
  if(url.pathname==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
  if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'text/html');return res.end(fs.readFileSync(file));}
  res.writeHead(404);res.end();
});
(async()=>{
  let browser;
  try{
    fs.mkdirSync(output,{recursive:true});await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1920,height:1080}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port+'/#requesters');
    await page.locator('.requester-card').first().waitFor();
    assert.equal(await page.locator('.sidebar a.active').innerText(),'请求终端');
    assert.equal(await page.locator('.requester-card').count(),20);
    assert.equal(await page.locator('#requester-r0 .requester-slot').count(),5);
    const edit=slot=>page.locator('#requester-r0 [data-do="requester-edit"][data-slot="'+slot+'"]');
    await edit(0).click();
    assert.equal(await page.locator('#requester-quantity-preview').innerText(),'200万');
    assert.equal(await page.locator('#requester-batch-preview').innerText(),'100万');
    for(const [value,preview] of [['10000','1万'],['100000000','1亿'],['123456789','1亿 2345万 6789'],['0','0（不发起请求）'],['','请输入非负整数']]){
      await page.locator('#requester-quantity').fill(value);
      assert.equal(await page.locator('#requester-quantity-preview').innerText(),preview);
    }
    await page.locator('#requester-quantity').fill('9007199254740993');
    assert.equal(await page.locator('#requester-quantity-preview').innerText(),'9007万亿 1992亿 5474万 993');
    await page.locator('#requester-batch').fill('9223372036854775807');
    assert.equal(await page.locator('#requester-batch-preview').innerText(),'922亿亿 3372万亿 368亿 5477万 5807');
    await page.locator('#requester-enabled').uncheck();
    await page.locator('[data-do="requester-save"]').evaluate(el=>{el.click();el.click();});
    await page.waitForFunction(()=>!document.getElementById('modal').open);
    assert.equal(writes.length,1);assert.equal(writes[0].quantity,'9007199254740993');assert.equal(writes[0].batch,'9223372036854775807');assert.equal(writes[0].enabled,false);
    await edit(0).click();assert.equal(await page.locator('#requester-quantity').inputValue(),'9007199254740993');
    await page.locator('#requester-quantity').fill('9223372036854775808');
    assert.equal(await page.locator('#requester-quantity-preview').innerText(),'数量超出上限');
    await page.locator('[data-do="requester-save"]').click();
    await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('9223372036854775807'));
    assert.equal(writes.length,1);
    await page.locator('#requester-quantity').fill('1000');forcedError='requester_changed';
    await page.locator('[data-do="requester-save"]').click();await page.waitForFunction(()=>!document.getElementById('modal').open);
    await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('其他地方修改'));
    assert.equal(slots[0].quantity,'9007199254740993');forcedError='';
    await edit(1).click();await page.locator('#requester-quantity').fill('144000');await page.locator('#requester-batch').fill('144');
    await page.locator('#requester-item-search').fill('水');await page.locator('[data-do="requester-pick"][data-key="water"]').waitFor();
    await page.locator('[data-do="requester-pick"][data-key="water"]').click();
    assert.equal(await page.locator('#requester-quantity').inputValue(),'144000');
    assert.equal(await page.locator('#requester-quantity-preview').innerText(),'14万 4000 mB');
    assert.ok((await page.locator('.requester-fields').innerText()).includes('mB'));
    await page.locator('#requester-enabled').check();await page.locator('[data-do="requester-save"]').click();
    await page.waitForFunction(()=>!document.getElementById('modal').open);assert.equal(slots[1].item.key,'water');assert.equal(slots[1].quantity,'144000');
    await edit(1).click();forcedError='requester_busy';await page.locator('[data-do="requester-clear"]').click();
    await page.waitForFunction(()=>!document.getElementById('modal').open);assert.equal(slots[1].item.key,'water');
    forcedError='';await edit(1).click();await page.locator('[data-do="requester-clear"]').click();
    await page.waitForFunction(()=>!document.getElementById('modal').open);assert.equal(slots[1].item,undefined);
    await page.locator('[data-pagination="requesters"] [data-do="next"]').click();await page.waitForFunction(()=>document.querySelectorAll('.requester-card').length===4);
    await page.locator('[data-pagination="requesters"] [data-do="next"]').click();await page.waitForFunction(()=>document.querySelectorAll('.requester-card').length===20);
    await page.locator('#search-requesters').fill('原料补货');await page.waitForFunction(()=>document.querySelectorAll('.requester-card').length===1);
    await page.locator('#search-requesters').fill('没有这台请求器');await page.waitForFunction(()=>document.querySelectorAll('.requester-card').length===0);
    assert.ok(await page.locator('#search-requesters').isVisible(),'Keep search visible with no matches');
    await page.locator('#search-requesters').fill('');await page.waitForFunction(()=>document.querySelectorAll('.requester-card').length===20);
    const before=reads;slots[0].state='Craft';slots[0].enabled=true;
    await page.waitForFunction(()=>document.querySelector('#requester-r0').textContent.includes('计算 / 合成中'),{},{timeout:10000});assert.ok(reads>before,'Status polling must refresh native state');
    for(const [width,height] of [[1920,1080],[3840,2160],[390,844]]){
      await page.setViewportSize({width,height});await page.evaluate(()=>scrollTo(0,0));
      assert.ok(await page.locator('#search-requesters').evaluate(el=>{
        const frame=el.closest('.search-field'),style=getComputedStyle(frame),box=el.getBoundingClientRect();
        return parseFloat(style.borderTopWidth)>=1 && style.backgroundColor==='rgb(255, 255, 255)' && box.width>=180 && box.height>=40 && box.top>=0 && box.bottom<=innerHeight;
      }),'Search needs a visible border, background and usable size at '+width);
      await page.screenshot({path:output+'/requesters-'+width+'.png'});
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'List overflow at '+width);
      await edit(0).click();await page.screenshot({path:output+'/editor-'+width+'.png'});
      assert.ok(await page.evaluate(()=>document.getElementById('modal').scrollWidth<=document.getElementById('modal').clientWidth),'Editor overflow at '+width);
      await page.locator('#modal [data-do="close"]').first().click();
    }
    canCraft=false;await page.locator('[data-do="refresh"]').click();await page.waitForFunction(()=>document.querySelector('.requester-slot')?.disabled);
    assert.ok((await page.locator('.requester-workspace').innerText()).includes('只读'));
    const count=writes.length;await edit(0).evaluate(el=>el.click());assert.equal(writes.length,count);
    canCraft=true;denied=true;await page.locator('[data-do="refresh"]').click();
    await page.waitForFunction(()=>document.querySelectorAll('.requester-card').length===0&&document.getElementById('content').textContent.includes('没有访问'));
    assert.deepEqual(errors,[]);
    console.log('PASS: requester navigation, five slots, exact long counts, duplicate clicks, fluid selection, draft preservation, validation, stale/busy rejection, clear, search, pagination, polling, permissions, desktop/4K/mobile');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
