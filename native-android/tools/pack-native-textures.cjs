const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib'),crypto=require('node:crypto');
const source='D:/mc/GT_New_Horizons_2.9.2_Java_17-26/.minecraft/mods';
const assets='D:/MCFUWUQI/gtnh_factoryautomation/native-android/app/src/main/assets/catalog';
const rows=new Map(),hashes=new Set();
for(const jar of fs.readdirSync(source).filter(n=>n.endsWith('.jar'))) {
 const buf=fs.readFileSync(path.join(source,jar));let end=-1;
 for(let i=buf.length-22;i>=Math.max(0,buf.length-65558);i--)if(buf.readUInt32LE(i)===0x06054b50){end=i;break;}
 if(end<0)continue;let at=buf.readUInt32LE(end+16),count=buf.readUInt16LE(end+10);
 for(let i=0;i<count && at+46<buf.length;i++){
  if(buf.readUInt32LE(at)!==0x02014b50)break;
  const method=buf.readUInt16LE(at+10),size=buf.readUInt32LE(at+20),nameLen=buf.readUInt16LE(at+28),extra=buf.readUInt16LE(at+30),comment=buf.readUInt16LE(at+32),offset=buf.readUInt32LE(at+42),name=buf.subarray(at+46,at+46+nameLen).toString('utf8');at+=46+nameLen+extra+comment;
  const match=/^assets\/([^/]+)\/textures\/(items|blocks)\/(.+)\.png$/i.exec(name);
  if(!match||size>262144)continue;
  const start=offset+30+buf.readUInt16LE(offset+26)+buf.readUInt16LE(offset+28);let png;
  try{const bytes=buf.subarray(start,start+size);png=method===8?zlib.inflateRawSync(bytes):method===0?bytes:null;}catch{continue;}
  if(!png||png.length<24||png.readUInt32BE(0)!==0x89504e47||png.readUInt32BE(16)>512||png.readUInt32BE(20)>4096)continue;
  const hash=crypto.createHash('sha256').update(png).digest('hex');
  if(!hashes.has(hash)){fs.writeFileSync(path.join(assets,'icons',hash+'.png'),png);hashes.add(hash);}
  const resource=match[1]+':'+match[2]+'/'+match[3];
  rows.set(resource,{key:resource,name:match[3].replace(/[_/]/g,' '),registry:resource,image:hash,groupName:match[1],texture:true});
 }
}
fs.writeFileSync(path.join(assets,'textures.json'),JSON.stringify([...rows.values()]));
const manifest=JSON.parse(fs.readFileSync(path.join(assets,'manifest.json'),'utf8'));
Object.assign(manifest,{textures:rows.size,uniqueTextureImages:hashes.size,textureSource:'Installed GTNH 2.9.2 client mods, item/block PNG textures. Textures are not equivalent to native inventory renders.'});
fs.writeFileSync(path.join(assets,'manifest.json'),JSON.stringify(manifest,null,2));console.log(JSON.stringify({textures:rows.size,images:hashes.size}));
