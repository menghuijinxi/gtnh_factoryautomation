// Run with Node.js: exercise the exact shipped worker in native and SJCL fallback modes.
const fs = require('node:fs');
const vm = require('node:vm');
const crypto = require('node:crypto');
const assert = require('node:assert/strict');
const path = require('node:path');
const root = path.join(__dirname,'../port-probe/src/main/resources/webaccount');
const worldSalt = Buffer.alloc(32,7).toString('base64');
const salt = Buffer.alloc(32,9).toString('base64');
const first = 'n=player,r=' + Buffer.alloc(32,3).toString('base64');
const serverFirst = first.split(',')[1] + Buffer.alloc(32,5).toString('base64') + ',s=' + salt + ',i=600000';
const password = '测试 password 123';
const credential = crypto.pbkdf2Sync(password.normalize('NFKC'),Buffer.from(worldSalt,'base64'),100000,32,'sha256').toString('base64');
const salted = crypto.pbkdf2Sync(credential,Buffer.from(salt,'base64'),600000,32,'sha256');
const hmac = (key,text) => crypto.createHmac('sha256',key).update(text).digest();
const clientKey = hmac(salted,'Client Key');
const storedKey = crypto.createHash('sha256').update(clientKey).digest();
const auth = first + ',' + serverFirst + ',c=biws,' + serverFirst.split(',')[0];
const signature = hmac(storedKey,auth);
const expected = {proof:Buffer.from(clientKey.map((value,index) => value ^ signature[index])).toString('base64'),serverProof:hmac(hmac(salted,'Server Key'),auth).toString('base64')};
async function run(native) {
  return new Promise((resolve,reject) => {
    const context = vm.createContext({TextEncoder,Uint8Array,btoa,atob,console,crypto:native ? crypto.webcrypto : {},setTimeout});
    context.self = {postMessage:resolve};
    context.importScripts = () => vm.runInContext(fs.readFileSync(path.join(root,'sjcl.js'),'utf8'),context);
    vm.runInContext(fs.readFileSync(path.join(root,'crypto-worker.js'),'utf8'),context);
    context.self.onmessage({data:{password,challenge:{protocol:'world-scram-sha256-v1',first,serverFirst,worldSalt,worldIterations:100000}}}).catch(reject);
  });
}
(async () => {
  for (const native of [true,false]) {
    const result = await run(native);
    assert.equal(result.proof,expected.proof);
    assert.equal(result.serverProof,expected.serverProof);
    console.log((native ? 'WebCrypto' : 'SJCL fallback') + ': UTF-8 password and both SCRAM proofs match Node.js independent computation');
  }
})().catch(error => {console.error(error);process.exitCode = 1;});
