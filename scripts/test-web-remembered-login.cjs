"use strict";
// Local UI fixture only. Real TLS cookies, persistence and expiry are covered by WebAuthTest.
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http'),path=require('node:path');
const {chromium}=require('playwright');
const assets=path.resolve('port-probe/src/main/resources/webaccount'),output=path.resolve('build/verification/remembered-login');
fs.mkdirSync(output,{recursive:true});
const week=7*24*60*60*1000;
let clock=1000,session='',code='',deadline=0,rememberFlags=[],resumes=0;
const auth=()=>({authenticated:!!session,...(session?{uuid:'test-player',username:'player',name:'测试玩家',csrf:'test-csrf'}:{})});
const server=http.createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost'),cookies=Object.fromEntries((req.headers.cookie||'').split(';').filter(s=>s.includes('=')).map(s=>s.trim().split('=')));
  const json=(data,headers={})=>{res.writeHead(200,{'Content-Type':'application/json',...headers});res.end(JSON.stringify(data));};
  if(url.pathname==='/api/v1/auth/me')return json({...auth(),remembered:!!cookies.remember});
  if(url.pathname.startsWith('/api/v1/auth/')){
    let raw='';for await(const chunk of req)raw+=chunk;const data=JSON.parse(raw||'{}');
    assert.equal(req.headers.origin,'http://127.0.0.1:'+server.address().port);
    if(url.pathname.endsWith('/start'))return json({attempt:'fixture',first:'n='+data.username+',r='+data.nonce});
    if(url.pathname.endsWith('/finish')){
      rememberFlags.push(data.remember);session='session'+rememberFlags.length;
      code=data.remember?'remembered'+rememberFlags.length:'';deadline=clock+week;
      return json({ok:true,serverProof:'fixture-server-proof'},{'Set-Cookie':['session='+session+'; Path=/; HttpOnly; Max-Age=86400','remember='+code+'; Path=/; HttpOnly; Max-Age='+(code?604800:0)]});
    }
    if(url.pathname.endsWith('/resume')){
      resumes++;
      if(cookies.remember&&cookies.remember===code&&deadline>clock){
        session=session||'resumed'+resumes;deadline=clock+week;
        return json({...auth(),remembered:true},{'Set-Cookie':['session='+session+'; Path=/; HttpOnly; Max-Age=86400','remember='+code+'; Path=/; HttpOnly; Max-Age=604800']});
      }
      return json({...auth(),remembered:false},{'Set-Cookie':'remember=; Path=/; HttpOnly; Max-Age=0'});
    }
    if(url.pathname.endsWith('/logout')){assert.equal(data.csrf,'test-csrf');session=code='';return json({ok:true},{'Set-Cookie':['session=; Path=/; HttpOnly; Max-Age=0','remember=; Path=/; HttpOnly; Max-Age=0']});}
  }
  let name=url.pathname==='/'?'index.html':url.pathname.replace('/webaccount/','');
  if(!/^[a-z0-9_.-]+$/.test(name)||!fs.existsSync(path.join(assets,name))){res.writeHead(404);res.end();return;}
  let data=fs.readFileSync(path.join(assets,name));
  if(name==='index.html')data=Buffer.from(data.toString().replace(/<script src="\/webaccount\/(?!login\.js)[^"]+" defer><\/script>/g,''));
  res.setHeader('Content-Type',name.endsWith('.js')?'application/javascript':name.endsWith('.css')?'text/css':name.endsWith('.png')?'image/png':'text/html');res.end(data);
});
(async()=>{
  let browser,context;
  const errors=[];
  try{
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
    const origin='http://127.0.0.1:'+server.address().port;
    browser=await chromium.launch({headless:true,channel:'msedge'});
    const open=async(state)=>{
      context=await browser.newContext({viewport:{width:1440,height:1000},storageState:state});
      await context.addInitScript(()=>{
        window.Worker=class{postMessage(){queueMicrotask(()=>this.onmessage({data:{proof:'fixture-client-proof',serverProof:'fixture-server-proof'}}));}terminate(){}};
        window.sessionEvents=0;window.addEventListener('web-session',()=>window.sessionEvents++);
      });
      const page=await context.newPage();page.on('pageerror',error=>errors.push(error.message));await page.goto(origin);return page;
    };
    let page=await open();
    await page.waitForFunction(()=>window.webSession?.authenticated===false);
    assert.equal(await page.locator('#remember-login').isChecked(),false);
    await page.screenshot({path:path.join(output,'login-desktop.png'),fullPage:true});
    await page.setViewportSize({width:390,height:844});
    const bounds=await page.locator('.remember-login').boundingBox();assert.ok(bounds.width>100&&bounds.x>=0&&bounds.x+bounds.width<=390);
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth)<=390);
    await page.screenshot({path:path.join(output,'login-mobile.png'),fullPage:true});
    await page.setViewportSize({width:1440,height:1000});
    const login=async(remember)=>{await page.locator('#username').fill('player');await page.locator('#password').fill('fixture-password');await page.locator('#remember-login').setChecked(remember);await page.locator('#submit').click();await page.waitForFunction(()=>window.webSession?.authenticated);};
    await login(false);assert.deepEqual(rememberFlags,[false]);
    assert.ok(!(await context.cookies()).some(c=>c.name==='remember'));
    session='';await page.reload();await page.waitForFunction(()=>window.webSession?.authenticated===false);
    assert.equal(resumes,0,'Unchecked login must not invoke automatic login');
    await login(true);assert.deepEqual(rememberFlags,[false,true]);
    let state=await context.storageState();assert.ok(state.cookies.some(c=>c.name==='remember'&&c.httpOnly));
    assert.ok(state.origins.every(entry=>entry.localStorage.length===0),'Login never stores credentials or passwords in localStorage');
    await context.close();session='';clock+=6*24*60*60*1000;
    page=await open(state);await page.waitForFunction(()=>window.webSession?.authenticated);
    assert.equal(deadline,clock+week);assert.equal(await page.locator('#login').isVisible(),false);
    const events=await page.evaluate(()=>window.sessionEvents);
    await page.evaluate(()=>Promise.all([window.webAccountRefresh(),window.webAccountRefresh()]));
    assert.equal(await page.evaluate(()=>window.sessionEvents),events,'Renewal must preserve the existing application session');
    state=await context.storageState();await context.close();session='';clock+=6*24*60*60*1000;
    page=await open(state);await page.waitForFunction(()=>window.webSession?.authenticated);assert.equal(deadline,clock+week);
    state=await context.storageState();await context.close();session='';clock+=week;
    page=await open(state);await page.waitForFunction(()=>window.webSession?.authenticated===false);
    assert.ok(!(await context.cookies()).some(c=>c.name==='remember'),'An expired credential is cleared');
    await login(true);await page.locator('#logout').click();await page.waitForFunction(()=>window.webSession?.authenticated===false);
    assert.equal(await page.locator('#remember-login').isChecked(),false);
    assert.ok(!(await context.cookies()).some(c=>c.name==='remember'));
    await page.reload();await page.waitForFunction(()=>window.webSession?.authenticated===false);assert.deepEqual(errors,[]);
    console.log('PASS: unchecked default, opt-in payload, browser/server restart, rolling seven days, inactive expiry, cookie removal, logout, coalesced renewal, preserved session and desktop/mobile layout');
  }finally{await context?.close();await browser?.close();await new Promise(resolve=>server.close(resolve));}
})().catch(error=>{console.error(error);process.exitCode=1;});
