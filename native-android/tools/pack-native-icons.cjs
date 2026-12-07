const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib'),crypto=require('node:crypto');
const root='D:/MCFUWUQI/gtnh_factoryautomation/native-android';
const out=path.join(root,'app/src/main/assets/catalog');
fs.mkdirSync(path.join(out,'icons'),{recursive:true});
const tar=zlib.gunzipSync(fs.readFileSync('D:/MCFUWUQI/.tools/native-icon-export/presentations.tar.gz'));
const images=new Map();let index='';
for(let at=0;at+512<=tar.length;) {
 const name=tar.subarray(at,at+100).toString().replace(/\0.*$/s,'');if(!name)break;
 const size=parseInt(tar.subarray(at+124,at+136).toString().replace(/\0.*$/s,'').trim(),8)||0;
 const data=tar.subarray(at+512,at+512+size);
 if(/(^|\/)index.jsonl$/.test(name))index=data.toString('utf8');
 const match=/(?:^|\/)images\/([a-f0-9]{64})\.png$/.exec(name);
 if(match && crypto.createHash('sha256').update(data).digest('hex')===match[1]) images.set(match[1],data);
 at+=512+Math.ceil(size/512)*512;
}
const entries=new Map();let lines=0;
for(const line of index.split('\n')){if(!line.trim())continue;let row;try{row=JSON.parse(line);}catch{continue;}lines++;
 if(row.shared===true && /^[a-f0-9]{64}$/.test(row.key) && typeof row.name==='string')entries.set(row.key,{key:row.key,name:row.name,description:row.description||[],image:row.image||'',groupName:row.groupName||'',groupId:row.groupId||''});
}
const used=new Set();for(const row of entries.values())if(images.has(row.image))used.add(row.image);else row.image='';
for(const hash of used)fs.writeFileSync(path.join(out,'icons',hash+'.png'),images.get(hash));
const rows=[...entries.values()].sort((a,b)=>a.name.localeCompare(b.name,'zh-CN'));
fs.writeFileSync(path.join(out,'catalog.json'),JSON.stringify(rows));
const manifest={schema:1,createdAt:new Date().toISOString(),source:'Server public item presentations snapshot',items:rows.length,icons:used.size,bytes:[...used].reduce((n,h)=>n+images.get(h).length,0),privacy:'Only shared item names/descriptions and validated PNGs. No player identity, NBT, account, inventory or credentials.'};
fs.writeFileSync(path.join(out,'manifest.json'),JSON.stringify(manifest,null,2));console.log(JSON.stringify({...manifest,journalRecords:lines}));
