"use strict";
const assert=require('node:assert/strict'), fs=require('node:fs'), http=require('node:http');
const core=require('../port-probe/src/main/resources/webaccount/recipe-planner-core.js');
const item=(key,name=key,count='1')=>({key,name,count,registry:'fixture:'+key,meta:0,icon:''});
const product=item('product','精密电路'),a=item('a','元件 A'),b=item('b','元件 B'),wire=item('wire','铜导线'),copper=item('copper','铜锭'),gold=item('gold','金锭');
const water={...item('fluid:water','水'),fluid:true,presentationKey:'a'.repeat(64),amount:'144'},tool={...item('tool','模具'),count:'0',consumed:false},slag=item('slag','副产矿渣');
const recipe=(id,out,inputs,extra={})=>({id,kind:'machine',machine:'组装机 '+id,outputs:[out],inputs:inputs.map(value=>({choices:Array.isArray(value)?value:[value]})),fluidInputs:[],fluidOutputs:[],durationTicks:20,eut:'32',...extra});
const rootRecipe=recipe('root',product,[a,b]),aRecipe=recipe('a',a,[wire]),bRecipe=recipe('b',b,[wire]);
const wireRecipe=recipe('wire',{...wire,count:'3'},[[copper,gold],tool,tool],{fluidInputs:[water],outputs:[{...wire,count:'3'},{...slag,count:'2',chance:5000}]});
const route=recipe=>({recipe,choices:{}}),routes=new Map([['product',route(rootRecipe)],['a',route(aRecipe)],['b',route(bRecipe)],['wire',route(wireRecipe)]]);
const count=(rows,key)=>rows.find(row=>row.item.key===key)?.amount;
let result=core.calculate(product,'1',routes);
assert.equal(result.steps.find(row=>row.item.key==='wire').batches,1n,'Combine two branches before rounding a shared intermediate');
assert.equal(count(result.raw,'copper'),1n);assert.equal(count(result.raw,'fluid:water'),144n);assert.equal(count(result.tools,'tool'),2n);
assert.equal(count(result.surplus,'wire'),1n);assert.equal(count(result.byproducts,'slag'),2n);
const huge='9223372036854775807';result=core.calculate(product,huge,routes);
assert.equal(count(result.raw,'copper'),(2n*BigInt(huge)+2n)/3n);assert.equal(count(result.tools,'tool'),2n);
routes.get('wire').choices[0]=1;result=core.calculate(product,'4',routes);assert.equal(count(result.raw,'gold'),3n);assert.equal(count(result.raw,'copper'),undefined);
routes.set('wire',route(recipe('cycle',wire,[product])));assert.throws(()=>core.calculate(product,'1',routes),/循环/);
routes.set('wire',route(recipe('random',{...wire,chance:9999},[copper])));assert.throws(()=>core.calculate(product,'1',routes),/概率/);
routes.delete('wire');assert.equal(count(core.calculate(product,'4',routes).raw,'wire'),8n);
for(const value of ['0','-1','1.5','1e3','1'.repeat(31)])assert.throws(()=>core.calculate(product,value,routes),/正整数/);
const duplicate=recipe('duplicate',product,[{...copper,count:'2'},{...copper,count:'3'}]);assert.equal(count(core.calculate(product,'2',new Map([['product',route(duplicate)]])).raw,'copper'),10n);
const tagged={...copper,key:'copper-nbt',tagged:true};assert.equal(core.calculate(product,'1',new Map([['product',route(recipe('nbt',product,[copper,tagged]))]])).raw.length,2);
const fluidRecipe=recipe('fluid',null,[copper],{outputs:[],fluidOutputs:[{...water,amount:'1000'}]});assert.equal(count(core.calculate(water,'1001',new Map([[water.key,route(fluidRecipe)]])).raw,'copper'),2n);
assert.equal(core.calculate(product,'1',new Map([['product',route(recipe('empty',product,[],{fluidInputs:[{...water,amount:'0'}]}))]])).raw.length,0);
const available={product:[rootRecipe],a:[aRecipe],b:[bRecipe],wire:[wireRecipe,recipe('cycle',wire,[product]),recipe('random',{...wire,chance:1000},[copper]),...Array.from({length:12},(_,i)=>recipe('extra'+i,wire,[copper]))],[water.presentationKey]:[fluidRecipe]};
const catalog=[product,water,a,b,wire,copper,gold];let queries=[],writes=[];
const root='port-probe/src/main/resources/webaccount/',out='build/verification/recipe-planner';
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');const json=data=>{res.setHeader('Content-Type','application/json');res.end(JSON.stringify(data));};
  if(req.method==='POST' && url.pathname!=='/api/v1/catalog/presentations'){writes.push(url.pathname);return json({});}
  if(url.pathname==='/api/v1/devices')return json({devices:[],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[]});
  if(url.pathname==='/api/v1/catalog/items'){
    const q=url.searchParams.get('q')||'',items=catalog.filter(i=>!q||i.name.includes(q));return json({items,total:items.length});
  }
  if(url.pathname==='/api/v1/catalog/recipes'){
    const key=url.searchParams.get('item');queries.push(key);const all=available[key]||[],q=url.searchParams.get('q')||'',recipes=all.filter(row=>row.machine.includes(q)),page=Number(url.searchParams.get('page')||0);if(q==='slow')await new Promise(resolve=>setTimeout(resolve,300));return json({recipes:recipes.slice(page*12,page*12+12),total:recipes.length,indexing:false});
  }
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
  if(url.pathname==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
  if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'text/html');return res.end(fs.readFileSync(file));}
  res.statusCode=404;res.end();
});
(async()=>{
  const {chromium}=require('playwright');let browser;
  try{
    fs.mkdirSync(out,{recursive:true});await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1600,height:1100}}),errors=[];page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port+'/#routes');
    await page.locator('[data-route-action="target"]').first().click();await page.locator('[data-route-action="use"]').first().click();
    const step=key=>page.locator('[data-route-step="'+key+'"]'),summary=(kind,key)=>page.locator('[data-route-summary="'+kind+'"][data-key="'+key+'"] data');
    const choose=async key=>{await step(key).locator('[data-route-action="choose"]').click();await page.locator('.route-picker h2').filter({hasText:catalog.find(i=>i.key===key)?.name||key}).waitFor();};
    const use=async key=>{await choose(key);await page.locator('[data-route-action="use"]').first().click();await step(key).locator('details').waitFor();};
    await use('a');await use('b');await use('wire');
    assert.equal(await summary('raw','copper').getAttribute('value'),'1');assert.equal(await summary('raw','fluid:water').getAttribute('value'),'144');assert.equal(await summary('tools','tool').getAttribute('value'),'2');
    assert.equal(await summary('surplus','wire').getAttribute('value'),'1');
    await step('wire').locator('summary').click();await page.locator('[data-route-choice="wire"]').selectOption('1');
    await summary('raw','gold').waitFor();assert.equal(await summary('raw','copper').count(),0);
    await page.locator('#route-amount').fill(huge);await page.locator('#route-amount-form button').click();
    await page.waitForFunction(expected=>document.querySelector('[data-route-summary="raw"][data-key="gold"] data')?.value===expected,((2n*BigInt(huge)+2n)/3n).toString());
    await page.locator('#route-amount').fill('1');await page.locator('#route-amount-form button').click();await page.waitForFunction(()=>document.querySelector('[data-route-summary="raw"][data-key="gold"] data')?.value==='1');
    await page.screenshot({path:out+'/desktop.png',fullPage:true});
    await choose('wire');await page.locator('[data-route-action="use"][data-index="1"]').click();await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('循环'));
    assert.equal(await summary('raw','gold').getAttribute('value'),'1');assert.ok(await page.locator('[data-route-action="use"][data-index="2"]').isDisabled());
    await page.locator('[data-pagination="route-picker"] [data-pagination-action="next"]').click();await page.locator('.route-recipe h3').filter({hasText:'extra9'}).waitFor();
    assert.equal(await page.locator('.route-recipe').count(),3,'Recipe picker pages through all registered alternatives');
    await page.locator('[data-pagination="route-picker"] [data-pagination-action="next"]').click();await page.locator('.route-recipe h3').filter({hasText:'组装机 wire'}).waitFor();
    const slow=page.waitForRequest(request=>request.url().includes('/catalog/recipes')&&new URL(request.url()).searchParams.get('q')==='slow');
    await page.locator('#route-search').fill('slow');await page.locator('#route-search-form button').click();await slow;
    await step('a').locator('[data-route-action="choose"]').click();await page.locator('.route-picker h2').filter({hasText:'元件 A'}).waitFor();
    assert.match(await page.locator('.route-recipe h3').first().textContent(),/组装机 a/,'Old searches cannot replace a newly selected material');
    await page.locator('#route-search').fill('不存在的机器');await page.locator('#route-search-form button').click();await page.locator('.route-picker p').filter({hasText:'暂无匹配'}).waitFor();
    assert.equal(await summary('raw','gold').getAttribute('value'),'1','Search does not alter the plan');
    const download=page.waitForEvent('download');await page.locator('[data-route-action="export"]').click();const downloaded=await download;await downloaded.saveAs(out+'/原料清单.txt');assert.match(fs.readFileSync(out+'/原料清单.txt','utf8'),/金锭/);
    await page.locator('[data-page="recipes"]').click();await page.locator('.inventory [data-do="recipe"]').first().click();await page.locator('[data-do="recipe-route"]').click();
    await step('a').waitFor();assert.equal(await page.locator('#route-amount').inputValue(),'1','Recipe entry starts a fresh route');
    await page.setViewportSize({width:390,height:844});await page.evaluate(()=>document.getElementById('toast').hidden=true);await page.screenshot({path:out+'/mobile.png',fullPage:true});assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Mobile planner fits viewport');
    await page.locator('[data-route-action="pick-target"]').click();page.once('dialog',dialog=>dialog.accept());await page.locator('[data-route-action="target"][data-index="1"]').click();await page.locator('[data-route-action="use"]').click();
    assert.ok(queries.includes(water.presentationKey),'Fluid queries use their precise presentation identity');assert.equal(await summary('raw','copper').getAttribute('value'),'1');
    await page.evaluate(()=>window.dispatchEvent(new CustomEvent('web-session',{detail:{authenticated:false}})));assert.equal(await page.locator('[data-route-step]').count(),0);
    await page.evaluate(()=>window.dispatchEvent(new CustomEvent('web-session',{detail:{authenticated:true,uuid:'other',csrf:'test'}})));await page.locator('[data-route-action="target"]').first().waitFor();assert.equal(await page.locator('[data-route-step]').count(),0,'Account change clears the route');
    assert.deepEqual(errors,[]);assert.deepEqual(writes,[],'Manual planning sends no crafting or editing actions');
    console.log('PASS: shared rounding, exact large counts, alternatives, fluid totals, reusable tools, surplus, byproducts, cycles, probability guards, recipe entry, export, mobile and account reset');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
