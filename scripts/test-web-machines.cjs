"use strict";
// Isolated loopback fixture: real web assets, simulated machine data, no Minecraft world or account changes.
const assert = require('node:assert/strict'), fs = require('node:fs'), path = require('node:path'), http = require('node:http');
const {chromium} = require('playwright');
const assets = path.resolve('port-probe/src/main/resources/webaccount');
const output = path.resolve('build/verification/web-machines');
fs.mkdirSync(output, {recursive:true});
const png = fs.readFileSync('src/main/resources/assets/factoryautomation/textures/items/machine_web_cover.png');
const key = 'a'.repeat(64), machineType = 'gregtech:machine';
let noAe = false, visible = true, running = true, reads = 0;
const machine = n => ({id:'machine-'+n, type:machineType, name:'反应釜 '+n, label:n===0?'化工生产线':'', dimension:0, location:`${12+n}, 64, -5`, teamOnly:true, readOnly:true,
  display:{key:key+n, name:n===0?'大型化学反应釜':'电路组装机 '+n, registry:'gregtech:gt.blockmachines', meta:210+n, mod:'gregtech', count:'1', icon:'/api/v1/icons/'+key, description:['机器类型：化学反应釜']},
  status:n===0?(running?'running':'idle'):n%3===0?'shutdown':n%2===0?'disabled':'idle', progressTicks:n===0?'40':undefined, durationTicks:n===0?'100':undefined,
  energy:'12234', capacity:'1200000000'});
const server = http.createServer((req,res)=>{
  const url=new URL(req.url,'http://localhost'), p=url.pathname;
  const send=(data,status=200,type='application/json')=>{res.writeHead(status,{'Content-Type':type});res.end(Buffer.isBuffer(data)||typeof data==='string'?data:JSON.stringify(data));};
  if(p==='/api/v1/auth/me')return send({authenticated:true,name:'本地验证',username:'fixture',csrf:'fixture'});
  if(p==='/api/v1/device-types')return send({types:[{type:machineType,name:'机器信息'},...(!noAe?[{type:'factoryautomation:ae',name:'AE 网络'}]:[])]});
  if(p==='/api/v1/devices')return send({devices:[...(!noAe?[{id:'network-1',type:'factoryautomation:ae',name:'ME 主网络',location:'16,64,-8'}]:[]),...(visible?[machine(0)]:[])]});
  if(p==='/api/v1/devices/overview'){
    let rows=visible?Array.from({length:29},(_,n)=>machine(n)):[];
    const q=url.searchParams.get('q') || '', filter=url.searchParams.get('filter') || 'all';
    if(q)rows=rows.filter(m=>[m.name,m.display.name,m.location,m.display.description.join(' ')].some(s=>s.includes(q)) || q==='fanyingfu'&&m.id==='machine-0');
    if(filter!=='all')rows=rows.filter(m=>m.status===filter);
    const offset=Number(url.searchParams.get('offset')||0),limit=Number(url.searchParams.get('limit')||24);
    return send({machines:rows.slice(offset,offset+limit),total:rows.length});
  }
  const match=p.match(/^\/api\/v1\/devices\/machine-(\d+)\/views\/state$/);
  if(match){
    reads++;if(!visible)return send({error:'forbidden'},403);
    return send({...machine(Number(match[1])),inputRate:'32768',outputRate:'0',info:['维护状态：正常','效率：100%','<script>native</script>',...Array.from({length:60},(_,i)=>'原生信息 '+i)],items:[{...machine(0).display,name:'铜锭',count:'12234',slot:1}],fluids:[{...machine(0).display,name:'水',count:'144000',tank:1,capacity:'256000'}]});
  }
  if(p.endsWith('/views/inventory'))return send({items:[],total:0});
  if(p.startsWith('/api/v1/icons/'))return send(png,200,'image/png');
  if(p==='/api/v1/catalog/presentations')return send({presentations:[],pending:false});
  const name=p==='/'?'index.html':p.replace('/webaccount/','');
  if(!/^[a-zA-Z0-9_.-]+$/.test(name)||!fs.existsSync(path.join(assets,name)))return send({},404);
  return send(fs.readFileSync(path.join(assets,name)),200,name.endsWith('.css')?'text/css':name.endsWith('.js')?'text/javascript':name.endsWith('.png')?'image/png':'text/html');
});
(async()=>{
  let browser;
  try{
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    const base='http://127.0.0.1:'+server.address().port;
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:1920,height:1080}}),errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto(base+'/#machines');
    await page.locator('.machine-card').first().waitFor();
    assert.equal(await page.locator('.machine-card').count(),24);
    assert.equal(await page.locator('#networks').inputValue(),'network-1','AE selection is preserved when viewing machines');
    assert.equal(await page.locator('.sidebar [data-page="machines"]').isVisible(),true);
    assert.ok((await page.locator('.machine-inspector').innerText()).includes('<script>native</script>'),'Native lines are displayed as text');
    assert.equal(await page.locator('.machine-native-info script').count(),0);
    assert.equal(await page.locator('.machine-card').first().locator('data[value="12234"]').getAttribute('title'),'1,2234');
    assert.equal(await page.locator('.machine-card').nth(1).locator('.progress').count(),0,'Idle cards hide nonexistent recipe progress');
    await page.locator('.machine-card').nth(1).click();
    await page.waitForFunction(()=>document.querySelector('.machine-inspector h2')?.textContent==='电路组装机 1');
    await page.locator('.machine-inspector').evaluate(el=>el.scrollTop=350);
    await page.locator('#search-machines').focus();
    const before=reads;
    await page.waitForFunction(n=>document.querySelector('.machine-inspector').scrollTop>=345,before);
    await page.waitForTimeout(4300);
    assert.ok(reads>before,'Machine state updates automatically');
    assert.ok(await page.locator('.machine-inspector').evaluate(el=>el.scrollTop)>=345,'Polling preserves inspector scroll');
    assert.equal(await page.locator('#search-machines').evaluate(el=>el===document.activeElement),true);
    await page.locator('.machine-toolbar [data-filter="running"]').click();
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===1);
    running=false;
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===0,{},{timeout:6500});
    assert.equal(await page.locator('.machine-inspector .machine-native-info').count(),0,'Removed or filtered machines clear stale details');
    running=true;
    await page.locator('.machine-toolbar [data-filter="all"]').click();
    await page.locator('#search-machines').fill('fanyingfu');
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===1);
    await page.locator('#search-machines').fill('');
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===24);
    await page.locator('[data-do="next"][data-kind="machines"]').click();
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===5);
    await page.locator('[data-do="prev"][data-kind="machines"]').click();
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===24);
    for(const [width,height] of [[1920,1080],[3840,2160],[390,844]]){
      await page.setViewportSize({width,height});
      await page.locator('.machine-inspector').evaluate(el=>el.scrollTop=0);
      await page.evaluate(()=>window.scrollTo(0,0));
      await page.waitForTimeout(100);
      const metrics=await page.evaluate(()=>({width:document.documentElement.scrollWidth,viewport:innerWidth,overflow:[...document.querySelectorAll('body *')].filter(el=>el.getBoundingClientRect().right>innerWidth+1).map(el=>[el.tagName,el.className,el.getBoundingClientRect().width]).slice(0,12)}));
      await page.screenshot({path:path.join(output,`machines-${width}.png`),fullPage:width<600});
      assert.ok(metrics.width<=metrics.viewport+1,'Horizontal overflow '+JSON.stringify(metrics));
    }
    visible=false;
    await page.waitForFunction(()=>document.querySelectorAll('.machine-card').length===0,{},{timeout:6500});
    assert.ok((await page.locator('#content').innerText()).includes('网页信息覆盖板'));
    noAe=true;visible=true;
    await page.goto(base+'/#inventory');
    await page.waitForFunction(()=>location.hash==='#machines');
    await page.locator('.machine-card').first().waitFor();
    assert.equal(await page.locator('.sidebar [data-page="inventory"]').isVisible(),false,'Machine-only servers avoid AE pages');
    assert.deepEqual(errors,[]);
    console.log('Machine dashboard passed: filters, search, paging, native text, live state, scroll/focus, permissions and desktop/4K/mobile layouts.');
  }finally{
    if(browser)await browser.close();await new Promise(resolve=>server.close(resolve));
  }
})().catch(error=>{console.error(error);process.exitCode=1;});
