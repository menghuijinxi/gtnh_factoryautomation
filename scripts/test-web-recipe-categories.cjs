"use strict";
// Isolated localhost fixture exercises the shipped page and native-presentation updates.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',image='a'.repeat(64);
const output={key:'product',name:'压缩核聚变反应堆控制电脑 Mk-IV',registry:'fixture:controller',meta:0,count:'1',icon:''};
const english=['Research Station','Assemblyline Process','Mega Assembly Line'];
const chinese=['研究站','装配线加工','巨型装配线'];
const categories=english.map((name,i)=>({presentationKey:String(i+1).repeat(64),recipeCategory:'fixture.category.'+i,name,registry:'fixture.category.'+i,icon:'',description:[]}));
let uploaded=false,demands=[],searches=[];
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=data=>{res.setHeader('Content-Type','application/json');res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'本地配方验证',location:'本地测试'}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname==='/api/v1/catalog/items')return json({items:[output],total:1});
  if(url.pathname==='/api/v1/catalog/recipes'){
    const q=url.searchParams.get('q')||'';searches.push(q);
    const recipes=categories.filter((_,i)=>!q||english[i].includes(q)||chinese[i].includes(q)||q==='zhuangpeixian'&&i===1).map((row,i)=>({machine:row.name,machineDisplay:row,kind:'machine',durationTicks:6000,eut:'491520',inputs:[{choices:[{...output,count:'48'}]}],outputs:[output],fluidInputs:[],fluidOutputs:[]}));
    return json({recipes,total:recipes.length});
  }
  if(url.pathname==='/api/v1/catalog/presentations'){
    let body='';for await(const part of req)body+=part;
    const keys=JSON.parse(body).keys;demands.push(keys);
    return json({items:categories.filter(row=>keys.includes(row.presentationKey)).map((row,i)=>uploaded?{...row,name:chinese[categories.indexOf(row)],icon:'/api/v1/icons/'+image,description:['机器类型：'+chinese[categories.indexOf(row)]],presentationRevision:'localized'}:row)});
  }
  if(url.pathname.startsWith('/api/v1/icons/')){res.setHeader('Content-Type','image/png');return res.end(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64'));}
  if(url.pathname==='/webaccount/login.js'){
    res.setHeader('Content-Type','application/javascript');return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  }
  const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
  if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':file.endsWith('.png')?'image/png':'text/html');return res.end(fs.readFileSync(file));}
  res.statusCode=404;res.end();
});
(async()=>{
  let browser;
  try{
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1440,height:1000}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port+'/#recipes');
    await page.locator('.inventory [data-do="recipe"]').click();
    await page.locator('.recipe-machine').first().waitFor();
    assert.deepEqual(await page.locator('.recipe-machine').allTextContents(),english.map(name=>'?'+name));
    await page.locator('#search-recipes').focus();
    await page.evaluate(()=>window.originalRecipe=document.querySelector('.recipe-card'));
    uploaded=true;
    await page.waitForFunction(()=>document.querySelector('.recipe-machine')?.textContent==='研究站');
    await page.waitForFunction(()=>[...document.querySelectorAll('.recipe-machine img')].length===3&&[...document.querySelectorAll('.recipe-machine img')].every(img=>img.complete&&img.naturalWidth>0));
    assert.deepEqual(await page.locator('.recipe-machine').allTextContents(),chinese);
    assert.ok(await page.evaluate(()=>window.originalRecipe===document.querySelector('.recipe-card')),'Upload patches the existing recipe card');
    assert.equal(await page.evaluate(()=>document.activeElement.id),'search-recipes');
    assert.ok(demands.some(keys=>keys.length===3),'Duplicate recipe titles share visible demands');
    assert.doesNotMatch(await page.locator('.recipe-machine img').first().getAttribute('title'),/数量|undefined/);
    const response=page.waitForResponse(r=>r.url().includes('/catalog/recipes')&&new URL(r.url()).searchParams.get('q')==='zhuangpeixian');
    await page.locator('#search-recipes').fill('zhuangpeixian');await response;
    await page.waitForFunction(()=>document.querySelectorAll('.recipe-card').length===1);
    assert.equal(await page.locator('.recipe-machine').textContent(),'装配线加工');
    assert.ok(searches.includes('zhuangpeixian'));
    fs.mkdirSync('build/verification/recipe-categories',{recursive:true});
    await page.screenshot({path:'build/verification/recipe-categories/desktop.png'});
    await page.setViewportSize({width:390,height:844});await page.screenshot({path:'build/verification/recipe-categories/mobile.png'});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Mobile page does not overflow');
    assert.deepEqual(errors,[]);
    console.log('PASS: recipe category names/icons patch locally, preserve focus, support pinyin and fit mobile width');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
