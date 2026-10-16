"use strict";
// Local fixture exercises the shipped inventory, recipe browser and fluid navigation.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',out='build/verification/fluid-recipes';
const fluid=(name,registry,key)=>({key:'fluid:'+registry,presentationKey:key,registry,name,fluid:true,count:'144',amount:'144',color:0xbca5b8,icon:'',description:[]});
const bismuth=fluid('铋等离子体','plasma.bismuth','a'.repeat(64)),zinc=fluid('锌等离子体','plasma.zinc','b'.repeat(64));
const solid={key:'solid',name:'铋锭',registry:'fixture:bismuth',meta:0,count:'1',icon:''};
const recipe=(product,input)=>({id:'native-'+product.registry,autoPattern:false,machine:'核聚变反应堆',kind:'machine',inputs:[],outputs:[],fluidInputs:[input],fluidOutputs:[product],eut:'98304',durationTicks:16});
let queries=[],queryModes=[],catalogTypes=[];
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=data=>{res.setHeader('Content-Type','application/json');res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'本地测试',canEdit:true}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname.endsWith('/views/inventory'))return json({items:[bismuth],total:1});
  if(url.pathname==='/api/v1/catalog/items'){
    const type=url.searchParams.get('type');catalogTypes.push(type);
    const q=url.searchParams.get('q')||'',items=(type==='all'?[solid,bismuth,zinc]:[solid]).filter(i=>!q||i.name.includes(q));
    return json({items,total:items.length});
  }
  if(url.pathname==='/api/v1/catalog/recipes'){
    const key=url.searchParams.get('item'),uses=url.searchParams.get('mode')==='uses';queries.push(key);queryModes.push(url.searchParams.get('mode'));
    const recipes=key===bismuth.presentationKey?[uses?recipe(zinc,bismuth):recipe(bismuth,zinc)]:key===zinc.presentationKey?[recipe(zinc,bismuth)]:[];
    return json({recipes,total:recipes.length,indexing:false});
  }
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
  if(url.pathname==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
  if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){
    res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'text/html');
    return res.end(fs.readFileSync(file));
  }
  res.statusCode=404;res.end();
});
(async()=>{
  let browser;
  try{
    fs.mkdirSync(out,{recursive:true});
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1440,height:1000}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port+'/#inventory');
    await page.locator('[data-do="item"]').first().click();
    await page.locator('.detail [data-do="recipe"]').click();
    await page.locator('.recipe-machine').waitFor();
    assert.equal(await page.locator('.recipe-card').count(),1);
    assert.equal(await page.locator('.recipe-item-grid').count(),0,'Pure fluid recipes have no empty item grids');
    assert.equal(await page.locator('.recipe-fluid').count(),2);
    assert.match(await page.locator('.recipe-metadata').textContent(),/9\.8万 EU\/t/);
    assert.ok(await page.locator('[data-do="auto-pattern"]').isDisabled());
    assert.ok(!((await page.locator('.detail').textContent()).includes('undefined')));
    assert.equal(queries.at(-1),bismuth.presentationKey);
    await page.locator('.recipe-inputs .recipe-fluid').click();
    await page.waitForFunction(()=>document.querySelector('.detail strong')?.textContent==='锌等离子体');
    assert.equal(queries.at(-1),zinc.presentationKey);
    await page.locator('.recipe-inputs .recipe-fluid').click();
    await page.waitForFunction(()=>document.querySelector('.detail strong')?.textContent==='铋等离子体');
    await page.locator('[data-do="recipe-mode"][data-mode="uses"]').click();
    await page.locator('[data-node-key="recipe:native-plasma.zinc"]').waitFor();
    assert.equal(queries.at(-1),bismuth.presentationKey);
    assert.equal(queryModes.at(-1),'uses');
    assert.match(await page.locator('.recipe-products .recipe-fluid').textContent(),/锌等离子体/);
    assert.equal(await page.locator('[data-do="recipe-mode"][data-mode="uses"]').getAttribute('aria-pressed'),'true');
    await page.screenshot({path:out+'/desktop.png'});
    await page.setViewportSize({width:390,height:844});
    await page.screenshot({path:out+'/mobile.png',fullPage:true});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Mobile fluid recipe fits viewport');
    await page.locator('[data-do="recipe-mode"][data-mode="recipes"]').click();
    await page.locator('[data-node-key="recipe:native-plasma.bismuth"]').waitFor();
    assert.equal(await page.locator('[data-do="recipe-mode"][data-mode="recipes"]').getAttribute('aria-pressed'),'true');
    assert.ok(queryModes.includes('recipes'),'Switching back may reuse the cached production query');
    await page.locator('[data-do="recipe-clear"]').click();
    await page.locator('#search-recipes').fill('铋等离子体');
    await page.waitForFunction(()=>document.querySelectorAll('.inventory .item-card').length===1&&document.querySelector('.inventory').textContent.includes('铋等离子体'));
    assert.equal(catalogTypes.at(-1),'all');
    await page.locator('.inventory [data-do="recipe"]').click();
    await page.locator('[data-node-key="recipe:native-plasma.bismuth"]').waitFor();
    await page.waitForFunction(()=>document.querySelector('.detail strong')?.textContent==='铋等离子体');
    assert.ok(queries.includes(bismuth.presentationKey));
    assert.deepEqual(errors,[]);
    console.log('PASS: inventory fluid recipe entry, pure fluid diagrams, exact fluid identity, material uses/results, chained ingredient navigation, fluid catalog search and mobile layout');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
