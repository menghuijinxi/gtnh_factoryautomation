#!/usr/bin/env node
'use strict';
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto');
const {decodePng}=require('./pack-native-animations.cjs');
const root=path.resolve(__dirname,'..'),source=path.join(root,'build/native-catalog-export');
const assets=path.join(root,'native-android/app/src/main/assets/catalog');
const complete=fs.existsSync(path.join(source,'complete.txt'));if(!complete&&!process.argv.includes('--allow-partial-animation'))throw Error('Native catalog export has not completed.');
function records(file){const result=[];for(const line of fs.readFileSync(file,'utf8').split('\n').filter(Boolean)){try{result.push(JSON.parse(line));}catch(error){const start=line.lastIndexOf('{\"key\":');if(start>0){try{result.push(JSON.parse(line.slice(start)));continue;}catch{}}throw Error('Truncated export record; retain source and resume capture: '+path.basename(file));}}return result;}
const hash=bytes=>crypto.createHash('sha256').update(bytes).digest('hex');
const manifest={schema:1,source:'GTNH 2.9.2 installed client native item renderer; exact public registry/meta/NBT identities',byPresentation:{},images:{},animations:{}};
let empty=0;const validated=new Map();if(fs.existsSync(path.join(assets,'rendered-index.json'))){const previous=JSON.parse(fs.readFileSync(path.join(assets,'rendered-index.json'),'utf8'));for(const image of Object.keys(previous.images||{}))validated.set(image,true);}
function validate(image){if(validated.has(image))return validated.get(image);const bytes=fs.readFileSync(path.join(source,'icons',image+'.png'));if(hash(bytes)!==image)throw Error('Invalid PNG content identity');const decoded=decodePng(bytes);let visible=false;for(let i=6;i<decoded.pixels.length;i+=8)if(decoded.pixels.readUInt16BE(i)>0){visible=true;break;}validated.set(image,visible);return visible;}
const candidateKeys=new Set();
for(const item of records(path.join(source,'items.jsonl'))){if(!/^[a-f0-9]{64}$/.test(item.key)||!/^[a-f0-9]{64}$/.test(item.image))throw Error('Invalid rendered identity');
 // Independently verify the exact public stack identity; named guesses are never accepted.
 if(hash(Buffer.from(item.registry+':'+item.meta+':null'))!==item.key)continue;candidateKeys.add(item.key);
 if(validate(item.image))manifest.byPresentation[item.key]=item.image;else empty++;
}
const originalAnimations=JSON.parse(fs.readFileSync(path.join(assets,'animations.json'),'utf8')).byPresentation||{};
for(const item of records(path.join(source,'animations.jsonl'))){if(originalAnimations[item.key]||!manifest.byPresentation[item.key]||!validate(item.image))continue;
 const {key,...metadata}=item;manifest.animations[key]=metadata;
}
const used=new Set([...Object.values(manifest.byPresentation),...Object.values(manifest.animations).map(x=>x.image)]);
const destination=path.join(assets,'rendered-icons.bin'),file=fs.openSync(destination,'w');let position=0;
for(const image of [...used].sort()){const bytes=fs.readFileSync(path.join(source,'icons',image+'.png'));if(hash(bytes)!==image)throw Error('Packed source changed after validation');manifest.images[image]=[position,bytes.length];fs.writeSync(file,bytes);position+=bytes.length;}
fs.closeSync(file);fs.writeFileSync(path.join(assets,'rendered-index.json'),JSON.stringify(manifest));
const report={animationCaptureComplete:complete,scannedIdentities:candidateKeys.size,unavailableItems:candidateKeys.size-Object.keys(manifest.byPresentation).length,items:Object.keys(manifest.byPresentation).length,animations:Object.keys(manifest.animations).length,pngs:used.size,bytes:position,rejectedEmptyCaptureRecords:empty,identity:'sha256(registry + ":" + metadata + ":null")',animationMethod:'64 actual renderer frames with measured presentation durations, repeated as a sampled loop; no claim of a complete native animation cycle',source:'Isolated local 2.9.2 client with a disposable offline world; no daily world or online account used'};
const catalogManifestPath=path.join(assets,'manifest.json');const catalogManifest=JSON.parse(fs.readFileSync(catalogManifestPath,'utf8'));Object.assign(catalogManifest,{renderedItems:report.items,renderedAnimations:report.animations,renderedPngs:report.pngs,renderedBytes:report.bytes});fs.writeFileSync(catalogManifestPath,JSON.stringify(catalogManifest,null,2));fs.writeFileSync(path.join(root,'build/android-native/rendered-icon-report.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report));
