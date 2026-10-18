"use strict";
// Real web assets against an isolated localhost fixture; Java tests verify native recipe filtering separately.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http'),path=require('node:path');
const {chromium}=require('playwright');
const assets=path.resolve('port-probe/src/main/resources/webaccount'),output='build/verification/web-pagination-search';
const requests=[],stock=Array.from({length:145},(_,i)=>({key:'item-'+i,name:'铜板 '+i,registry:'fixture:plate_'+i,meta:0,count:'1',icon:'',craftable:false}));
const groupItems=stock.slice(0,130),group='fixture-group';
let machineCount=59,recipeCount=29;
const recipe=i=>({id:'recipe-'+i,machine:'压榨机 '+i,kind:'machine',inputs:[{choices:[{...stock[0],name:i%3?'铜锭':'锡锭'}]}],outputs:[{...stock[1],name:'铜板'},...(i%2?[{...stock[2],name:'铁粉'}]:[])],fluidInputs:[],fluidOutputs:[],eut:'32',durationTicks:20});
const paged=(items,args,size)=>({items:items.slice(Number(args.page||0)*size,(Number(args.page||0)+1)*size),total:items.length});
const server=http.createServer((req,res)=>{
  const url=new URL(req.url,'http://localhost'),p=url.pathname,args=Object.fromEntries(url.searchParams);
  requests.push({path:p,args});
  const json=data=>{res.setHeader('Content-Type','application/json');res.end(JSON.stringify(data));};
  if(p==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'本地分页验证',canEdit:true}],diagnostics:[]});
  if(p==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'},{type:'gregtech:machine'}]});
  if(p.endsWith('/views/inventory'))return json({inventorySync:1,epoch:'fixture',version:'1',reset:!args.epoch,full:!args.epoch,more:false,until:stock.length,items:args.epoch?[]:stock,removed:[]});
  if(p==='/api/v1/catalog/items'){
    if(args.group)return json(paged(groupItems,args,Number(args.limit)));
    if(args.q==='group')return json({items:[{...stock[0],grouped:true,catalogGroup:{id:group,name:'材料组',count:130}}],total:1,matchedTotal:130});
    return json(paged(stock.filter(i=>!args.q||i.name.includes(args.q)),args,Number(args.limit)));
  }
  if(p==='/api/v1/catalog/recipes'){
    const recipes=Array.from({length:recipeCount},(_,i)=>recipe(i)).filter(r=>(!args.q||r.machine.includes(args.q)||args.q==='yazha')&&(!args.output||r.outputs.some(i=>i.name.includes(args.output)||args.output==='tiefen'&&i.name==='铁粉'))&&(!args.input||r.inputs.some(i=>i.choices.some(c=>c.name.includes(args.input)||args.input==='tongding'&&c.name==='铜锭'))));
    return json({recipes:recipes.slice(Number(args.page)*12,(Number(args.page)+1)*12),total:recipes.length,indexing:false});
  }
  if(p.endsWith('/views/interfaces')){
    const rows=Array.from({length:45},(_,i)=>({id:'interface-'+i,name:'接口 '+i,location:i+',64,0',priority:0,rowSize:9,slots:[{slot:0}]}));
    return json({interfaces:rows.slice(Number(args.offset||0),Number(args.offset||0)+Number(args.limit||20)),total:rows.length});
  }
  if(p.endsWith('/views/tasks')){
    const tasks=Array.from({length:205},(_,i)=>({id:'task-'+i,status:'running',output:stock[i%stock.length],materials:[],total:'100',remaining:'40',canControl:false}));
    return json({tasks:tasks.slice(Number(args.offset||0),Number(args.offset||0)+100),total:tasks.length,cpus:[]});
  }
  const machine=i=>({id:'machine-'+i,name:'机器 '+i,type:'gregtech:machine',location:i+',64,0',dimension:0,status:'idle',energy:'0',capacity:'0'});
  if(p==='/api/v1/devices/overview')return json({machines:Array.from({length:machineCount},(_,i)=>machine(i)).slice(Number(args.offset),Number(args.offset)+24),total:machineCount});
  if(p.endsWith('/views/state'))return json({...machine(Number(p.split('/')[4].split('-')[1])),info:[],items:[],fluids:[]});
  if(p.endsWith('/views/pattern'))return json({inputs:[],outputs:[],capabilities:{}});
  if(p.endsWith('/views/transfers'))return json({resource:stock[0],root:'net',nodes:[{id:'net',kind:'network',name:'测试网络',dimension:0,location:'0,64,0'}],edges:[],networkCount:1});
  if(p==='/api/v1/catalog/presentations')return json({items:[]});
  if(p==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'pagination-fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  const name=p==='/'?'index.html':p.replace('/webaccount/','');
  if(/^[\w.-]+$/.test(name)&&fs.existsSync(path.join(assets,name))){res.setHeader('Content-Type',name.endsWith('.js')?'text/javascript':name.endsWith('.css')?'text/css':'text/html');return res.end(fs.readFileSync(path.join(assets,name)));}
  res.statusCode=404;res.end();
});
(async()=>{
  let browser;
  try{
    fs.mkdirSync(output,{recursive:true});await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1440,height:1000}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    const base='http://127.0.0.1:'+server.address().port;
    const pager=key=>page.locator(`[data-pagination="${key}"]`).first();
    const position=async(key,current,total)=>{
      await page.waitForFunction(({key,current,total})=>document.querySelector(`[data-pagination="${key}"] .pagination-position`)?.textContent===`第 ${current} / ${total} 页`,{key,current,total});
      await page.waitForFunction(()=>document.querySelector('#content').getAttribute('aria-busy')==='false');
    };
    const jump=async(key,value,enter=false)=>{
      await pager(key).locator('input').fill(String(value));
      if(enter)await pager(key).locator('input').press('Enter');else await pager(key).locator('[data-pagination-action="jump"]').click();
    };
    const cycle=async(key,count)=>{
      await position(key,1,count);
      await pager(key).locator('[data-pagination-action="previous"]').click();await position(key,count,count);
      await pager(key).locator('[data-pagination-action="next"]').click();await position(key,1,count);
      await jump(key,2,true);await position(key,2,count);
      await jump(key,999999);await position(key,count,count);
      await jump(key,0);await position(key,1,count);
    };
    await page.goto(base+'/#inventory');await position('inventory',1,3);
    await page.evaluate(()=>window.dispatchEvent(new CustomEvent('web-session',{detail:window.webSession})));
    const inventoryReads=requests.filter(r=>r.path.endsWith('/views/inventory')).length;
    await cycle('inventory',3);
    assert.equal(await page.locator('.inventory>.item-card').count(),60);
    assert.equal(requests.filter(r=>r.path.endsWith('/views/inventory')).length,inventoryReads,'Local inventory paging issues no inventory requests');
    for(const [name,key,count] of [['interfaces','interfaces',3],['machines','machines',3],['crafting','crafting',3]]){
      await page.locator(`.sidebar [data-page="${name}"]`).click();await cycle(key,count);
    }
    await page.locator('.sidebar [data-page="machines"]').click();await jump('machines',3);await position('machines',3,3);
    machineCount=10;await page.locator('[data-do="refresh"]').click();await position('machines',1,1);
    assert.equal(await page.locator('.machine-card').count(),10);
    assert.ok(await pager('machines').locator('[data-pagination-action="next"]').isDisabled());
    await page.locator('.sidebar [data-page="expanded"]').click();
    await cycle('pattern-slots',2);
    const pickerPages=Number((await pager('picker').locator('.pagination-position').textContent()).match(/\/ (\d+)/)[1]);
    await cycle('picker',pickerPages);
    await page.locator('.sidebar [data-page="transfers"]').click();await cycle('transfers:net',13);
    await page.locator('.sidebar [data-page="recipes"]').click();await cycle('recipes',3);
    await page.locator('#search-recipes').fill('group');
    await page.locator('.catalog-group-heading').click();await cycle('group:recipes:'+group,3);
    await page.locator('.catalog-group-members [data-do="recipe"]').first().click();await cycle('recipes',3);
    assert.equal(await page.locator('.recipe-card').count(),12);
    await jump('recipes','abc',true);
    assert.equal(await pager('recipes').locator('input').evaluate(el=>el.validity.valid),false);
    await jump('recipes',2,true);await position('recipes',2,3);
    await page.locator('#search-recipeOutput').fill('tiefen');await position('recipes',1,2);
    await page.locator('#search-recipeInput').fill('tongding');await position('recipes',1,1);
    const machineSearch=page.waitForResponse(response=>response.url().includes('/catalog/recipes')&&new URL(response.url()).searchParams.get('q')==='yazha');
    await page.locator('#search-recipes').fill('yazha');await machineSearch;
    await page.waitForFunction(()=>document.querySelectorAll('.recipe-card').length===9);
    const query=requests.filter(r=>r.path==='/api/v1/catalog/recipes').at(-1).args;
    assert.deepEqual([query.q,query.output,query.input,query.page],['yazha','tiefen','tongding','0']);
    assert.equal(await page.evaluate(()=>document.activeElement.id),'search-recipes');
    await page.locator('[data-do="recipe-mode"][data-mode="uses"]').click();
    await page.waitForFunction(()=>document.querySelector('[data-do="recipe-mode"][data-mode="uses"]').getAttribute('aria-pressed')==='true');
    assert.equal(await page.locator('#search-recipeOutput').inputValue(),'tiefen');
    await page.locator('#search-recipeInput').fill('不存在');
    await page.locator('.empty').filter({hasText:'暂无匹配的配方'}).waitFor();
    assert.ok(await pager('recipes').locator('[data-pagination-action="previous"]').isDisabled());
    await page.locator('#search-recipeInput').fill('');await page.locator('#search-recipeOutput').fill('');await page.locator('#search-recipes').fill('');
    await position('recipes',1,3);await jump('recipes',3);await position('recipes',3,3);
    recipeCount=1;await page.locator('[data-do="refresh"]').click();await position('recipes',1,1);
    assert.equal(await page.locator('.recipe-card').count(),1);
    for(const width of [1920,1440,390]){
      await page.setViewportSize({width,height:width===390?844:1080});
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Page fits '+width);
      assert.ok(await page.locator('.pagination').evaluateAll(nodes=>nodes.every(el=>el.scrollWidth<=el.clientWidth+1)),'Pagination fits '+width);
      await page.screenshot({path:`${output}/recipes-${width}.png`,fullPage:true});
    }
    assert.deepEqual(errors,[]);
    fs.writeFileSync(output+'/requests.json',JSON.stringify(requests,null,2));
    console.log('PASS: cyclic pagination and jumps across inventory/interfaces/machines/tasks/pickers/groups/recipes/diagnostics, input validation, shrinking totals, combined recipe searches, search reset/focus and responsive layout.');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
