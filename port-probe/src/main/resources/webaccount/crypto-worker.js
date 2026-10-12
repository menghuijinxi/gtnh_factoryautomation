"use strict";
// SJCL is bundled locally for browsers that disable SubtleCrypto with an untrusted TLS certificate.
importScripts("/webaccount/sjcl.js");
const encoder = new TextEncoder();
const encode = bytes => btoa(String.fromCharCode(...new Uint8Array(bytes)));
const decode = value => Uint8Array.from(atob(value), c => c.charCodeAt(0));
const bits = bytes => sjcl.codec.base64.toBits(encode(bytes));
const bytes = value => decode(sjcl.codec.base64.fromBits(value));
const subtle = typeof crypto !== "undefined" ? crypto.subtle : undefined;
async function pbkdf(password, salt, iterations) {
  if (subtle) {
    const key = await subtle.importKey("raw",encoder.encode(password),"PBKDF2",false,["deriveBits"]);
    return new Uint8Array(await subtle.deriveBits({name:"PBKDF2",salt:decode(salt),iterations,hash:"SHA-256"},key,256));
  }
  return bytes(sjcl.misc.pbkdf2(password,sjcl.codec.base64.toBits(salt),iterations,256));
}
async function hmac(key, text) {
  if (subtle) {
    const imported = await subtle.importKey("raw",key,{name:"HMAC",hash:"SHA-256"},false,["sign"]);
    return new Uint8Array(await subtle.sign("HMAC",imported,encoder.encode(text)));
  }
  return bytes(new sjcl.misc.hmac(bits(key),sjcl.hash.sha256).encrypt(text));
}
async function hash(key) {
  return subtle ? new Uint8Array(await subtle.digest("SHA-256",key)) : bytes(sjcl.hash.sha256.hash(bits(key)));
}
async function scram(password, first, serverFirst, worldSalt, worldIterations) {
  const match = /^r=([A-Za-z0-9+/=_-]{40,200}),s=([A-Za-z0-9+/]{43}=),i=([0-9]+)$/.exec(serverFirst);
  if (!match || Number(match[3]) !== 600000 || !serverFirst.startsWith(first.split(",")[1])) throw new Error("invalid_scram");
  password = password.normalize("NFKC");
  if (password.length < 8 || password.length > 128 || /[\x00-\x1f\x7f\uD800-\uDFFF]/u.test(password)) throw new Error("invalid_password");
  if (worldIterations !== 100000 || decode(worldSalt).length !== 32) throw new Error("invalid_scram");
  let credential = encode(await pbkdf(password,worldSalt,worldIterations));
  const salted = await pbkdf(credential,match[2],Number(match[3]));
  credential = "";
  const clientKey = await hmac(salted,"Client Key");
  const storedKey = await hash(clientKey);
  const serverKey = await hmac(salted,"Server Key");
  const finalMessage = "c=biws,r=" + match[1];
  const auth = first + "," + serverFirst + "," + finalMessage;
  const signature = await hmac(storedKey,auth);
  const proof = clientKey.map((value,index) => value ^ signature[index]);
  const result = {proof:encode(proof),serverProof:encode(await hmac(serverKey,auth))};
  salted.fill(0);clientKey.fill(0);storedKey.fill(0);serverKey.fill(0);
  return result;
}
self.onmessage = async event => {
  try {
    const {password,challenge} = event.data;
    if (challenge.protocol !== "world-scram-sha256-v1") throw new Error("invalid_scram");
    self.postMessage(await scram(password,challenge.first,challenge.serverFirst,challenge.worldSalt,challenge.worldIterations));
  } catch(error) {self.postMessage({error:error.message});}
};
