"use strict";
// The Java regressions use real essentia stacks; this fixture checks the shipped webpage's resource handling.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {execFileSync}=require('node:child_process'),{createHash}=require('node:crypto'),{chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',out='build/verification/native-resources';
const png=execFileSync('C:/Users/MSI-NB/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe',['-c',String.raw`
import zipfile,sys
with zipfile.ZipFile('D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods/Thaumcraft-1.7.10-4.2.3.5.jar') as z:
    sys.stdout.buffer.write(z.read('assets/thaumcraft/textures/aspects/aer.png'))
`]);
const image='/api/v1/icons/'+createHash('sha256').update(png).digest('hex'),key='a'.repeat(64);
const resource={key,presentationKey:key,name:'Aer',registry:'thaumcraft:essentia:aer',mod:'thaumcraft',resourceType:'essentia',resourceTypeName:'Essentia',count:'123456789',craftable:true,icon:''};
const localized={...resource,name:'风之源质',icon:image,description:['空气、风，运动的元素']};
let plannedKey='',recipeKey='';
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=data=>{res.setHeader('Content-Type','application/json');res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'源质测试',canCraft:true,canEdit:true}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname.endsWith('/views/inventory'))return json({items:[resource],total:1});
  if(url.pathname.endsWith('/actions/plan')){let body='';for await(const part of req)body+=part;plannedKey=JSON.parse(body).key;return json({id:'plan',status:'calculating'});}
  if(url.pathname.endsWith('/views/plan'))return json({id:'plan',status:'ready',output:resource,simulation:true,missingKnown:true,missingTypes:1,bytes:'1024',cpus:[],materials:[{...resource,required:'40',stored:'10',missing:true,missingAmount:'30',craft:'0'}]});
  if(url.pathname==='/api/v1/catalog/recipes'){recipeKey=url.searchParams.get('item');return json({recipes:[],total:0,indexing:false});}
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[localized]});
  if(url.pathname===image){res.setHeader('Content-Type','image/png');return res.end(png);}
  if(url.pathname==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
  if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'text/html');return res.end(fs.readFileSync(file));}
  res.writeHead(404);res.end();
});
(async()=>{
  let browser;
  try{
    fs.mkdirSync(out,{recursive:true});
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1920,height:1080}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port);
    await page.waitForFunction(()=>document.querySelector('.item-card strong')?.textContent==='风之源质');
    const type=page.locator('.detail .properties tr').filter({hasText:'物品类型'});
    assert.match(await type.innerText(),/源质/);
    assert.doesNotMatch(await page.locator('.detail').innerText(),/undefined|不支持的资源类型/);
    assert.doesNotMatch(await page.locator('.item-card strong').getAttribute('title'),/:undefined|:0\n/);
    await page.waitForFunction(()=>[...document.querySelectorAll('.item-card img')].length>0 && [...document.querySelectorAll('.item-card img')].every(img=>img.complete&&img.naturalWidth>0));
    const title=await page.locator('.item-card strong').getAttribute('title');
    assert.match(title,/1,2345,6789/);
    await page.screenshot({path:out+'/inventory.png'});
    await page.locator('[data-do="preview"]').click();
    await page.locator('.plan-material-card').waitFor();
    assert.equal(plannedKey,key);
    assert.doesNotMatch(await page.locator('.plan-material-card').innerText(),/mB|轮数/);
    assert.match(await page.locator('.plan-material-card').innerText(),/缺少数量\s*30/);
    await page.locator('[data-do="plan-recipe"]').click();
    await page.waitForURL('**/#recipes');
    assert.equal(recipeKey,key);
    assert.match(await page.locator('#content').innerText(),/暂无支持的配方/);
    await page.setViewportSize({width:390,height:844});
    await page.screenshot({path:out+'/mobile.png'});
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1),false);
    assert.deepEqual(errors,[]);
    console.log('PASS native resource localization, native PNG display, identity, full quantity, detail type, plan units, recipe lookup and mobile layout');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
