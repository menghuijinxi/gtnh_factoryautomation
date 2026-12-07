import json,hashlib,sys
from pathlib import Path
from PIL import Image,ImageChops
ROOT=Path(__file__).resolve().parent.parent
ASSETS=ROOT/'native-android/app/src/main/assets/catalog'
SOURCES=[ROOT/'build/native-singularity-export',ROOT/'build/native-animation-audit']
if '--singularities-only' in sys.argv:SOURCES=SOURCES[:1]
index=json.loads((ASSETS/'rendered-index.json').read_text(encoding='utf-8'))
base=json.loads((ASSETS/'animations.json').read_text(encoding='utf-8')).get('byPresentation',{})
public={r['key']:r for r in json.loads(Path('D:/MCFUWUQI/.tools/native-icon-export/catalog.json').read_text(encoding='utf-8'))}
results=[];new_images=0;updated=0
with (ASSETS/'rendered-icons.bin').open('ab') as blob:
 def include(source,image):
  global new_images
  data=(source/'icons'/(image+'.png')).read_bytes()
  if hashlib.sha256(data).hexdigest()!=image:raise ValueError('Image content identity mismatch')
  if image not in index['images']:
   offset=blob.tell();blob.write(data);index['images'][image]=[offset,len(data)];new_images+=1
  return source/'icons'/(image+'.png')
 for source in SOURCES:
  if not (source/'complete.txt').is_file():raise RuntimeError('Native capture is incomplete: '+str(source))
  source_results=[]
  if (source/'items.jsonl').exists():
   for line in (source/'items.jsonl').read_text(encoding='utf-8').splitlines():
    if not line.strip():continue
    row=json.loads(line);key=row['key']
    if key not in public:raise ValueError('Non-public identity in audit')
    image=Image.open(source/'icons'/(row['image']+'.png')).convert('RGBA')
    if image.getchannel('A').getbbox():include(source,row['image']);index['byPresentation'][key]=row['image']
  for line in (source/'animations.jsonl').read_text(encoding='utf-8').splitlines():
   if not line.strip():continue
   row=json.loads(line);key=row.pop('key')
   if key not in public:raise ValueError('Unknown animation identity')
   atlas=Image.open(source/'icons'/(row['image']+'.png')).convert('RGBA');fw,fh=row['frameWidth'],row['frameHeight'];columns=atlas.width//fw;seen=set();visible=False
   for frame in row['frames']:
    n=frame['index'];assert 0<=n<columns*(atlas.height//fh) and 1<=frame['timeMs']<=600000
    piece=atlas.crop((n%columns*fw,n//columns*fh,n%columns*fw+fw,n//columns*fh+fh));channels=piece.split();alpha=channels[3];visible|=bool(alpha.getbbox());canonical=Image.merge('RGBA',tuple(ImageChops.multiply(c,alpha) for c in channels[:3])+(alpha,));seen.add(hashlib.sha256(canonical.tobytes()).digest())
   passed=visible and len(seen)>1
   source_results.append({'key':key,'name':public[key]['name'],'differentVisibleFrames':len(seen),'passed':passed})
   if not passed:continue
   if key in base:continue # Preserve existing complete-cycle reconstructed metal animations.
   # This identified cold-start sample has an opaque black framebuffer backdrop.
   # Keep the source atlas intact, but never replay that initialization frame.
   if key=='56b9911b29e49756d7ef458b9937a0313d4209a2078f1124d42338e4340a351d' and row['image']=='5001a6cd685f76496d7d55e16536dec231ba03872136aeb324ef91d3a1537bea':
    row['frames']=row['frames'][1:]
    row['excludedCaptureFrames']=[{'index':0,'reason':'Cold-start framebuffer initialization: opaque black backdrop; replay measured source frames 1 through 63.'}]
   include(source,row['image'])
   if index['animations'].get(key)!=row:updated+=1
   index['animations'][key]=row
  results.append({'source':source.name,'checkedAnimations':len(source_results),'validAnimations':sum(r['passed'] for r in source_results),'entries':source_results})
# Sequential native atlases need one compact duration vector, rather than 64 repeated JSON objects.
# Keep original raw texture/metal metadata in animations.json unchanged.
import struct
before_bytes=len(json.dumps(index,separators=(',',':')).encode('utf-8'));compacted=0
with (ASSETS/'rendered-icons.bin').open('rb') as packed:
 for metadata in index['animations'].values():
  sequence=metadata.get('frames')
  if not sequence:continue
  indices=[f['index'] if isinstance(f,dict) else f for f in sequence]
  if indices!=list(range(len(sequence))):continue
  offset,length=index['images'][metadata['image']];packed.seek(offset+16);width,height=struct.unpack('>II',packed.read(8));fw,fh=metadata['frameWidth'],metadata['frameHeight']
  if width%fw or height%fh or width//fw*(height//fh)!=len(sequence):continue
  durations=[f.get('timeMs',metadata.get('frametimeMs',50)) if isinstance(f,dict) else metadata.get('frametimeMs',50) for f in sequence]
  del metadata['frames']
  if len(set(durations))==1:metadata['frametimeMs']=durations[0]
  else:metadata['durationsMs']=durations
  compacted+=1
index['source']='Exact public identities; native render audit including multipass, halo, NEI and fluid mappings'

(ASSETS/'rendered-index.json').write_text(json.dumps(index,separators=(',',':')),encoding='utf-8')
manifest=json.loads((ASSETS/'manifest.json').read_text(encoding='utf-8'));manifest.update(renderedItems=len(index['byPresentation']),renderedAnimations=len(index['animations']),renderedPngs=len(index['images']),renderedBytes=(ASSETS/'rendered-icons.bin').stat().st_size);(ASSETS/'manifest.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
report={'renderedItems':len(index['byPresentation']),'renderedAnimations':len(index['animations']),'addedOrUpdatedMappings':updated,'newPngs':new_images,'compactedSequentialAtlases':compacted,'metadataBytesSaved':before_bytes-len(json.dumps(index,separators=(',',':')).encode('utf-8')),'sources':results};out=ROOT/'build/android-native/animation-merge-1.4.1.json';out.write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8');print(json.dumps({k:v for k,v in report.items() if k!='sources'}))
