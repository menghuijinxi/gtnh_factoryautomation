const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib');
const root=path.resolve(__dirname,'..');
const build=path.join(root,'build'),source=fs.readFileSync(path.join(build,'resources.apk'));
const output=fs.openSync(path.join(build,'unsigned.apk'),'w');let position=0;const directory=[];
function write(bytes){fs.writeSync(output,bytes);position+=bytes.length;}
function entry(name,bytes,compress=true){
 const nameBytes=Buffer.from(name),packed=compress?zlib.deflateRawSync(bytes,{level:6}):bytes,method=compress?8:0,crc=zlib.crc32(bytes),offset=position;
 const local=Buffer.alloc(30);local.writeUInt32LE(0x04034b50);local.writeUInt16LE(20,4);local.writeUInt16LE(0x800,6);local.writeUInt16LE(method,8);local.writeUInt32LE(crc,14);local.writeUInt32LE(packed.length,18);local.writeUInt32LE(bytes.length,22);local.writeUInt16LE(nameBytes.length,26);write(local);write(nameBytes);write(packed);
 const central=Buffer.alloc(46);central.writeUInt32LE(0x02014b50);central.writeUInt16LE(20,4);central.writeUInt16LE(20,6);central.writeUInt16LE(0x800,8);central.writeUInt16LE(method,10);central.writeUInt32LE(crc,16);central.writeUInt32LE(packed.length,20);central.writeUInt32LE(bytes.length,24);central.writeUInt16LE(nameBytes.length,28);central.writeUInt32LE(offset,42);directory.push(Buffer.concat([central,nameBytes]));
}
let end=-1;for(let i=source.length-22;i>=0;i--)if(source.readUInt32LE(i)===0x06054b50){end=i;break;}if(end<0)throw Error('No resources ZIP directory');
let at=source.readUInt32LE(end+16);const count=source.readUInt16LE(end+10);
for(let i=0;i<count;i++){const method=source.readUInt16LE(at+10),size=source.readUInt32LE(at+20),n=source.readUInt16LE(at+28),ex=source.readUInt16LE(at+30),co=source.readUInt16LE(at+32),offset=source.readUInt32LE(at+42),name=source.subarray(at+46,at+46+n).toString();at+=46+n+ex+co;const start=offset+30+source.readUInt16LE(offset+26)+source.readUInt16LE(offset+28),packed=source.subarray(start,start+size),bytes=method===8?zlib.inflateRawSync(packed):packed;entry(name,bytes,name!=='resources.arsc');}
for(const dex of fs.readdirSync(path.join(build,'dex')).filter(n=>n.endsWith('.dex')))entry(dex,fs.readFileSync(path.join(build,'dex',dex)));
const assets=path.join(root,'app/src/main/assets');
function walk(dir){for(const file of fs.readdirSync(dir,{withFileTypes:true})){const full=path.join(dir,file.name);if(file.isDirectory())walk(full);else entry('assets/'+path.relative(assets,full).replace(/\\/g,'/'),fs.readFileSync(full),!file.name.endsWith('.png')&&!file.name.endsWith('.bin'));}}
walk(assets);if(directory.length>=65535)throw Error('ZIP64 is required');const start=position;for(const record of directory)write(record);const footer=Buffer.alloc(22);footer.writeUInt32LE(0x06054b50);footer.writeUInt16LE(directory.length,8);footer.writeUInt16LE(directory.length,10);footer.writeUInt32LE(position-start,12);footer.writeUInt32LE(start,16);write(footer);fs.closeSync(output);console.log(JSON.stringify({entries:directory.length,bytes:position}));
