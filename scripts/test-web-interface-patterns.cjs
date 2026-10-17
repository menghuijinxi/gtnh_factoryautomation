"use strict";
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',output='build/verification/interface-patterns';
const item=(key,name,count)=>({key,name,count:String(count),registry:'test:'+key,meta:0,craftable:true,mod:'test'});
let canEdit=true,crafting=false,revision=1,forcedError='',requests=[];
let inputs=[item('dust','培养基原料',2),{...item('water','水',1000),fluid:true}],outputs=[item('product','培养基',4),{...item('fluid','熔融玻璃',144),fluid:true}];
const pattern=()=>item('pattern-'+revision,'已编码样板',1);
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=(data,status=200)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'验证网络',location:'本地验证',canCraft:true,canEdit}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
  if(url.pathname.endsWith('/views/interfaces'))return json({interfaces:[{id:'provider',name:'工业流体加工机',location:'13, 7, -5',priority:0,rowSize:9,rows:1,slots:Array.from({length:9},(_,slot)=>({slot,...(slot===2?{item:pattern(),outputs}: {})}))}],total:1});
  if(url.pathname.endsWith('/views/pattern'))return json({interface:'provider',slot:2,expectedKey:pattern().key,inputs,outputs,crafting,substitute:true,beSubstitute:false});
  if(url.pathname.endsWith('/actions/pattern-amount')){
    let body='';for await(const part of req)body+=part;
    const input=JSON.parse(body);requests.push(input);
    await new Promise(resolve=>setTimeout(resolve,120));
    if(!canEdit)return json({error:'forbidden'},403);
    if(forcedError){revision++;return json({error:forcedError},409);}
    if(input.expectedKey!==pattern().key)return json({error:'slot_changed'},409);
    let num=2n,den=1n;
    if(input.operation==='halve'){num=1n;den=2n;}
    if(input.operation==='set'){num=BigInt(input.count);den=BigInt(outputs[input.output].count);}
    const scale=list=>list.map(i=>{const value=BigInt(i.count)*num;if(value%den)throw new Error('fractional');return {...i,count:String(value/den)};});
    try{const nextInputs=scale(inputs),nextOutputs=scale(outputs);inputs=nextInputs;outputs=nextOutputs;revision++;return json({ok:true,pattern:pattern()});}
    catch{return json({error:'pattern_amount_fractional'},400);}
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
    page.on('pageerror',e=>errors.push(e.message));
    await page.goto('http://127.0.0.1:'+server.address().port+'/#interfaces');
    const double=page.locator('[data-do="pattern-amount"][data-operation="double"]'),halve=page.locator('[data-do="pattern-amount"][data-operation="halve"]'),apply=page.locator('[data-do="pattern-amount"][data-operation="set"]');
    await double.waitFor();
    await double.evaluate(el=>{el.click();el.click();});
    await page.waitForFunction(()=>document.getElementById('pattern-output-count')?.value==='8'&&!document.getElementById('pattern-output-count').disabled);
    assert.equal(requests.length,1,'Double click must issue one mutation');
    assert.deepEqual(requests[0],{interface:'provider',slot:2,expectedKey:'pattern-1',operation:'double'});
    assert.deepEqual(inputs.map(i=>i.count),['4','2000']);
    await halve.click();await page.waitForFunction(()=>document.getElementById('pattern-output-count')?.value==='4'&&!document.getElementById('pattern-output-count').disabled);
    assert.deepEqual(outputs.map(i=>i.count),['4','144']);
    await page.locator('#pattern-output').selectOption('1');assert.equal(await page.locator('#pattern-output-count').inputValue(),'144');
    await page.locator('#pattern-output-count').fill('216');await apply.click();
    await page.waitForFunction(()=>document.getElementById('pattern-output-count')?.value==='216'&&!document.getElementById('pattern-output-count').disabled);
    assert.deepEqual(inputs.map(i=>i.count),['3','1500']);assert.deepEqual(outputs.map(i=>i.count),['6','216']);
    assert.equal(await page.locator('#pattern-output').inputValue(),'1','Keep the selected fluid output after saving');
    assert.equal(requests.at(-1).output,1);assert.equal(requests.at(-1).count,'216');
    await page.locator('#pattern-output-count').fill('1.5');const before=requests.length;await apply.click();
    await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('正整数'));
    assert.equal(requests.length,before);
    await page.locator('#pattern-output-count').fill('1');await apply.click();
    await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('不是整数'));
    await page.waitForFunction(()=>!document.getElementById('pattern-output-count').disabled);
    assert.deepEqual(outputs.map(i=>i.count),['6','216']);
    forcedError='slot_changed';await double.click();
    await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('槽位内容已变化'));
    await page.waitForFunction(()=>!document.getElementById('pattern-output-count').disabled);
    forcedError='';
    inputs=[item('dust','培养基原料',1)];outputs=[item('product','培养基',1)];revision++;
    await page.locator('[data-do="refresh"]').click();await page.waitForFunction(()=>document.getElementById('pattern-output-count')?.value==='1');
    await page.locator('#pattern-output-count').fill('9007199254740993');await apply.click();
    await page.waitForFunction(()=>document.getElementById('pattern-output-count')?.value==='9007199254740993'&&!document.getElementById('pattern-output-count').disabled);
    assert.equal(requests.at(-1).count,'9007199254740993');assert.equal(inputs[0].count,'9007199254740993');
    inputs=[item('dust','培养基原料',2),{...item('water','水',1000),fluid:true}];outputs=[item('product','培养基',4),{...item('fluid','熔融玻璃',144),fluid:true}];revision++;
    await page.locator('[data-do="refresh"]').click();await page.waitForFunction(()=>document.getElementById('pattern-output-count')?.value==='4');
    for(const [width,height] of [[1920,1080],[3840,2160],[390,844]]){
      await page.setViewportSize({width,height});await page.screenshot({path:output+'/interface-'+width+'.png',fullPage:true});
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Interface page overflows at '+width);
      assert.ok(await page.locator('#pattern-output-count').evaluate(el=>el.getBoundingClientRect().width>100),'Quantity input must remain usable at '+width);
    }
    canEdit=false;await page.locator('[data-do="refresh"]').click();await page.waitForFunction(()=>document.querySelector('[data-operation="double"]')?.disabled);
    assert.equal(await page.locator('.pattern-amount-tools button:disabled').count(),3);
    assert.ok(await page.locator('#pattern-output-count').isDisabled());assert.ok(await page.locator('#pattern-output').isDisabled());
    const count=requests.length;await double.evaluate(el=>el.click());assert.equal(requests.length,count);
    crafting=true;canEdit=true;await page.locator('[data-do="refresh"]').click();await page.waitForFunction(()=>document.querySelector('.detail-heading')?.textContent.includes('工作台样板'));
    assert.equal(await page.locator('.pattern-amount-tools').count(),0);
    assert.deepEqual(errors,[]);
    console.log('PASS: interface pattern double/halve; selected fluid output ratio; exact long counts; validation; stale slots; duplicate clicks; permissions; workbench guard; desktop/4K/mobile');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
