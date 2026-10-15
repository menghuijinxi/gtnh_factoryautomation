"use strict";
// Exercise the shipped merge controls and submission payload against an isolated local API fixture.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/',out='build/verification/order-merge';
const output={key:'product',name:'逻辑处理器',registry:'fixture:processor',meta:0,count:'64',craftable:true,icon:''};
const idle={id:'idle',name:'空闲 CPU',bytes:'67108864',usedBytes:'0',coprocessors:4,busy:false,playerAllowed:true,eligible:true,mergeable:false};
const merge={id:'merge',name:'已有同类订单 CPU',bytes:'67108864',usedBytes:'33554432',coprocessors:4,busy:true,playerAllowed:true,eligible:true,mergeable:true,craftingId:'original-craft'};
let cpus=[idle,merge,{...merge,id:'other',name:'不同产物 CPU',eligible:false,mergeable:false}],plans=0,reject=false,submissions=[],taskSelection=[];
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=(data,status=200)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'合并测试',canCraft:true,canEdit:true}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname.endsWith('/views/inventory'))return json({items:[output],total:1});
  if(url.pathname.endsWith('/actions/plan'))return json({id:'plan'+(++plans),status:'calculating'});
  if(url.pathname.endsWith('/views/plan'))return json({id:url.searchParams.get('id'),status:'ready',output,bytes:'1024',simulation:false,missingKnown:true,missingTypes:0,materials:[],cpus});
  if(url.pathname.endsWith('/actions/submit')){
    let body='';for await(const chunk of req)body+=chunk;
    submissions.push(JSON.parse(body));
    if(reject)return json({error:'task_changed'},409);
    return json({id:'addition-request',taskId:'original-order',status:'pending'});
  }
  if(url.pathname.endsWith('/views/tasks')){
    taskSelection.push(url.searchParams.get('selected'));
    return json({tasks:[{id:'original-order',craftingId:'original-craft',status:'running',output:{...output,count:'96'},merged:true,remaining:'100',total:'200',materials:[],canControl:true}],total:1});
  }
  if(url.pathname.endsWith('/views/chain'))return json({nodes:[output],edges:[],center:output.key,mode:'remaining',complete:false});
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
  if(url.pathname==='/webaccount/login.js')return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  const file=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
  if(/^\/(webaccount\/[\w.-]+)?$/.test(url.pathname)&&fs.existsSync(file)){
    res.setHeader('Content-Type',file.endsWith('.js')?'application/javascript':file.endsWith('.css')?'text/css':'text/html');
    return res.end(fs.readFileSync(file));
  }
  res.writeHead(404);res.end();
});
(async()=>{
  let browser;
  try{
    fs.mkdirSync(out,{recursive:true});
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1440,height:1000}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port);
    const preview=async()=>{await page.locator('[data-do="preview"]').click();await page.locator('#plan-cpu').waitFor();};
    await preview();
    assert.equal(await page.locator('#plan-cpu option').count(),2,'Ineligible busy CPUs stay hidden');
    assert.equal(await page.locator('#plan-cpu').inputValue(),'merge','Same-product merge is the default');
    assert.match(await page.locator('[data-do="submit-plan"]').textContent(),/确认合并下单/);
    assert.match(await page.locator('#plan-merge-status').textContent(),/暂停和取消.*整个任务/);
    await page.selectOption('#plan-cpu','idle');
    assert.equal(await page.locator('[data-do="submit-plan"]').textContent(),'确认下单');
    await page.selectOption('#plan-cpu','merge');
    await page.locator('#plan-search').fill('铜');
    await page.waitForFunction(()=>document.querySelector('.plan-materials')?.getAttribute('aria-busy')==='false');
    assert.equal(await page.locator('#plan-cpu').inputValue(),'merge');
    await page.screenshot({path:out+'/desktop.png'});
    await page.setViewportSize({width:390,height:844});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    await page.screenshot({path:out+'/mobile.png',fullPage:true});
    await page.locator('[data-do="submit-plan"]').dblclick();
    await page.waitForFunction(()=>!document.getElementById('modal').open);
    assert.equal(submissions.length,1,'Double clicks cannot add another request');
    assert.equal(submissions[0].craftingId,'original-craft');
    await page.locator('.task-overview').waitFor();
    assert.ok(taskSelection.includes('original-order'));
    assert.match(await page.locator('.task-overview').textContent(),/已合并同类订单/);
    await page.locator('[data-page="inventory"]').click();
    cpus=[merge];reject=true;
    await preview();
    assert.ok(await page.locator('[data-do="submit-plan"]').isEnabled(),'A merge works without an idle CPU');
    await page.locator('[data-do="submit-plan"]').click();
    await page.waitForFunction(()=>document.getElementById('toast').textContent.includes('任务已结束或变化'));
    assert.ok(await page.locator('#modal').evaluate(el=>el.open),'A rejected merge keeps its preview');
    assert.ok(await page.locator('[data-do="submit-plan"]').isEnabled());
    await page.locator('[data-do="close"]').click();
    cpus=[idle];reject=false;
    await preview();
    await page.locator('[data-do="submit-plan"]').click();
    await page.waitForFunction(()=>!document.getElementById('modal').open);
    assert.ok(!Object.hasOwn(submissions.at(-1),'craftingId'),'New jobs have no merge intent');
    assert.deepEqual(errors,[]);
    console.log('PASS: merge/idle selection, combined storage eligibility, search preservation, no idle CPU, exact craft intent, double-click guard, parent task navigation, stale-task feedback and mobile layout');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
