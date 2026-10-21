"use strict";
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const root='port-probe/src/main/resources/webaccount/', output='build/verification/auto-pattern';
const item=(key,name)=>({key,name,registry:'test:'+key,meta:0,count:'1',craftable:true,mod:'test'});
const goal=item('goal','工业炼金塔'), missing={...item('missing','小型钢流体管道'),missingAmount:'33',stored:'0',craft:'0'};
const recipes=['crafting','machine','arcane'].map((kind,n)=>({id:'registered-'+n,autoPattern:true,kind,machine:['工作台','流体固化器','神秘时代奥术工作台'][n],width:3,inputs:[{choices:[{...missing,count:'1'}]}],outputs:[goal],eut:'120',durationTicks:kind==='machine'?20:0}));
recipes[1].outputs=[{...goal,count:'4'}];
let requests=[], canEdit=true, fail='', capacityCards=0, installed=new Set();
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost');
  const json=(data,status=200)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/devices')return json({devices:[{id:'net',type:'factoryautomation:ae',name:'验证网络',location:'本地验证',canCraft:true,canEdit}],diagnostics:[]});
  if(url.pathname==='/api/v1/device-types')return json({types:[{type:'factoryautomation:ae'}]});
  if(url.pathname==='/api/v1/catalog/items')return json({items:[goal,missing],total:2});
  if(url.pathname==='/api/v1/catalog/recipes')return json({recipes,total:3});
  if(url.pathname==='/api/v1/catalog/presentations')return json({items:[]});
  if(url.pathname.endsWith('/views/inventory'))return json({items:[goal],total:1});
  if(url.pathname.endsWith('/actions/plan'))return json({id:'plan'});
  if(url.pathname.endsWith('/views/plan'))return json({status:'ready',output:goal,bytes:'1024',simulation:true,materials:[missing],missingTypes:1,missingKnown:true,cpus:[]});
  if(url.pathname.endsWith('/actions/recipe-encode')){
    let body='';for await(const part of req)body+=part;
    const input=JSON.parse(body);requests.push(input);
    await new Promise(resolve=>setTimeout(resolve,150));
    if(fail)return json({error:fail},409);
    const key=input.recipe+':'+(input.multiplier || '1'),existing=installed.has(key);installed.add(key);
    return json({ok:true,existing,arcane:input.recipe==='registered-2',capacityCards:existing?0:capacityCards,dimension:0,location:'12, 7, -8',machine:'13, 7, -8',slot:2});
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
    page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port+'/#inventory');
    await page.locator('[data-do="item"]').first().click();await page.locator('[data-do="preview"]').click();
    await page.locator('[data-do="plan-recipe"]').waitFor();
    assert.match(await page.locator('.plan-missing-card').textContent(),/小型钢流体管道/);
    assert.equal(await page.locator('.plan-missing-card [data-do="plan-chain"]').count(),1);
    await page.screenshot({path:output+'/missing-desktop.png'});
    await page.locator('[data-do="plan-recipe"]').click();
    await page.locator('.recipe-card').first().waitFor();
    assert.equal(await page.locator('#modal').evaluate(el=>el.open),false);
    assert.equal(await page.locator('[data-do="auto-pattern"]').count(),3);
    const multiplier=page.locator('.auto-pattern-multiplier').nth(1),machine=page.locator('[data-do="auto-pattern"]').nth(1);
    assert.deepEqual(await page.locator('.auto-pattern-multiplier').evaluateAll(inputs=>inputs.map(input=>[input.value,input.disabled])),[['1',true],['1',false],['1',true]]);
    const recipeRequest=await page.request.get('http://127.0.0.1:'+server.address().port+'/api/v1/catalog/recipes');assert.equal(recipeRequest.status(),200);
    await page.screenshot({path:output+'/recipes-desktop.png'});
    const first=page.locator('[data-do="auto-pattern"]').first();await first.click();
    await page.waitForFunction(()=>document.querySelector('.recipe-auto-actions')?.textContent.includes('槽位 3'));
    assert.deepEqual(requests,[{recipe:'registered-0'}]);
    await first.click();await page.waitForFunction(()=>document.querySelector('.recipe-auto-actions')?.textContent.includes('已存在'));
    assert.equal(installed.size,1);
    for(const value of ['0','-1','1.5','1e3','9223372036854775808']){
      await multiplier.fill(value);const before=requests.length;await machine.click();
      assert.equal(requests.length,before,'Invalid multiplier must not submit: '+value);
    }
    await multiplier.fill('64');
    fail='no_matching_pattern_target';await machine.evaluate(button=>{button.click();button.click();});
    await page.waitForFunction(()=>document.querySelectorAll('.auto-pattern-multiplier')[1].disabled);
    assert.ok(await multiplier.isDisabled());
    await page.waitForFunction(()=>document.querySelector('.recipe-auto-error')?.textContent.includes('电路'));
    assert.equal(requests.length,3,'Double click must submit once');
    assert.deepEqual(requests.at(-1),{recipe:'registered-1',multiplier:'64'});
    assert.ok(await machine.isEnabled());assert.ok(await multiplier.isEnabled());assert.equal(await multiplier.inputValue(),'64');
    assert.match(await page.locator('.recipe-auto-error').textContent(),/接口/);
    for(const [code,message] of [['pattern_capacity_card_missing','样板容量卡不足'],['pattern_interfaces_full','已达上限'],['pattern_capacity_install_failed','接口未能启用'],['pattern_target_compressor_required','普通压缩机']]){
      fail=code;await page.locator('[data-do="auto-pattern"]').nth(1).click();
      await page.waitForFunction(message=>!document.querySelectorAll('[data-do="auto-pattern"]')[1]?.disabled&&document.querySelector('.recipe-auto-error')?.textContent.includes(message),message);
      assert.ok(await page.locator('[data-do="auto-pattern"]').nth(1).isEnabled());
    }
    fail='';capacityCards=1;await page.locator('[data-do="auto-pattern"]').nth(1).click();
    await page.waitForFunction(()=>document.querySelectorAll('.recipe-auto-actions')[1]?.textContent.includes('自动安装 1 张样板容量卡'));
    await page.locator('[data-do="auto-pattern"]').nth(1).click();
    await page.waitForFunction(()=>document.querySelectorAll('.recipe-auto-actions')[1]?.textContent.includes('已存在'));
    assert.ok(!(await page.locator('.recipe-auto-actions').nth(1).textContent()).includes('自动安装'));
    await multiplier.fill('9007199254740993');await machine.click();
    await page.waitForFunction(()=>!document.querySelectorAll('[data-do="auto-pattern"]')[1].disabled);
    assert.deepEqual(requests.at(-1),{recipe:'registered-1',multiplier:'9007199254740993'});
    assert.ok(!(await page.locator('.recipe-auto-actions').nth(1).textContent()).includes('已存在'),'A different multiplier must create another pattern');
    await multiplier.fill('64');
    capacityCards=0;await page.locator('[data-do="auto-pattern"]').nth(2).click();
    await page.waitForFunction(()=>document.querySelectorAll('.recipe-auto-actions')[2]?.textContent.includes('已写入知识核心'));
    for(const [width,height] of [[3840,2160],[390,844]]){
      await page.setViewportSize({width,height});await page.screenshot({path:output+'/recipes-'+width+'.png',fullPage:true});
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'Recipe page overflows at '+width);
      const inputBox=await multiplier.boundingBox(),buttonBox=await machine.boundingBox();
      assert.ok(inputBox.width>=75,'Multiplier field must stay usable at '+width);
      assert.ok(inputBox.x>=buttonBox.x+buttonBox.width,'Multiplier field must follow the button at '+width);
    }
    canEdit=false;await page.locator('[data-do="refresh"]').click();
    await page.waitForFunction(()=>[...document.querySelectorAll('[data-do="auto-pattern"]')].every(el=>el.disabled));
    assert.ok(await multiplier.isDisabled());
    const old=requests.length;await page.locator('[data-do="auto-pattern"]').first().evaluate(el=>el.click());assert.equal(requests.length,old);
    assert.deepEqual(errors,[]);
    console.log('PASS: automatic pattern multiplier defaults to 1, scales by 64, preserves exact long values, rejects invalid input, retains edits on retry, guards double clicks and permissions; native crafting fixed at 1; capacity-card feedback; desktop/4K/mobile layout');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
