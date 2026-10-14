"use strict";
// Exercise the shipped page with a localhost API fixture. Java tests cover the real AE/pinyin search.
const assert = require('node:assert/strict'), fs = require('node:fs'), http = require('node:http'), {execFileSync} = require('node:child_process'), {createHash} = require('node:crypto');
const {chromium} = require('playwright');
const root = 'port-probe/src/main/resources/webaccount/';
const python = process.env.WEB_LAYOUT_PYTHON || 'C:/Users/MSI-NB/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe';
const nativeIcons = JSON.parse(execFileSync(python, ['-c', String.raw`
import base64, json, zipfile
from pathlib import Path
jars=list(Path('D:/Game/PrismLauncher/instances/modTest/.minecraft/mods').glob('appliedenergistics2-*.jar'))
icons=[]
if jars:
    with zipfile.ZipFile(jars[0]) as archive:
        for name in ['CertusQuartzCrystal','LogicProcessor','EngProcessor','CalcProcessor','Cell1kPart','FluixCrystal']:
            icons.append(base64.b64encode(archive.read('assets/appliedenergistics2/textures/items/ItemMaterial.'+name+'.png')).decode())
else:
    icons=[base64.b64encode(Path('src/main/resources/assets/factoryautomation/textures/items/command.png').read_bytes()).decode()]
print(json.dumps(icons))
`], {windowsHide:true, encoding:'utf8'}));
const icons = new Map(nativeIcons.map(png=>[createHash('sha256').update(Buffer.from(png,'base64')).digest('hex'),Buffer.from(png,'base64')])), hashes=[...icons.keys()];
let iconIndex = 0;
const item = (key, name, registry, missing = '0') => ({key, name, registry, meta:0, mod:'test', count:'1', craftable:true, icon:'/api/v1/icons/'+hashes[iconIndex++%hashes.length], required:'8', stored:'8', craft:'4', missingAmount:missing});
const output = item('output', '流体单元方块 T5（搜索验证示例）', 'test:tank');
const steel = {...item('steel', '高速钢锭', 'test:steel', '12'),required:'20',craft:'0'};
const copper = {...item('copper', '铜导线', 'test:wire'),required:'128',stored:'128',craft:'0',available:'16384',usedPercent:0.78125};
const mixed = {...item('mixed', '库存及合成共同供料', 'test:mixed'),required:'49',stored:'49',craft:'256',craftRounds:'2'};
const crafted = {...item('crafted', '完全依靠合成的中间材料', 'test:crafted'),required:'0',stored:'0',craft:'256',craftRounds:'64'};
const fluid = {...item('fluid', '超大库存的流体供料', 'test:fluid'),fluid:true,required:'512000',stored:'512000',craft:'0',available:'9223372036854775807',usedPercent:512000*100/9223372036854775807};
const fluidCraft = {...item('fluid-craft', '需要合成的流体', 'test:fluidCraft'),fluid:true,required:'0',stored:'0',craft:'32000',craftRounds:'8'};
const unknown = {...item('unknown', '尚未提供库存快照的材料', 'test:unknown'),stored:null,craft:'0',missingAmount:null};
const long = {...item('long', 'Programmable Advanced Buffered Multifluid Dual Input Hatch (LuV)', 'test:long'),craft:'9223372036854775807',craftRounds:'9223372036854775807'};
const materials = [steel, copper, mixed, crafted, fluid, fluidCraft, unknown, long, ...Array.from({length:34}, (_, i) => item('material'+i, '示例材料 '+i, 'test:material'+i))];
const cpus = [1,2].map(i=>({id:'cpu'+i,name:'CPU '+i,bytes:'67108864',coprocessors:4096,busy:false,playerAllowed:true}));
let plans = 0, queries = [], submissions = [], chains = [], shortage = true;
const delay = ms => new Promise(resolve=>setTimeout(resolve,ms));
const matches = (row, q) => !q || (row.name+' '+row.registry).toLowerCase().includes(q.toLowerCase()) || (row.key==='steel' && ['gsg','gaosugang'].includes(q)) || (row.key==='copper' && ['tong','slow'].includes(q));
const server = http.createServer(async(req,res)=>{
  const url = new URL(req.url, 'http://localhost');
  const json = (data, status = 200) => {res.writeHead(status, {'Content-Type':'application/json'});res.end(JSON.stringify(data));};
  if(url.pathname.startsWith('/api/v1/icons/')) {res.writeHead(200,{'Content-Type':'image/png'});return res.end(icons.get(url.pathname.split('/').pop()));}
  if(url.pathname==='/api/v1/devices') return json({devices:[{id:'net',type:'factoryautomation:ae',name:'搜索验证示例',location:'本地测试',canCraft:true,canEdit:true}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types') return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname.endsWith('/views/inventory')) return json({items:[output],total:1});
  if(url.pathname.endsWith('/actions/plan')) return json({id:'plan'+(++plans),status:'calculating'});
  if(url.pathname.endsWith('/views/plan')) {
    const q = url.searchParams.get('q') || '', filter = url.searchParams.get('filter') || 'all';
    queries.push({q,filter,id:url.searchParams.get('id')});
    if(q==='slow') await delay(800);
    if(q==='fail') return json({error:'plan_expired'},409);
    const all = materials.map(row=>({...row,missingAmount:shortage?row.missingAmount:row.missingAmount===null?null:'0'}));
    const rows = all.filter(row=>(filter!=='missing'||BigInt(row.missingAmount||0)>0)&&matches(row,q));
    return json({id:url.searchParams.get('id'),status:'ready',output,materials:rows,materialTypes:all.length,matchedMaterialTypes:rows.length,missingTypes:shortage?1:0,missingKnown:true,simulation:shortage,bytes:'3355443',cpus});
  }
  if(url.pathname.endsWith('/actions/submit')) {
    let body='';for await(const part of req)body+=part;
    submissions.push(JSON.parse(body));return json({id:'order1'});
  }
  if(url.pathname.endsWith('/views/tasks')) return json({tasks:[],total:0,cpus});
  if(url.pathname.endsWith('/views/interfaces')) return json({interfaces:[],total:0});
  if(url.pathname.endsWith('/views/chain')) {
    const query=Object.fromEntries(url.searchParams);chains.push(query);
    const center=materials.find(row=>row.key===query.key);
    return json({nodes:[center,output],edges:[{from:center.key,to:output.key,amount:'1',pattern:'fixture'}],center:center.key,mode:'actual',complete:true});
  }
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
    const preview=page.locator('[data-do="preview"]'), search=page.locator('#plan-search'), rows=page.locator('.plan-material-card');
    const card=key=>page.locator('[data-node-key="plan:'+key+'"]'), metric=(key,name)=>card(key).locator('[data-plan-metric="'+name+'"]');
    await preview.click();await search.waitFor();
    assert.equal(plans,1);assert.equal(await rows.count(),1,'Shortages remain the initial filter');
    assert.equal(await metric('steel','missing').locator('data').getAttribute('value'),'12');
    assert.equal(await metric('steel','craft').count(),0);assert.equal(await metric('steel','rounds').count(),0);
    assert.equal(await metric('steel','percent').count(),0);assert.ok(await card('steel').evaluate(el=>el.classList.contains('plan-missing-card')));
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
    assert.equal(await rows.count(),0);assert.match(await page.locator('.plan-grid-empty').textContent(),/没有匹配的缺料/);
    assert.ok(await page.locator('[data-do="submit-plan"]').isDisabled(),'An empty search cannot permit a deficient plan');
    assert.ok(await page.locator('[data-filter="missing"][data-do="plan-filter"]').isEnabled(),'Global shortage count survives filtering');
    const allResponse=page.waitForResponse(r=>r.url().includes('/views/plan')&&new URL(r.url()).searchParams.get('filter')==='all');
    await page.locator('[data-do="plan-filter"][data-filter="all"]').click();await allResponse;await settle();
    assert.match(await rows.first().textContent(),/铜导线/);assert.equal(await search.inputValue(),'test:wire');
    await page.locator('[data-do="plan-search-clear"]').click();await settle();
    assert.equal(await rows.count(),42);assert.equal(await search.inputValue(),'');
    assert.equal(await metric('copper','stored').locator('data').getAttribute('value'),'128');
    assert.match(await metric('copper','percent').textContent(),/0.78%/);
    assert.match(await metric('copper','percent').locator('span').getAttribute('title'),/0.7813%.*1,6384/);
    assert.equal(await metric('copper','craft').count(),0);assert.equal(await metric('copper','rounds').count(),0);
    assert.equal(await metric('mixed','stored').locator('data').getAttribute('value'),'49');
    assert.equal(await metric('mixed','craft').locator('data').getAttribute('value'),'256');
    assert.equal(await metric('mixed','rounds').locator('data').getAttribute('value'),'2');assert.equal(await metric('mixed','percent').count(),0);
    assert.equal(await metric('crafted','stored').count(),0);assert.equal(await metric('crafted','rounds').locator('data').getAttribute('value'),'64');
    assert.match(await metric('fluid','stored').textContent(),/51.2万.*mB/);assert.match(await metric('fluid','percent').textContent(),/<0.01%/);
    assert.equal(await metric('fluid-craft','craft').locator('small').textContent(),'mB');assert.equal(await metric('fluid-craft','rounds').locator('small').count(),0,'Rounds are operations, not millibuckets');
    assert.match(await card('unknown').textContent(),/库存需求.*8.*可用数量.*未知/);assert.equal(await metric('unknown','stored').count(),0);
    assert.equal(await metric('long','rounds').locator('data').getAttribute('value'),'9223372036854775807');
    assert.equal(await metric('material0','rounds').count(),0,'An unknown operation count must not be inferred');
    await page.waitForFunction(()=>[...document.querySelectorAll('.plan-material-grid img')].slice(0,6).every(img=>img.complete&&img.naturalWidth>0));
    fs.mkdirSync('build/verification/plan-search',{recursive:true});
    await page.screenshot({path:'build/verification/plan-search/grid-desktop.png'});
    const fit=async(columns)=>{
      const dimensions=await page.locator('.plan-material-grid').evaluate(el=>({columns:getComputedStyle(el).gridTemplateColumns.split(' ').length,overflow:el.scrollWidth>el.clientWidth}));
      assert.equal(dimensions.columns,columns);assert.equal(dimensions.overflow,false);
      assert.ok(await card('long').evaluate(el=>el.scrollWidth<=el.clientWidth),'Long names/numbers remain within their card');
    };
    await fit(3);await page.setViewportSize({width:3840,height:2160});await fit(3);
    await page.screenshot({path:'build/verification/plan-search/grid-4k.png'});
    await page.setViewportSize({width:900,height:900});await fit(2);
    await page.screenshot({path:'build/verification/plan-search/grid-tablet.png'});
    await page.setViewportSize({width:390,height:844});await fit(1);
    await page.screenshot({path:'build/verification/plan-search/grid-mobile.png'});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    await page.setViewportSize({width:1440,height:1000});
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
    await page.locator('[data-page="inventory"]').click();await preview.waitFor();await preview.click();await search.waitFor();
    await card('copper').locator('[data-do="plan-chain"]').click();
    await page.locator('#chain-viewport .graph-node').first().waitFor();
    assert.equal(chains.at(-1).task,'plan3');assert.equal(chains.at(-1).key,'copper');assert.equal(chains.at(-1).mode,'actual');
    assert.ok(await page.locator('#modal').evaluate(el=>!el.open));
    assert.deepEqual(errors,[]);
    console.log('PASS: native stock/craft/rounds/missing/usage conditions, fluid units, long values, 4K/tablet/mobile grids, search/CPU/focus preservation, debounce/stale responses, unchanged submission and actual plan chain');
  } finally {await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
