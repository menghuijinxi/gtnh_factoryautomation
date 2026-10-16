"use strict";
// Local example data and an isolated browser exercise the shipped layouts; no game server is contacted.
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),{spawn}=require('node:child_process');
const {chromium}=require('playwright');
const output=path.resolve('build/verification/web-layout');fs.mkdirSync(output,{recursive:true});
const python=process.env.WEB_LAYOUT_PYTHON || 'C:/Users/MSI-NB/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe';
const fixture=String.raw`
import importlib.util, hashlib, sys
sys.dont_write_bytecode=True
from urllib.parse import urlparse, parse_qs
spec=importlib.util.spec_from_file_location('preview','scripts/research/PreviewWebUI.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
base=list(m.ITEMS)
for n in range(160):
    source=base[n%len(base)];key=hashlib.sha256(('layout-'+str(n)).encode()).hexdigest()
    m.pngs[key]=m.pngs[source['key']]
    m.ITEMS.append(dict(source,key=key,name=source['name']+' '+str(n+1),icon='/api/v1/icons/'+key))
m.TASK['materials']=[dict(i,stored='128',active='16' if n%3==0 else '0',pending='96' if n%3==1 else '0',unfinished=n%3!=2) for n,i in enumerate(m.ITEMS[:96])]
m.TASK['materials'][0]['stored']='1223456789012345678'
m.TASK['materials'][0]['description']=['机器类型：电路装配线']
m.TASK['output']=dict(m.TASK['output'],name='Programmable Advanced Buffered Multifluid Dual Input Hatch (LuV)',count='1')
original=m.Handler.do_GET
def get(self):
    parsed=urlparse(self.path)
    if parsed.path.endswith('/views/tasks'):
        args={k:v[0] for k,v in parse_qs(parsed.query).items()}
        rows=m.TASK['materials'];word=args.get('materialQ','')
        if word: rows=[i for i in rows if word in i['name'] or word in '\n'.join(i.get('description',[])) or word=='dianluzhuangpeixian' and i.get('description')]
        state=args.get('materialFilter','all')
        if state!='all': rows=[i for i in rows if ('active' if int(i['active']) else 'pending' if int(i['pending']) else 'completed')==state]
        return self.send(dict(tasks=[dict(m.TASK,materials=rows)],total=1,cpus=[]))
    if parsed.path.endswith('/views/chain'):
        args={k:v[0] for k,v in parse_qs(parsed.query).items()};center=args.get('key',m.ITEMS[1]['key'])
        selected=next((i for i in m.ITEMS if i['key']==center),m.ITEMS[1]);others=[i for i in m.ITEMS[:6] if i['key']!=center]
        nodes=[selected,others[0],others[1]]
        return self.send(dict(nodes=[dict(i,matches=True) for i in nodes],edges=[{'from':others[0]['key'],'to':center,'amount':'2','pattern':'fixture'},{'from':center,'to':others[1]['key'],'amount':'1','pattern':'fixture'}],center=center,mode=args.get('mode','actual'),complete=True,notice='独立本地布局验证示例。'))
    return original(self)
m.Handler.do_GET=get
server=m.ThreadingHTTPServer(('127.0.0.1',0),m.Handler);server.login=False;server.preview_plans={};server.preview_orders=[];server.preview_missing=False
server.preview_tasks=[dict(m.TASK)]
print('http://127.0.0.1:'+str(server.server_port),flush=True);server.serve_forever()
`;
const helper=spawn(python,['-u','-c',fixture],{cwd:process.cwd(),windowsHide:true,stdio:['ignore','pipe','pipe']});
let errors='';helper.stderr.on('data',data=>errors+=data);
const url=new Promise((resolve,reject)=>{helper.stdout.once('data',data=>resolve(data.toString().trim()));helper.once('exit',code=>reject(new Error('Preview failed '+code+': '+errors)));});
const measure=page=>page.evaluate(()=>{
  const rect=selector=>{const node=document.querySelector(selector);if(!node)return null;const r=node.getBoundingClientRect();return {x:r.x,y:r.y,width:r.width,height:r.height,bottom:r.bottom,scrollHeight:node.scrollHeight,clientHeight:node.clientHeight,scrollTop:node.scrollTop};};
  return {viewport:innerHeight,document:document.documentElement.scrollHeight,content:rect('#content'),graph:rect('.chain-graph'),chainPanel:rect('.chain-panel'),grid:rect('.material-grid-scroll'),overview:rect('.task-overview'),main:rect('.task-main'),materials:rect('.task-materials'),columns:document.querySelector('.task-material-grid')?getComputedStyle(document.querySelector('.task-material-grid')).gridTemplateColumns.split(' ').length:0,editor:rect('.editor-panel'),editorNote:rect('.editor-panel .draft-note'),picker:rect('.picker'),inventory:rect('.picker .inventory'),cards:document.querySelectorAll('.picker .item-card').length,firstCard:rect('.picker .item-card')};
});
const materialStates=page=>page.locator('.task-material-card').evaluateAll(cards=>cards.map(card=>{
  const badge=card.querySelector('.material-state'),style=getComputedStyle(badge),box=badge.getBoundingClientRect(),heading=card.querySelector('.material-card-heading').getBoundingClientRect();
  const luminance=color=>color.match(/[\d.]+/g).slice(0,3).map(Number).map(n=>n/255).map(n=>n<=.04045?n/12.92:((n+.055)/1.055)**2.4).reduce((sum,n,i)=>sum+n*[.2126,.7152,.0722][i],0);
  const ink=luminance(style.color),background=luminance(style.backgroundColor);
  return {state:card.dataset.state,label:badge.textContent,background:style.backgroundColor,stripe:getComputedStyle(card).borderLeftColor,font:Number.parseFloat(style.fontSize),weight:Number(style.fontWeight),contrast:(Math.max(ink,background)+.05)/(Math.min(ink,background)+.05),fits:box.height>=24 && box.x>=heading.x && box.right<=heading.right+1 && box.y>=heading.y && box.bottom<=heading.bottom+1};
}));
(async()=>{
  let browser;
  try{
    const base=await url;browser=await chromium.launch({headless:true,channel:'msedge'});
    const page=await browser.newPage({viewport:{width:2048,height:1060}}), failures=[];
    page.on('pageerror',error=>failures.push(error.message));
    const results=[];
    for(const name of (process.env.WEB_LAYOUT_PAGES || 'crafting,chain,patterns,expanded').split(',')){
      await page.goto(base+'/#'+(name==='chain'?'crafting':name));
      if(name==='chain')await page.locator('.task-materials [data-do="chain"]').first().click();
      await page.locator('#content[data-page="'+name+'"][aria-busy="false"]').waitFor();
      await page.waitForTimeout(600);
      if(name==='chain')await page.locator('#chain-viewport .graph-node').first().waitFor();
      if(['patterns','expanded'].includes(name))await page.locator('.picker .item-card').first().waitFor();
      let data=await measure(page);results.push({page:name,size:'2048x1060',...data});
      fs.writeFileSync(path.join(output,'measurements.json'),JSON.stringify(results,null,2));
      await page.screenshot({path:path.join(output,name+'.png'),fullPage:true});
      assert.ok(data.document<=1062,name+' overflows the desktop viewport: '+JSON.stringify(data));
      if(name==='chain')assert.ok(data.chainPanel.bottom-data.graph.bottom<70,'Graph leaves unused space below it');
      if(name==='crafting'){
        assert.ok(data.grid.height/data.main.height>.7,'Materials should occupy over 70% of the main column: '+JSON.stringify(data));
        assert.ok(data.overview.height<100,'Task summary still crowds out materials');
        assert.ok(data.columns>=5,'Wide screen should show at least five material columns');
        assert.ok(Math.abs(data.materials.bottom-data.grid.bottom)<5,'Material grid does not fill its panel');
        const states=await materialStates(page);
        assert.equal(new Set(states.map(s=>s.background)).size,3,'Each material state needs a distinct badge background');
        assert.equal(new Set(states.map(s=>s.stripe)).size,3,'Selection must preserve the three state colors');
        assert.ok(states.every(s=>s.label===({active:'正在加工',pending:'待加工',completed:'已完成'}[s.state]) && s.font>=12 && s.weight>=600 && s.contrast>=4.5 && s.fits),'State badges should be readable, unclipped and near the name: '+JSON.stringify(states.slice(0,3)));
        const grid=page.locator('.material-grid-scroll');
        await grid.evaluate(el=>el.scrollTop=300);
        await page.waitForTimeout(4300);assert.ok(await grid.evaluate(el=>el.scrollTop)>=290,'Polling loses grid position');
        const card=page.locator('.task-material-card').nth(data.columns*2);
        const selectedKey=await card.locator('[data-do="material"]').getAttribute('data-key');
        await card.locator('[data-do="material"]').click();
        await page.waitForFunction(key=>Array.from(document.querySelectorAll('.material-select')).some(button=>button.dataset.key===key && button.getAttribute('aria-pressed')==='true'),selectedKey);
        assert.equal(await card.locator('[data-do="material"]').getAttribute('aria-pressed'),'true');
        assert.ok(await grid.evaluate(el=>el.scrollTop)>100,'Selecting a material loses grid position');
        const identity=page.locator('[data-inspector-section="identity"]');
        await identity.locator('summary').click();await page.waitForTimeout(4300);
        assert.ok(await identity.evaluate(el=>el.open),'Polling collapses inspected information');
        await page.locator('#search-material').fill('dianluzhuangpeixian');
        await page.waitForFunction(()=>document.querySelectorAll('.task-material-card').length===1);
        assert.match(await page.locator('.material-card-counts .number-value').first().getAttribute('title'),/122,3456,7890,1234,5678/,'Full quantities are available on hover');
        await page.locator('#search-material').fill('missing-example');
        await page.locator('.material-grid-empty').waitFor();
        assert.match(await page.locator('.material-grid-empty').textContent(),/没有匹配/);
        await page.locator('#search-material').fill('');
        await page.waitForFunction(()=>document.querySelectorAll('.task-material-card').length===96);
        for(const filter of ['pending','active','completed']){
          await page.locator('[data-do="material-filter"][data-filter="'+filter+'"]').click();
          await page.waitForFunction(state=>document.querySelectorAll('.task-material-card[data-state="'+state+'"] .material-state').length===32 && document.getElementById('content').getAttribute('aria-busy')==='false',filter);
          assert.equal(await page.locator('.task-material-card[data-state="'+filter+'"] .material-state').count(),32);
        }
        await page.locator('[data-do="material-filter"][data-filter="all"]').click();
        await page.waitForFunction(()=>document.querySelectorAll('.task-material-card').length===96);
        await grid.evaluate(el=>el.scrollTop=0);
      }
      if(data.picker){
        assert.ok(data.content.bottom-data.picker.bottom<28,'Picker leaves unused space below it');
        const before=await page.locator('.picker .item-card').first().getAttribute('data-key');
        await page.locator('.picker [data-do="next"]').click();await page.waitForTimeout(300);
        assert.notEqual(await page.locator('.picker .item-card').first().getAttribute('data-key'),before,'Responsive picker pagination does not advance');
        await page.locator('.picker .item-card').first().click();
        await page.locator('.input-grid-wrap .slot img').first().waitFor();
        if(name==='expanded')await page.locator('#slot-count').fill('25');
      }
      await page.screenshot({path:path.join(output,name+'.png'),fullPage:true});
      await page.setViewportSize({width:1440,height:900});await page.waitForTimeout(600);
      data=await measure(page);results.push({page:name,size:'1440x900',...data});
      fs.writeFileSync(path.join(output,'measurements.json'),JSON.stringify(results,null,2));
      await page.screenshot({path:path.join(output,name+'-1440.png'),fullPage:true});
      assert.ok(data.document<=902,name+' overflows at 1440x900: '+JSON.stringify(data));
      if(name==='crafting'){
        assert.ok(data.grid.height/data.main.height>.65,'Long item name crowds out materials: '+JSON.stringify(data));
        assert.ok(data.columns>=3,'1440px should show three material columns');
        assert.ok(Math.abs(data.materials.bottom-data.grid.bottom)<5,'Material grid does not fill its panel at 1440x900');
      }
      if(data.picker)assert.ok(data.inventory.height>=data.firstCard.height,'A full row of materials is clipped: '+JSON.stringify(data));
      if(name==='expanded')assert.equal(await page.locator('#slot-count').inputValue(),'25','Responsive refresh loses edited quantity');
      await page.setViewportSize({width:2560,height:1325});await page.waitForTimeout(600);
      data=await measure(page);results.push({page:name,size:'2560x1325',...data});
      fs.writeFileSync(path.join(output,'measurements.json'),JSON.stringify(results,null,2));
      assert.ok(data.document<=1327,name+' overflows a zoomed-out desktop');
      if(data.picker){
        assert.ok(data.content.bottom-data.picker.bottom<28,'Tall window leaves an empty footer');
        assert.ok(data.cards>16,'Tall picker still only loads a fixed short list');
      }
      if(name==='expanded')assert.ok(data.editor.bottom-data.editorNote.bottom<40,'Expanded editor absorbs the extra height instead of showing more materials');
      await page.screenshot({path:path.join(output,name+'-2560.png'),fullPage:true});
      if(name==='crafting'){
        for(const size of [{width:2560,height:864},{width:1920,height:1080},{width:2560,height:1440},{width:3840,height:2160}]){
          await page.setViewportSize(size);await page.waitForTimeout(300);
          data=await measure(page);const label=size.width+'x'+size.height;
          results.push({page:name,size:label,...data});
          fs.writeFileSync(path.join(output,'measurements.json'),JSON.stringify(results,null,2));
          await page.screenshot({path:path.join(output,name+'-'+label+'.png'),fullPage:true});
          assert.ok(data.grid.height/data.main.height>.65,'Materials leave too much space for metadata at '+label+': '+JSON.stringify(data));
          assert.ok(Math.abs(data.materials.bottom-data.grid.bottom)<5,'Material grid does not fill its panel at '+label+': '+JSON.stringify(data));
          assert.ok(data.document<=size.height+2,'Crafting page overflows at '+label+': '+JSON.stringify(data));
        }
        const grid=page.locator('.material-grid-scroll');
        await grid.evaluate(el=>el.scrollTop=el.scrollHeight);
        const last=await page.locator('.task-material-card').last().boundingBox(),box=await grid.boundingBox();
        assert.ok(last.y>=box.y && last.y+last.height<=box.y+box.height+2,'The last material is clipped at 4K');
      }
      await page.setViewportSize({width:390,height:844});await page.waitForTimeout(500);
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),name+' overflows mobile width');
      if(name==='crafting'){
        assert.ok(await page.locator('.material-card-counts>span').evaluateAll(cells=>cells.every(cell=>{const value=cell.querySelector('data').getBoundingClientRect(),label=cell.querySelector('small').getBoundingClientRect(),box=cell.getBoundingClientRect();return value.x>=label.right && value.right<=box.right+1;})),'Large quantities overlap labels on mobile');
        assert.ok((await materialStates(page)).every(s=>s.fits),'State badges are clipped on mobile');
      }
      await page.screenshot({path:path.join(output,name+'-mobile.png'),fullPage:true});
      await page.setViewportSize({width:2048,height:1060});
    }
    assert.deepEqual(failures,[]);
    fs.writeFileSync(path.join(output,'measurements.json'),JSON.stringify(results,null,2));
    console.log('PASS: primary material grid, compact summary, exact quantities, search/filter, selection, poll scroll/details, full-height chain, responsive picker and mobile layout');
  }finally{await browser?.close();helper.kill();}
})().catch(error=>{console.error(error);process.exitCode=1;});
