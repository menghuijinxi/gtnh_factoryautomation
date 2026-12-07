// Rebuild the verified Transcendent Metal inventory effect from original GT textures.
// This is a software reconstruction of the native extrusion/transform, NOT game frame capture.
const fs=require('node:fs'),path=require('node:path'),zlib=require('node:zlib'),crypto=require('node:crypto');
const root=path.resolve(__dirname,'..'),assets=path.join(root,'native-android/app/src/main/assets/catalog');
const report=JSON.parse(fs.readFileSync(path.join(root,'build/native-animation-research/native-animation-inspection.json'),'utf8'));
const hash=data=>crypto.createHash('sha256').update(data).digest('hex');
function readPng(file){
 const png=fs.readFileSync(file);if(png.readUInt32BE(0)!==0x89504e47)throw Error('Not PNG');let width,height,bits,type,palette=null,transparent=null,idat=[];
 for(let at=8;at<png.length;){const length=png.readUInt32BE(at),kind=png.toString('ascii',at+4,at+8),data=png.subarray(at+8,at+8+length);if(kind==='IHDR'){width=data.readUInt32BE(0);height=data.readUInt32BE(4);bits=data[8];type=data[9];if(data[12]!==0)throw Error('Interlaced source unsupported');}else if(kind==='PLTE')palette=data;else if(kind==='tRNS')transparent=data;else if(kind==='IDAT')idat.push(data);at+=length+12;}
 if(![0,2,3,4,6].includes(type)||![1,2,4,8].includes(bits))throw Error('Unsupported PNG layout');
 const channels={0:1,2:3,3:1,4:2,6:4}[type],stride=Math.ceil(width*channels*bits/8),bpp=Math.max(1,Math.ceil(channels*bits/8)),packed=zlib.inflateSync(Buffer.concat(idat)),rows=Buffer.alloc(stride*height);
 const paeth=(a,b,c)=>{const p=a+b-c,pa=Math.abs(p-a),pb=Math.abs(p-b),pc=Math.abs(p-c);return pa<=pb&&pa<=pc?a:pb<=pc?b:c;};
 for(let y=0;y<height;y++){let filter=packed[y*(stride+1)];for(let x=0;x<stride;x++){const a=x>=bpp?rows[y*stride+x-bpp]:0,b=y?rows[(y-1)*stride+x]:0,c=y&&x>=bpp?rows[(y-1)*stride+x-bpp]:0;let value=packed[y*(stride+1)+1+x];rows[y*stride+x]=(value+(filter===0?0:filter===1?a:filter===2?b:filter===3?Math.floor((a+b)/2):filter===4?paeth(a,b,c):NaN))&255;}}
 const rgba=new Uint8Array(width*height*4);
 for(let y=0;y<height;y++)for(let x=0;x<width;x++){const o=(y*width+x)*4,at=y*stride+x*channels;if(type===3||type===0){const value=bits===8?rows[y*stride+x]:(rows[y*stride+Math.floor(x*bits/8)]>>(8-bits-(x*bits)%8))&((1<<bits)-1);if(type===3){rgba[o]=palette[value*3];rgba[o+1]=palette[value*3+1];rgba[o+2]=palette[value*3+2];rgba[o+3]=transparent&&value<transparent.length?transparent[value]:255;}else{rgba[o]=rgba[o+1]=rgba[o+2]=Math.round(value*255/((1<<bits)-1));rgba[o+3]=255;}}else{rgba[o]=rows[at];rgba[o+1]=type===4?rows[at]:rows[at+1];rgba[o+2]=type===4?rows[at]:rows[at+2];rgba[o+3]=type===6?rows[at+3]:type===4?rows[at+1]:255;}}
 return {width,height,rgba};
}
function writePng(width,height,rgba){
 const chunks=[Buffer.from('89504e470d0a1a0a','hex')];const add=(kind,data)=>{const name=Buffer.from(kind),n=Buffer.alloc(4),crc=Buffer.alloc(4);n.writeUInt32BE(data.length);crc.writeUInt32BE(zlib.crc32(Buffer.concat([name,data])));chunks.push(n,name,data,crc);};
 const ihdr=Buffer.alloc(13);ihdr.writeUInt32BE(width,0);ihdr.writeUInt32BE(height,4);ihdr[8]=8;ihdr[9]=6;add('IHDR',ihdr);const raw=Buffer.alloc((width*4+1)*height);for(let y=0;y<height;y++)Buffer.from(rgba.buffer,rgba.byteOffset+y*width*4,width*4).copy(raw,y*(width*4+1)+1);add('IDAT',zlib.deflateSync(raw,{level:9}));add('IEND',Buffer.alloc(0));return Buffer.concat(chunks);
}
const FRAME=64,SS=2,RASTER=FRAME*SS,FRAMES=72,COLS=8,ROWS=9,CYCLE=5143,GUI_SPAN=24;
const axis=[.3,.5,.2],axisLength=Math.hypot(...axis);for(let i=0;i<3;i++)axis[i]/=axisLength;
const dot=(a,b)=>a[0]*b[0]+a[1]*b[1]+a[2]*b[2];
function rotate(v,theta){
 // OpenGL applies X180 first, then the native arbitrary-axis rotation.
 v=[v[0],-v[1],-v[2]];const c=Math.cos(theta),s=Math.sin(theta),d=dot(axis,v)*(1-c);
 return [v[0]*c+(axis[1]*v[2]-axis[2]*v[1])*s+axis[0]*d,v[1]*c+(axis[2]*v[0]-axis[0]*v[2])*s+axis[1]*d,v[2]*c+(axis[0]*v[1]-axis[1]*v[0])*s+axis[2]*d];
}
const normalize=v=>{const length=Math.hypot(...v);return v.map(n=>n/length);};
// Minecraft's two fixed-function light directions, in GUI coordinates.
const lights=[normalize([.2,1,-.7]),normalize([-.2,1,.7])];
function light(normal){return Math.min(1,.4+.6*Math.max(0,dot(normal,lights[0]))+.6*Math.max(0,dot(normal,lights[1])));}
function textureFor(item){
 const base=readPng(path.join(assets,'icons',item.image+'.png'));if(base.width!==16||base.height!==16)throw Error('Unexpected GT source resolution');const overlay=item.overlayImage?readPng(path.join(assets,'icons',item.overlayImage+'.png')):null;
 const out=new Uint8Array(base.rgba.length);for(let i=0;i<out.length;i+=4){const ba=base.rgba[i+3]/255,oa=overlay?overlay.rgba[i+3]/255:0,a=oa+ba*(1-oa);for(let c=0;c<3;c++){const b=base.rgba[i+c]*item.rgba[c]/255;out[i+c]=a?Math.round(((overlay?overlay.rgba[i+c]:0)*oa+b*ba*(1-oa))/a):0;}out[i+3]=Math.round(a*255);}return out;
}
function geometry(rgba){
 const faces=[],opaque=(x,y)=>x>=0&&x<16&&y>=0&&y<16&&rgba[(y*16+x)*4+3]>=26;
 // ItemRenderer.renderItemIn2D depth is 1/16 model units; INVENTORY scales XY by16,
 // Z by32. Hence GUI depth is 2 pixels, and applyEffect adds +0.03125 before scaling.
 const front=.03125,back=front-2;
 for(let y=0;y<16;y++)for(let x=0;x<16;x++){if(!opaque(x,y))continue;const color=Array.from(rgba.subarray((y*16+x)*4,(y*16+x)*4+4)),l=x-8,r=l+1,t=8-y,b=t-1;
  const face=(vertices,normal)=>faces.push({vertices,normal,color});
  face([[l,b,front],[r,b,front],[r,t,front],[l,t,front]],[0,0,1]);face([[l,t,back],[r,t,back],[r,b,back],[l,b,back]],[0,0,-1]);
  if(!opaque(x-1,y))face([[l,t,front],[l,t,back],[l,b,back],[l,b,front]],[-1,0,0]);
  if(!opaque(x+1,y))face([[r,b,front],[r,b,back],[r,t,back],[r,t,front]],[1,0,0]);
  if(!opaque(x,y-1))face([[l,t,back],[l,t,front],[r,t,front],[r,t,back]],[0,1,0]);
  if(!opaque(x,y+1))face([[l,b,front],[l,b,back],[r,b,back],[r,b,front]],[0,-1,0]);
 }
 return faces;
}
function render(faces,theta){
 const rgba=new Uint8Array(RASTER*RASTER*4),depth=new Float64Array(RASTER*RASTER);depth.fill(-Infinity);const scale=RASTER/GUI_SPAN;
 function triangle(a,b,c,color){const denominator=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1]);if(Math.abs(denominator)<1e-8)return;const left=Math.max(0,Math.floor(Math.min(a[0],b[0],c[0]))),right=Math.min(RASTER-1,Math.ceil(Math.max(a[0],b[0],c[0]))),top=Math.max(0,Math.floor(Math.min(a[1],b[1],c[1]))),bottom=Math.min(RASTER-1,Math.ceil(Math.max(a[1],b[1],c[1])));
  for(let y=top;y<=bottom;y++)for(let x=left;x<=right;x++){const px=x+.5,py=y+.5,wa=((b[1]-c[1])*(px-c[0])+(c[0]-b[0])*(py-c[1]))/denominator,wb=((c[1]-a[1])*(px-c[0])+(a[0]-c[0])*(py-c[1]))/denominator,wc=1-wa-wb;if(wa<-.00001||wb<-.00001||wc<-.00001)continue;const z=wa*a[2]+wb*b[2]+wc*c[2],at=y*RASTER+x;if(z<depth[at]-1e-7)continue;depth[at]=z;rgba.set(color,at*4);}
 }
 for(const face of faces){const normal=rotate(face.normal,theta);if(normal[2]<=0)continue;const brightness=light(normal),color=face.color.map((v,i)=>i<3?Math.round(v*brightness):v),points=face.vertices.map(v=>{const p=rotate(v,theta);return [RASTER/2+p[0]*scale,RASTER/2+p[1]*scale,p[2]];});triangle(points[0],points[1],points[2],color);triangle(points[0],points[2],points[3],color);}
 const out=new Uint8Array(FRAME*FRAME*4);for(let y=0;y<FRAME;y++)for(let x=0;x<FRAME;x++){let alpha=0,r=0,g=0,b=0;for(let sy=0;sy<SS;sy++)for(let sx=0;sx<SS;sx++){const at=((y*SS+sy)*RASTER+x*SS+sx)*4,a=rgba[at+3];alpha+=a;r+=rgba[at]*a;g+=rgba[at+1]*a;b+=rgba[at+2]*a;}const dst=(y*FRAME+x)*4;out[dst]=alpha?Math.round(r/alpha):0;out[dst+1]=alpha?Math.round(g/alpha):0;out[dst+2]=alpha?Math.round(b/alpha):0;out[dst+3]=Math.round(alpha/(SS*SS));}return out;
}
const provenance={generator:'scripts/render-transcendent-icons.cjs',source:'Installed GTNH 2.9.2 / GregTech 5.09.54.277 original material textures and decompiled TranscendentMetalRenderer inventory transform',method:'Software orthographic pixel-solid extrusion with a triangle z-buffer, native rotation axis/speed, original #323232 modulation and unmodulated texture overlays',limitations:'Reconstructed from native texture/transform, not captured Minecraft frames. Two-light GUI shading is approximated in software; 24px viewport padding prevents rotation clipping. The original metal remains dark gray.',native:{axis:[.3,.5,.2],degreesPerTick:3.5,ticksPerSecond:20,baseRotationX:180,modelDepth:.0625,inventoryScale:[16,16,32],nativeCycleMs:360/(3.5*20)*1000},frames:FRAMES,frameSize:FRAME,items:[]};
const generated=new Map(),records=[];let done=0;
for(const item of report.items){
 if(item.renderer!=='gregtech.common.render.items.TranscendentMetalRenderer'||item.materialId!==581||!/^gregtech:gt\.metaitem\.0[123]$/.test(item.registry)||hash(item.registry+':'+item.meta+':null')!==item.key)throw Error('Unverified animated item identity');
 const texture=textureFor(item),signature=hash(texture),existing=generated.get(signature);let metadata=existing;
 if(!metadata){const faces=geometry(texture),atlas=new Uint8Array(FRAME*COLS*FRAME*ROWS*4),frameHashes=[];for(let frame=0;frame<FRAMES;frame++){const image=render(faces,frame*2*Math.PI/FRAMES);frameHashes.push(hash(image));const ox=(frame%COLS)*FRAME,oy=Math.floor(frame/COLS)*FRAME;for(let y=0;y<FRAME;y++)atlas.set(image.subarray(y*FRAME*4,(y+1)*FRAME*4),((oy+y)*FRAME*COLS+ox)*4);}if(new Set(frameHashes).size<FRAMES*.8)throw Error('Animation did not produce enough distinct frames');const png=writePng(FRAME*COLS,FRAME*ROWS,atlas),image=hash(png);fs.writeFileSync(path.join(assets,'icons',image+'.png'),png);metadata={image,width:FRAME*COLS,height:FRAME*ROWS,frameWidth:FRAME,frameHeight:FRAME,columns:COLS,frames:Array.from({length:FRAMES},(_,index)=>({index,timeMs:Math.round((index+1)*CYCLE/FRAMES)-Math.round(index*CYCLE/FRAMES)})),interpolate:false,source:'GTNH TranscendentMetalRenderer reconstruction',nativeRenderer:item.renderer,generatedBy:provenance.generator,reconstruction:true};generated.set(signature,metadata);}
 records.push([item.key,{...metadata,registry:item.registry,meta:item.meta}]);provenance.items.push({key:item.key,registry:item.registry,meta:item.meta,name:item.name,prefix:item.prefix,sourceTexture:item.textureResource,sourceImage:item.image,sourceOverlay:item.overlayResource,rgba:item.rgba,atlas:metadata.image});console.log('Rendered '+(++done)+'/'+report.items.length+' '+item.prefix);
}
// Read immediately before merging to preserve concurrent work in the texture metadata lanes.
const jsonFile=path.join(assets,'animations.json'),animations=JSON.parse(fs.readFileSync(jsonFile,'utf8'));animations.byPresentation??={};for(const [key,value]of records)animations.byPresentation[key]=value;fs.writeFileSync(jsonFile,JSON.stringify(animations));
fs.writeFileSync(path.join(root,'build/native-animation-research/transcendent-atlas-provenance.json'),JSON.stringify(provenance,null,2));
console.log(JSON.stringify({presentations:records.length,uniqueAtlases:generated.size,cycleMs:CYCLE,atlasPixels:FRAME*FRAME*FRAMES}));
