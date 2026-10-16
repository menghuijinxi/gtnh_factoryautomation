"use strict";
// Disposable loopback example server. Example topology is never bundled in either mod.
const fs=require('node:fs'),path=require('node:path'),http=require('node:http'),crypto=require('node:crypto');
const assets=path.resolve(__dirname,'../../port-probe/src/main/resources/webaccount');
const hash=value=>crypto.createHash('sha256').update(value).digest('hex');
const keyItem=hash('diagnostic-logic-processor'),keyFluid=hash('diagnostic-water');
const materials=[
  {key:keyItem,name:'逻辑处理器',registry:'appliedenergistics2:item.ItemMultiMaterial',meta:22,count:'4096',mod:'appliedenergistics2',icon:'/api/v1/icons/'+keyItem,craftable:true},
  {key:keyFluid,name:'水',registry:'water',count:'256000',mod:'minecraft',fluid:true,icon:'/api/v1/icons/'+keyFluid,craftable:false},
  {key:'fluid:fluorine',name:'氟',registry:'fluorine',count:'16000',mod:'gregtech',fluid:true,icon:'',craftable:false}
];
const devices=[
  {id:'diagnostic-main',name:'主仓储网络',location:'128, 64, -32'},
  {id:'diagnostic-circuits',name:'电路生产网络',location:'160, 64, -32'},
  {id:'diagnostic-assembly',name:'装配线供料网络',location:'196, 64, -32'},
  {id:'diagnostic-chemistry',name:'化工网络',location:'224, 64, -16'},
  {id:'diagnostic-remote',name:'月球分厂网络',location:'48, 80, 96',dimension:-28}
].map(d=>({...d,type:'factoryautomation:ae',teamOnly:true,canCraft:true,canEdit:true,dimension:d.dimension || 0}));
function topology(resource=materials[0],device=devices[0].id,direction='out',tick=0) {
  const root='network:'+device;
  const nodes=devices.map(d=>({...d,id:'network:'+d.id,kind:'network',device:d.id}));
  nodes.push({id:'container:buffer',kind:'container',name:resource.fluid?'不锈钢储罐':'物流缓冲箱',dimension:0,location:'180, 64, -32'});
  const edge=(id,from,to,kind,amount,extra={})=>({
    id,from,to,kind,name:kind,active:true,condition:'',dimension:0,location:'161, 64, -32',
    side:'EAST',wireless:false,observing:true,amount:String(amount),started:String(Date.now()-60000),
    lastTransfer:amount?String(Date.now()-2000):'0',display:materials[0],...extra
  });
  const unit=resource.fluid?1000:1;
  const a='network:'+devices[0].id,b='network:'+devices[1].id,c='network:'+devices[2].id,d='network:'+devices[3].id,e='network:'+devices[4].id;
  let edges=[
    edge('main-circuits',a,b,'storage-write',(128+tick)*unit),
    edge('circuits-buffer',b,'container:buffer','export',(64+tick)*unit),
    edge('buffer-assembly','container:buffer',c,'import',64*unit,{location:'181, 64, -32'}),
    edge('main-chemistry',a,d,'storage-write',0,{condition:'受红石控制',location:'225, 64, -16'}),
    edge('assembly-remote',c,e,'storage-write',32*unit,{wireless:true,dimension:-28,location:'49, 80, 96'}),
    edge('remote-main',e,a,'storage-write',0,{active:false,dimension:-28,location:'50, 80, 96'})
  ];
  const seenEdges=new Set();
  for(const forward of [true,false]){
    if(forward&&direction==='in'||!forward&&direction==='out')continue;
    const seen=new Set(),pending=[root];
    while(pending.length){const n=pending.shift();if(seen.has(n))continue;seen.add(n);for(const edge of edges)if((forward?edge.from:edge.to)===n){seenEdges.add(edge);pending.push(forward?edge.to:edge.from);}}
  }
  edges=edges.filter(e=>seenEdges.has(e));
  const visible=new Set([root,...edges.flatMap(e=>[e.from,e.to])]);
  return {resource,root,direction,nodes:nodes.filter(n=>visible.has(n.id)),edges,networkCount:5,scannedNetworks:5,scannedPorts:22,skipped:0,limited:false,complete:true,capturedAt:String(Date.now())};
}
async function start(port=0) {
  const JSZip=require('jszip'),icons=new Map();
  const jar=process.env.GTNH_PREVIEW_AE_JAR || 'D:/Game/MC/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods/appliedenergistics2-rv3-beta-1073-GTNH.jar';
  const zip=await JSZip.loadAsync(fs.readFileSync(jar));
  const png=await zip.file('assets/appliedenergistics2/textures/items/ItemMaterial.LogicProcessor.png').async('nodebuffer');
  icons.set(keyItem,png);
  const minecraft=process.env.GTNH_PREVIEW_MINECRAFT_JAR || 'D:/Game/MC/libraries/com/mojang/minecraft/1.7.10/minecraft-1.7.10-client.jar';
  const vanilla=await JSZip.loadAsync(fs.readFileSync(minecraft));
  const sharp=require('sharp'),water=await vanilla.file('assets/minecraft/textures/blocks/water_still.png').async('nodebuffer');
  const metadata=await sharp(water).metadata();
  icons.set(keyFluid,await sharp(water).extract({left:0,top:0,width:metadata.width,height:metadata.width}).tint('#3f76e4').png().toBuffer());
  const fixture={requests:[],tick:0,fail:false,limited:false,delay:0,catalog:null};
  const server=http.createServer(async(req,res)=>{
    const url=new URL(req.url,'http://127.0.0.1'),p=url.pathname,args=Object.fromEntries(url.searchParams);
    fixture.requests.push({method:req.method,path:p,args});
    const send=(data,type='application/json',status=200)=>{
      const body=Buffer.isBuffer(data)?data:typeof data==='string'?Buffer.from(data):Buffer.from(JSON.stringify(data));
      res.writeHead(status,{'Content-Type':type,'Content-Length':body.length,'Cache-Control':'no-store'});res.end(body);
    };
    try{
      if(p==='/api/v1/auth/me')return send({authenticated:true,name:'本地示例 · 非服务器数据',username:'diagnostic-preview',csrf:'fixture'});
      if(p==='/api/v1/devices')return send({devices,diagnostics:[]});
      if(p==='/api/v1/device-types')return send({types:[{type:'factoryautomation:ae',name:'AE 网络',frontend:'ae'}]});
      if(p==='/api/v1/catalog/items'||p.endsWith('/views/inventory')){
        if(p==='/api/v1/catalog/items' && fixture.catalog){
          const word=(args.q || '').toLowerCase(),limit=Number(args.limit || 60),offset=Number(args.page || 0)*limit;
          let items=fixture.catalog.filter(i=>(args.view!=='recipes'||!i.assembledTool)&&(!word||i.name.includes(word)||i.registry.includes(word))&&(!args.group||i.catalogGroup?.id===args.group));
          items.sort((a,b)=>Number(b.name===word)-Number(a.name===word));
          const matchedTotal=items.length;
          if(args.grouped==='true' && !args.group){
            const groups=new Map(),rows=[];
            for(const item of items){
              if(!item.catalogGroup){rows.push(item);continue;}
              const id=item.catalogGroup.id;
              if(groups.has(id))groups.get(id).catalogGroup.count++;
              else {const row={...item,catalogGroup:{...item.catalogGroup,count:1}};groups.set(id,row);rows.push(row);}
            }
            items=rows.map(row=>row.catalogGroup?.count>1?{...row,grouped:true}:row);
          }
          return send({items:items.slice(offset,offset+limit),total:items.length,matchedTotal});
        }
        const word=(args.q || '').toLowerCase(),items=materials.filter(i=>!word||i.name.includes(word)||i.registry.includes(word)||i===materials[0]&&['ljclq','luojichuliqi'].includes(word)||i.registry==='fluorine'&&word==='fu');
        return send({items,total:items.length,types:materials.length});
      }
      if(p.endsWith('/views/transfers')){
        if(fixture.delay)await new Promise(resolve=>setTimeout(resolve,fixture.delay));
        if(fixture.fail)return send({error:'forbidden'},'application/json',403);
        const data=topology((fixture.catalog || materials).find(i=>i.key===args.key) || materials[0],p.split('/')[4],args.direction,fixture.tick++);
        data.limited=fixture.limited;data.complete=!fixture.limited;
        return send(data);
      }
      if(p.startsWith('/api/v1/icons/'))return send(icons.get(p.split('/').pop()) || png,'image/png');
      if(p.startsWith('/api/v1/presentations'))return send({items:[],presentations:[]});
      if(p==='/api/v1/catalog/recipes')return send({recipes:[],total:0});
      if(p==='/api/v1/auth/logout')return send({authenticated:false});
      if(p==='/'||p.startsWith('/webaccount/')){
        const name=p==='/'?'index.html':p.slice('/webaccount/'.length);
        if(!/^[a-zA-Z0-9_.-]+$/.test(name))return send({error:'not_found'},'application/json',404);
        const file=path.join(assets,name);
        if(!fs.existsSync(file))return send({error:'not_found'},'application/json',404);
        return send(fs.readFileSync(file),name.endsWith('.css')?'text/css':name.endsWith('.js')?'application/javascript':name.endsWith('.html')?'text/html; charset=utf-8':'text/plain');
      }
      send({error:'not_found'},'application/json',404);
    }catch(error){send({error:error.message},'application/json',500);}
  });
  await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(port,'127.0.0.1',resolve);});
  return {server,fixture,url:'http://127.0.0.1:'+server.address().port,materials};
}
module.exports={start,topology};
if(require.main===module)start(Number(process.argv[2] || 0)).then(({url})=>console.log(url+'/#transfers')).catch(error=>{console.error(error);process.exitCode=1;});
