"""Disposable loopback UI fixtures. Serves the production assets with explicit example data; never shipped in a mod."""
import argparse
import hashlib
import json
import mimetypes
import os
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse, parse_qs

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'port-probe/src/main/resources/webaccount'
MODS = Path(os.environ.get('GTNH_PREVIEW_MODS', 'D:/Game/PrismLauncher/instances/modTest/.minecraft/mods'))
pngs = {}

def item(name, texture, count, meta=0):
    key = hashlib.sha256(name.encode()).hexdigest()
    jar = next(MODS.glob('appliedenergistics2-*.jar'))
    with zipfile.ZipFile(jar) as archive:
        try:
            pngs[key] = archive.read('assets/appliedenergistics2/textures/items/' + texture + '.png')
        except KeyError:
            pngs[key] = archive.read('assets/appliedenergistics2/textures/items/ItemMaterial.CertusQuartzCrystal.png')
    return dict(key=key, name=name, registry='appliedenergistics2:material', meta=meta, count=str(count), mod='appliedenergistics2',
                icon='/api/v1/icons/' + key, craftable=True, tagged=False, variant='', search=name)

ITEMS = [item(*row) for row in [
    ('赛特斯石英水晶', 'ItemMaterial.CertusQuartzCrystal', 12234, 0),
    ('逻辑处理器', 'ItemMaterial.LogicProcessor', 120000000, 22),
    ('工程处理器', 'ItemMaterial.EngProcessor', 1200000000000, 23),
    ('运算处理器', 'ItemMaterial.CalcProcessor', 12000000000000000, 24),
    ('ME 存储元件 1K', 'ItemMaterial.Cell1kPart', 128, 35),
    ('ME 存储元件 4K', 'ItemMaterial.Cell4kPart', 64, 36),
    ('ME 存储元件 16K', 'ItemMaterial.Cell16kPart', 32, 37),
    ('ME 存储元件 64K', 'ItemMaterial.Cell64kPart', 16, 38),
    ('福鲁伊克斯水晶', 'ItemMaterial.FluixCrystal', 65536, 7),
    ('空白样板', 'ItemMaterial.BlankPattern', 128, 52),
    ('硅', 'ItemMaterial.Silicon', 65536, 5),
    ('赛特斯石英粉', 'ItemMaterial.CertusQuartzDust', 16384, 2),
    ('下界石英粉', 'ItemMaterial.NetherQuartzDust', 8192, 3),
    ('ME 存储元件 256K', 'ItemMaterial.Cell256kPart', 8, 39),
    ('ME 存储元件 1M', 'ItemMaterial.Cell1024kPart', 4, 40),
    ('ME 存储元件 4M', 'ItemMaterial.Cell4096kPart', 2, 41),
    ('ME 存储单元 1K', 'ItemBasicStorageCell.1k', 32, 42),
    ('ME 存储单元 4K', 'ItemBasicStorageCell.4k', 16, 43),
]]
INTERFACES = [dict(id='interface-1', name='搅拌机 · 网页验证示例', location='16, 64, -8', priority=0, rows=1, rowSize=9,
                   slots=[dict(slot=i, **({'item': ITEMS[9], 'outputs': [ITEMS[i % 5]]} if i < 5 else {})) for i in range(9)])]
TASK = dict(id='task-1', cpu='cpu-1', craftingId='preview-game-craft-1', cpuName='CPU #1 · 游戏内订单示例', status='running', output=ITEMS[4], player='本地测试玩家', canControl=True,
            total='1000', remaining='600', created=0, materials=[dict(i, stored='128', active='16', pending='96', unfinished=True) for i in ITEMS[:5]])

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass
    def send(self, data, type='application/json'):
        if isinstance(data, (dict, list)):
            data = json.dumps(data, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header('Content-Type', type)
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)
    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        args = {key: value[0] for key, value in parse_qs(parsed.query).items()}
        if path == '/api/v1/auth/me':
            return self.send(dict(authenticated=not self.server.login, name='本地预览 · 示例数据', username='preview', csrf='fixture'))
        if path == '/api/v1/devices':
            return self.send(dict(devices=[dict(id='network-1', type='factoryautomation:ae', name='ME 主网络 · 预览数据', location='16,64,-8', teamOnly=True, canCraft=True, canEdit=True),dict(id='demo-machine',type='example:machine',name='通用设备 · 预览数据',location='32,64,0')]))
        if path == '/api/v1/device-types':
            return self.send(dict(types=[dict(type='factoryautomation:ae',name='AE 网络'),dict(type='example:machine',name='第三方机器',views=[dict(id='state',name='机器状态')])]))
        if path == '/api/v1/devices/demo-machine/views/state':
            return self.send(dict(title='第三方设备字段与表格',fields=[dict(label='运行状态',value='正常 · 示例'),dict(label='能量',value='128,000 EU')],columns=[dict(key='name',title='物品'),dict(key='count',title='数量')],rows=[dict(name='铜锭',count=64)]))
        if path.startswith('/api/v1/icons/'):
            return self.send(pngs.get(path.rsplit('/', 1)[-1], next(iter(pngs.values()))), 'image/png')
        if path.endswith('/views/inventory') or path == '/api/v1/catalog/items':
            rows = ITEMS if not args.get('q') else [i for i in ITEMS if args['q'] in i['name'] or args['q'] in ('luojichuliqi', 'ljclq') and i == ITEMS[1]]
            if args.get('sort') == 'count': rows=sorted(rows,key=lambda i:int(i['count']),reverse=True)
            offset=int(args.get('offset',int(args.get('page',0))*int(args.get('limit',60))))
            return self.send(dict(items=rows[offset:offset+int(args.get('limit',60))], total=len(rows), types=len(ITEMS)))
        if path.endswith('/views/interfaces'):
            providers=[dict(INTERFACES[0],id='interface-'+str(i+1),name=name,location=str(16+i*4)+', 64, -8') for i,name in enumerate(['巨型化学反应釜 ['+str(i+1)+']' for i in range(20)])]
            return self.send(dict(interfaces=providers, total=len(providers)))
        if path.endswith('/views/tasks'):
            rows=list(self.server.preview_orders)+self.server.preview_tasks+[dict(TASK,id='completed-web-example',cpuName='网页订单 · 已完成示例',status='completed',canControl=False,remaining='0',materials=[])]
            if args.get('taskFilter') == 'active': rows=[r for r in rows if r['status'] not in ('completed','cancelled')]
            if args.get('q') and args['q'] not in ('luojichuliqi','ljclq'): rows=[r for r in rows if args['q'] in r['output']['name']]
            if args.get('materialFilter') == 'completed': rows=[dict(r,materials=[]) for r in rows]
            return self.send(dict(tasks=rows,total=len(rows),cpus=[]))
        if path.endswith('/views/pattern'):
            result=dict(normalInputs=9,normalOutputs=3,expandedInputs=32,expandedOutputs=8,expandedPages=2,blankPattern=ITEMS[9])
            if args.get('interface'):
                result.update(interface=args['interface'],slot=int(args.get('slot',0)),expectedKey=ITEMS[9]['key'],inputs=[dict(i,count='1') for i in ITEMS[:4]],outputs=[dict(ITEMS[4],count='4')],crafting=False,substitute=True,beSubstitute=True)
            return self.send(result)
        if path.endswith('/views/plan'):
            materials=[dict(i,required='16',stored='16',craft='48',missing=False,missingAmount='0') for i in ITEMS[:8]]
            if self.server.preview_missing:
                materials[0].update(required='64',stored='12',craft='0',missing=True,missingAmount='52')
                materials[1].update(required='120000000',stored='0',craft='0',missing=True,missingAmount='120000000')
            return self.send(dict(status='ready',output=self.server.preview_plans.get(args.get('id'),dict(ITEMS[1],count='64')),bytes='23552',simulation=self.server.preview_missing,
                materials=materials,missingKnown=True,missingTypes=2 if self.server.preview_missing else 0,materialTypes=len(materials),truncated=False,missingTruncated=False,
                cpus=[dict(id='cpu-1',name='CPU #1 · 本地模拟',bytes='67108864',coprocessors=4,busy=False,playerAllowed=True),
                      dict(id='cpu-busy',name='忙碌 CPU',bytes='67108864',coprocessors=4,busy=True,playerAllowed=True),
                      dict(id='cpu-machine',name='仅机器 CPU',bytes='67108864',coprocessors=4,busy=False,playerAllowed=False)]))
        if path.endswith('/views/chain'):
            center=args.get('key',ITEMS[1]['key'])
            edges=[(ITEMS[0]['key'],ITEMS[1]['key'],'48'),(ITEMS[10]['key'],ITEMS[1]['key'],'16'),(ITEMS[1]['key'],ITEMS[4]['key'],'64'),(ITEMS[4]['key'],ITEMS[5]['key'],'16')]
            return self.send(dict(nodes=[dict(i,matches=not args.get('q') or args['q'] in i['name']) for i in ITEMS],edges=[{'from':a,'to':b,'amount':amount,'pattern':ITEMS[9]['key']} for a,b,amount in edges],center=center,mode=args.get('mode','actual'),complete=True,notice='本地页面验证数据，不连接实际游戏网络。'))
        if path == '/api/v1/catalog/recipes':
            return self.send(dict(recipes=[dict(kind='crafting',width=3,machine='工作台 · 示例配方',inputs=[dict(choices=[dict(i,count='1')]) for i in ITEMS[:9]],outputs=[dict(ITEMS[4],count='1')]),dict(kind='machine',machine='电路组装机 · 示例配方',inputs=[dict(choices=[dict(i,count='2')]) for i in ITEMS[:9]],outputs=[dict(ITEMS[4],count='1')],eut='120',durationTicks=200,fluidInputs=[dict(name='焊锡',amount='144')],fluidOutputs=[])],total=1,indexing=False))
        name='index.html' if path == '/' else path.removeprefix('/webaccount/')
        if name not in {'index.html','style.css','app.js','login.js','crypto-worker.js','sjcl.js','login-network.png','morphdom.js','d3.js','dagre.js','numbers.js','chain-graph.js','presentations.js','transfers.js','transfers.css','catalog-groups.js','catalog-groups.css','inventory.js','pagination.js','recipe-planner-core.js','recipe-planner.js','recipe-planner.css','pinyin.tsv'}:
            self.send_error(404);return
        self.send((ASSETS/name).read_bytes(), mimetypes.guess_type(name)[0] or 'application/octet-stream')
    def do_POST(self):
        parameters=json.loads(self.rfile.read(int(self.headers.get('Content-Length',0))) or b'{}')
        # UI simulation only. There is no game connection, account write or real order in this fixture.
        if self.path == '/api/v1/catalog/presentations':
            return self.send(dict(items=[]))
        if self.path.endswith('/actions/cancel') or self.path.endswith('/actions/pause'):
            row=next((r for r in self.server.preview_tasks if r['id']==parameters.get('id')),None)
            if not row or not row['canControl'] or row['craftingId']!=parameters.get('craftingId'):
                self.send_response(409)
                self.send_header('Content-Type','application/json')
                self.end_headers()
                self.wfile.write(b'{"error":"task_changed"}')
                return
            if self.path.endswith('/actions/cancel'):
                row.update(status='cancelled',canControl=False,remaining='0',materials=[])
            else:
                row['status']='running' if row['status']=='paused' else 'paused'
            return self.send(dict(row,preview=True))
        if self.path.endswith('/actions/plan'):
            plan_id='preview-plan-'+str(len(self.server.preview_plans)+1)
            output=next((i for i in ITEMS if i['key']==parameters.get('key')),ITEMS[1])
            self.server.preview_plans[plan_id]=dict(output,count=str(parameters.get('amount',64)))
            return self.send(dict(id=plan_id))
        if self.path.endswith('/actions/submit'):
            output=self.server.preview_plans.get(parameters.get('plan'),dict(ITEMS[1],count='64'))
            order=dict(TASK,id='preview-task-'+str(len(self.server.preview_orders)+1),output=output,status='pending',cpuName='CPU #1 · 本地模拟下单',canControl=False,total=output['count'],remaining=output['count'])
            self.server.preview_orders.insert(0,order)
            return self.send(dict(id=order['id'],preview=True))
        self.send(dict(error='preview_read_only'))

if __name__ == '__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--login',action='store_true');parser.add_argument('--port',type=int,default=0)
    parser.add_argument('--rendered-icons',action='store_true',help='Preview headless PNGs generated by the real baseline resource test')
    parser.add_argument('--missing-materials',action='store_true',help='Preview a simulated craft with partial and entirely missing ingredients')
    args=parser.parse_args()
    if args.rendered_icons:
        icons=[]
        for name,filename,count,registry,meta in [
            ('12xLuV超导导线','wire-12x-luv.png',0,'gregtech:gt.blockmachines',0),
            ('12x硅岩导线','wire-12x-naquadah.png',54,'gregtech:gt.blockmachines',1),
            ('2x铜绝缘线缆','cable-2x-copper.png',128,'gregtech:gt.blockmachines',2),
            ('1阶火箭引擎','compat-icon-0.png',16,'GalacticraftCore:item.engine',0),
            ('16k-ME流体存储元件','compat-icon-1.png',7,'ae2fc:fluid_storage16',0),
            ('LuV机械方块','compat-icon-2.png',59,'gregtech:gt.blockcasings',6),
            ('流体纹理示例','compat-icon-4.png',120000000,'example:fluid',0),
        ]:
            key=hashlib.sha256(name.encode()).hexdigest()
            pngs[key]=(ROOT/'build/verification'/filename).read_bytes()
            icons.append(dict(key=key,name=name,registry=registry,meta=meta,count=str(count),mod=registry.split(':')[0],
                              icon='/api/v1/icons/'+key,craftable=True,tagged=False,variant='',search=name))
        ITEMS[:0]=icons
    server=ThreadingHTTPServer(('127.0.0.1',args.port),Handler);server.login=args.login;server.preview_plans={};server.preview_orders=[]
    server.preview_missing=args.missing_materials
    server.preview_tasks=[dict(TASK),dict(TASK,id='task-2',craftingId='preview-game-craft-2',cpuName='CPU #2 · 游戏内订单示例',output=ITEMS[1],status='paused')]
    print('WEB_UI_PREVIEW=http://127.0.0.1:'+str(server.server_port)+'/',flush=True)
    server.serve_forever()
