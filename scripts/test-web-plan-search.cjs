"use strict";
// Exercise the shipped page with a localhost API fixture. Java tests cover the real AE/pinyin search.
const assert = require('node:assert/strict'), fs = require('node:fs'), http = require('node:http');
const {chromium} = require('playwright');
const root = 'port-probe/src/main/resources/webaccount/';
const item = (key, name, registry, missing = '0') => ({key, name, registry, meta:0, mod:'test', count:'1', craftable:true, icon:'', stored:'8', craft:'4', missingAmount:missing});
const output = item('output', '流体单元方块 T5（搜索验证示例）', 'test:tank');
const steel = item('steel', '高速钢锭', 'test:steel', '12'), copper = item('copper', '铜导线', 'test:wire');
const materials = [steel, copper, ...Array.from({length:40}, (_, i) => item('material'+i, '示例材料 '+i, 'test:material'+i))];
const cpus = [1,2].map(i=>({id:'cpu'+i,name:'CPU '+i,bytes:'67108864',coprocessors:4096,busy:false,playerAllowed:true}));
let plans = 0, queries = [], submissions = [], shortage = true;
const delay = ms => new Promise(resolve=>setTimeout(resolve,ms));
const matches = (row, q) => !q || (row.name+' '+row.registry).toLowerCase().includes(q.toLowerCase()) || (row.key==='steel' && ['gsg','gaosugang'].includes(q)) || (row.key==='copper' && ['tong','slow'].includes(q));
const server = http.createServer(async(req,res)=>{
  const url = new URL(req.url, 'http://localhost');
  const json = (data, status = 200) => {res.writeHead(status, {'Content-Type':'application/json'});res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices') return json({devices:[{id:'net',type:'factoryautomation:ae',name:'搜索验证示例',location:'本地测试',canCraft:true,canEdit:true}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types') return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname.endsWith('/views/inventory')) return json({items:[output],total:1,resourcesReady:true});
  if(url.pathname.endsWith('/actions/plan')) return json({id:'plan'+(++plans),status:'calculating'});
  if(url.pathname.endsWith('/views/plan')) {
    const q = url.searchParams.get('q') || '', filter = url.searchParams.get('filter') || 'all';
    queries.push({q,filter,id:url.searchParams.get('id')});
    if(q==='slow') await delay(800);
    if(q==='fail') return json({error:'plan_expired'},409);
    const all = materials.map(row=>({...row,missingAmount:shortage?row.missingAmount:'0'}));
    const rows = all.filter(row=>(filter!=='missing'||BigInt(row.missingAmount)>0)&&matches(row,q));
    return json({id:url.searchParams.get('id'),status:'ready',output,materials:rows,materialTypes:all.length,matchedMaterialTypes:rows.length,missingTypes:shortage?1:0,missingKnown:true,simulation:shortage,bytes:'3355443',cpus});
  }
  if(url.pathname.endsWith('/actions/submit')) {
    let body='';for await(const part of req)body+=part;
    submissions.push(JSON.parse(body));return json({id:'order1'});
  }
  if(url.pathname.endsWith('/views/tasks')) return json({tasks:[],total:0,cpus});
  if(url.pathname==='/api/v1/catalog/presentations') return json({items:[]});
  if(url.pathname==='/webaccount/login.js') {
    res.setHeader('Content-Type','application/javascript');
    return res.end("window.webSession={authenticated:true,uuid:'fixture',name:'fixture',csrf:'test'};window.webAccountRefresh=()=>{};document.getElementById('login').hidden=true;document.getElementById('account').hidden=false;");
  }
  if(url.pathname==='/' || /^\/webaccount\/[\w.-]+$/.test(url.pathname)) {
    const path=root+(url.pathname==='/'?'index.html':url.pathname.split('/').pop());
    if(fs.existsSync(path)) {res.setHeader('Content-Type',path.endsWith('.js')?'application/javascript':path.endsWith('.css')?'text/css':path.endsWith('.png')?'image/png':'text/html');return res.end(fs.readFileSync(path));}
  }
  res.writeHead(404);res.end();
});
(async()=>{
  let browser;
  try {
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1440,height:1000}}), errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port);
    const preview=page.locator('[data-do="preview"]'), search=page.locator('#plan-search'), rows=page.locator('.plan-material-table tbody tr');
    await preview.click();await search.waitFor();
    assert.equal(plans,1);assert.equal(await rows.count(),1,'Shortages remain the initial filter');
    await page.selectOption('#plan-cpu','cpu2');
    await page.evaluate(()=>window.originalCpu=document.getElementById('plan-cpu'));
    const settle=()=>page.waitForFunction(()=>document.querySelector('.plan-materials')?.getAttribute('aria-busy')==='false');
    const query=async(text)=>{const response=page.waitForResponse(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('q')===text);await search.fill(text);await response;await settle();};
    await query('gsg');
    assert.match(await rows.first().textContent(),/高速钢锭/);
    assert.equal(await page.evaluate(()=>document.activeElement.id),'plan-search');
    assert.equal(await page.locator('#plan-cpu').inputValue(),'cpu2');
    assert.ok(await page.evaluate(()=>window.originalCpu===document.getElementById('plan-cpu')));
    assert.equal(plans,1,'Searching reuses the existing calculation');
    await query('test:wire');
    assert.match(await rows.first().textContent(),/没有匹配的缺料/);
    assert.ok(await page.locator('[data-do="submit-plan"]').isDisabled(),'An empty search cannot permit a deficient plan');
    assert.ok(await page.locator('[data-filter="missing"][data-do="plan-filter"]').isEnabled(),'Global shortage count survives filtering');
    const allResponse=page.waitForResponse(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('filter')==='all');
    await page.locator('[data-do="plan-filter"][data-filter="all"]').click();await allResponse;await settle();
    assert.match(await rows.first().textContent(),/铜导线/);assert.equal(await search.inputValue(),'test:wire');
    await page.locator('[data-do="plan-search-clear"]').click();await settle();
    assert.equal(await rows.count(),42);assert.equal(await search.inputValue(),'');
    const before=queries.length;
    await search.pressSequentially('gaosugang',{delay:12});await settle();
    assert.equal(queries.length,before+1,'Fast typing is debounced');assert.match(await rows.first().textContent(),/高速钢锭/);
    const slowRequest=page.waitForRequest(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('q')==='slow');
    const slowResponse=page.waitForResponse(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('q')==='slow');
    await search.fill('slow');await slowRequest;await query('gsg');await slowResponse;await delay(50);
    assert.match(await rows.first().textContent(),/高速钢锭/,'The late response cannot replace newer results');
    const beforeComposition=queries.length;
    await search.evaluate(el=>{el.dispatchEvent(new CompositionEvent('compositionstart',{bubbles:true}));el.value='tong';el.dispatchEvent(new InputEvent('input',{bubbles:true,isComposing:true}));});
    await delay(320);assert.equal(queries.length,beforeComposition,'Do not search incomplete IME composition');
    const compositionResponse=page.waitForResponse(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('q')==='tong');
    await search.evaluate(el=>el.dispatchEvent(new CompositionEvent('compositionend',{bubbles:true})));
    await compositionResponse;await settle();assert.match(await rows.first().textContent(),/铜导线/);
    await query('fail');assert.match(await page.locator('#plan-search-status').textContent(),/搜索失败/);assert.equal(await page.locator('#plan-cpu').inputValue(),'cpu2');
    await query('gsg');
    await page.evaluate(()=>document.getElementById('toast').hidden=true);
    fs.mkdirSync('build/verification/plan-search',{recursive:true});
    await page.screenshot({path:'build/verification/plan-search/desktop.png'});
    await page.setViewportSize({width:520,height:900});await page.screenshot({path:'build/verification/plan-search/mobile.png'});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Narrow screen does not overflow');
    const closingRequest=page.waitForRequest(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('q')==='slow');
    const closingResponse=page.waitForResponse(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('q')==='slow');
    await search.fill('slow');await closingRequest;await page.locator('[data-do="close"]').click();
    shortage=false;await preview.click();await search.waitFor();await page.selectOption('#plan-cpu','cpu2');await query('gsg');
    await closingResponse;await delay(50);assert.match(await rows.first().textContent(),/高速钢锭/,'Closing/reopening ignores responses from the old plan');
    assert.equal(await search.inputValue(),'gsg');
    assert.ok(await page.locator('[data-do="submit-plan"]').isEnabled());
    await page.locator('[data-do="submit-plan"]').click();
    await page.waitForFunction(()=>!document.getElementById('modal').open);
    assert.equal(submissions.length,1);assert.equal(submissions[0].cpu,'cpu2');assert.equal(submissions[0].plan,'plan2');assert.equal(plans,2);
    assert.deepEqual(errors,[]);
    console.log('PASS: preview search, debounce, CPU/focus preservation, shortage/all filters, clear, stale response, errors, responsive layout and unchanged submission');
  } finally {await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
