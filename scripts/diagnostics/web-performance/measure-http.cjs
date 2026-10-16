'use strict';
// Read public assets only. No cookies, credentials, game connections or world access.
const fs=require('node:fs'), path=require('node:path'), zlib=require('node:zlib'), crypto=require('node:crypto');
const {promisify}=require('node:util'), {execFile}=require('node:child_process');
const exec=promisify(execFile);
const origin=new URL(process.argv[2] || 'https://vat-n68.mutong1.com:21134/');
const insecure=process.argv.includes('--insecure');
const output=path.resolve('build/diagnostics/web-performance');
fs.mkdirSync(output,{recursive:true});
const paths=['/api/v1/status','/','/webaccount/style.css','/webaccount/app.js','/webaccount/d3.js','/webaccount/dagre.js','/webaccount/login-network.png'];
const timing='{"status":%{http_code},"dns":%{time_namelookup},"tcp":%{time_connect},"tls":%{time_appconnect},"firstByte":%{time_starttransfer},"total":%{time_total},"bytes":%{size_download},"newConnections":%{num_connects}}\n';
const common=['--silent','--show-error','--connect-timeout','5','--max-time','20',...(insecure?['--insecure']:[])];
async function measure(resource,index) {
  const body=path.join(output,'http-'+index+'.body'),header=path.join(output,'http-'+index+'.headers');
  const {stdout}=await exec('curl.exe',[...common,'--compressed','--dump-header',header,'--output',body,'--write-out',timing,new URL(resource,origin).href]);
  const headers=fs.readFileSync(header,'utf8');
  const value=name=>headers.match(new RegExp('^'+name+':\\s*(.*)$','im'))?.[1].trim() || null;
  const local=resource==='/'?'port-probe/src/main/resources/webaccount/index.html':resource.startsWith('/webaccount/')?path.join('port-probe/src/main/resources',resource.slice(1)):null;
  const hash=value=>crypto.createHash('sha256').update(value).digest('hex');
  return {path:resource,...JSON.parse(stdout),connection:value('connection'),cacheControl:value('cache-control'),encoding:value('content-encoding'),etag:value('etag'),modified:value('last-modified'),matchesWorkspace:local?hash(fs.readFileSync(body))===hash(fs.readFileSync(local)):null};
}
(async()=>{
  const results=[];
  for(let i=0;i<paths.length;i++)results.push(await measure(paths[i],i));
  // Reuse the same curl process and URL three times, so an available connection can be reused.
  const args=[...common,'--write-out',timing];
  for(let i=0;i<3;i++)args.push('--output','NUL',new URL('/api/v1/status',origin).href);
  const {stdout}=await exec('curl.exe',args);
  const connections=stdout.trim().split('\n').map(line=>JSON.parse(line));
  const assets=fs.readdirSync('port-probe/src/main/resources/webaccount').filter(name=>/\.(js|css|html|png)$/.test(name)).map(name=>{
    const body=fs.readFileSync(path.join('port-probe/src/main/resources/webaccount',name));
    return {name,bytes:body.length,gzipBytes:zlib.gzipSync(body).length};
  }).sort((a,b)=>b.bytes-a.bytes);
  const result={measuredAt:new Date().toISOString(),origin:origin.origin,certificateVerification:!insecure,scope:'public status and static assets only',requests:results,repeatedStatusSameProcess:connections,localAssets:assets};
  fs.writeFileSync(path.join(output,'http.json'),JSON.stringify(result,null,2)+'\n');
  console.log(JSON.stringify(result,null,2));
})().catch(error=>{console.error(error.message);process.exitCode=1;});
