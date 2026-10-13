"use strict";
// Run with the workspace Playwright package; creates an isolated browser and localhost-only fixture.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
const {chromium}=require('playwright');
const key='1'.repeat(64),hiddenKey='2'.repeat(64),image='3'.repeat(64);
let row={presentationKey:key,name:'默认名字',icon:'',description:[]},requests=[],imageRequests=0;
const script=fs.readFileSync('port-probe/src/main/resources/webaccount/presentations.js');
const fixture=`<!doctype html><meta charset="utf-8"><style>#pane{height:120px;overflow:auto}#far{margin-top:1500px}.item-icon,img{display:inline-block;width:32px;height:32px}</style><input id="amount" value="17"><div id="pane"><button id="item" data-presentation-title="${key}" data-presentation-quantity="库存数量：1,2234"><span data-presentation-key="${key}" class="item-icon">?</span><strong><span data-presentation-name="${key}">默认名字</span></strong></button><button id="duplicate"><span data-presentation-key="${key}" class="item-icon">?</span></button><data id="quantity">1.2万</data><div id="far"><span data-presentation-key="${hiddenKey}" class="item-icon">?</span></div></div><script src="/presentations.js"></script><script>window.webPresentations.reset({authenticated:true,uuid:'player1',csrf:'test'});window.webPresentations.scan();</script>`;
const server=http.createServer(async(req,res)=>{
  if(req.url==='/presentations.js'){res.setHeader('Content-Type','application/javascript');res.end(script);return;}
  if(req.url==='/api/v1/catalog/presentations'){
    let body='';for await(const part of req)body+=part;
    const keys=JSON.parse(body).keys;requests.push(keys);
    assert.equal(req.headers['x-csrf-token'],'test');res.setHeader('Content-Type','application/json');res.end(JSON.stringify({items:keys.includes(key)?[row]:[]}));return;
  }
  if(req.url.startsWith('/api/v1/icons/')){imageRequests++;if(imageRequests<=2){res.statusCode=503;res.end('temporary busy');return;}res.setHeader('Content-Type','image/png');res.end(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64'));return;}
  res.setHeader('Content-Type','text/html');res.end(fixture);
});
(async()=>{
  let browser;
  try{
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage();
    const errors=[];page.on('pageerror',error=>errors.push(error.message));
    await page.goto('http://127.0.0.1:'+server.address().port);
    await page.locator('#amount').focus();
    await page.evaluate(()=>document.querySelector('#pane').scrollTop=8);
    await page.waitForFunction(()=>window.webPresentations && document.querySelector('#item').title==='默认名字\n库存数量：1,2234');
    assert.ok(requests.length);assert.deepEqual(requests[0],[key]);
    row={presentationKey:key,name:'客户端中文名 <img src=x>',icon:'/api/v1/icons/'+image,description:['描述第一行','描述第二行'],presentationRevision:'new'};
    await page.waitForFunction(()=>document.querySelector('#item strong').textContent.startsWith('客户端中文名'));
    await page.waitForFunction(()=>[...document.querySelectorAll('#item img,#duplicate img')].every(img=>img.complete && img.naturalWidth>0));
    assert.equal((await page.locator('#item img').getAttribute('src')).split('?')[0],row.icon);
    assert.ok(imageRequests>2,'Transient image failures were retried automatically');
    assert.equal(await page.locator('#duplicate img').count(),1);
    assert.equal(await page.locator('#item strong img').count(),0,'Names are text, never HTML');
    assert.equal(await page.locator('#amount').inputValue(),'17');
    assert.equal(await page.evaluate(()=>document.activeElement.id),'amount');
    assert.equal(await page.locator('#quantity').textContent(),'1.2万');
    assert.equal(await page.evaluate(()=>document.querySelector('#pane').scrollTop),8);
    assert.equal(await page.locator('#item').getAttribute('title'),row.name+'\n库存数量：1,2234\n描述第一行\n描述第二行');
    const applied=await page.evaluate(key=>window.webPresentations.apply({key:'game-key',presentationKey:key,count:'12234',stored:'7',name:'Old',icon:''}),key);
    assert.equal(applied.name,row.name);assert.equal(applied.count,'12234');assert.equal(applied.stored,'7');
    assert.ok(requests.every(keys=>!keys.includes(hiddenKey)),'Offscreen icons were not demanded');
    row={presentationKey:key,name:'再次使用默认名字',icon:'',description:[]};
    await page.waitForFunction(()=>document.querySelector('#item strong').textContent==='再次使用默认名字');
    assert.equal(await page.locator('#item img').count(),0,'Switching source can restore a placeholder');
    const cached={presentationKey:key,name:'重连后服务器已有缓存',icon:'/api/v1/icons/'+image,description:['保留旧图，后台仍核对'],presentationRevision:'cached'};
    row=cached;
    const accepted=await page.evaluate(value=>{
      const fresh=window.webPresentations.accept({...value,count:'77'});
      window.webPresentations.scan();
      return {fresh,visible:document.querySelector('#item strong').textContent};
    },cached);
    assert.equal(accepted.visible,cached.name,'Cached server response displays immediately before the next poll');
    assert.equal(accepted.fresh.count,'77');
    const replacement={...cached,name:'服务器新名称',presentationRevision:'next'};
    const fresh=await page.evaluate(value=>window.webPresentations.accept(value),replacement);
    assert.equal(fresh.name,replacement.name,'An older browser cache must never overwrite a fresh server response');
    await page.evaluate(()=>window.webPresentations.reset({authenticated:false}));
    const count=requests.length;await page.waitForTimeout(3400);assert.equal(requests.length,count,'Logged-out pages must not keep polling');
    assert.deepEqual(errors,[]);
    console.log('PASS: visible demands, immediate cached response, current server data, image retries, retained focus/quantity/scroll, safe text and logout');
  }finally{await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
