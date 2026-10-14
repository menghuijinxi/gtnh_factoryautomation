"use strict";
(() => {
  const $ = id => document.getElementById(id);
  const messages = {login_failed:"账号或密码错误，或登录请求已过期。",rate_limited:"尝试次数过多，请一分钟后再试。",login_busy:"服务器繁忙，请稍后重试。",invalid_host:"网页访问地址无效。",invalid_origin:"登录请求必须来自当前服务器页面。",invalid_password:"密码需要 8～128 个字符。",invalid_username:"账号需要 3～32 位字母、数字、下划线、点或横线。"};
  let session;
  let refreshing;
  $("remember-login").checked=false;
  async function api(path, data) {
    const options = {credentials:"same-origin",cache:"no-store"};
    if (data) Object.assign(options,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(data)});
    const response = await fetch("/api/v1/auth/" + path, options);
    const body = await response.json();
    if (!response.ok) throw new Error(body.error || "request_failed");
    return body;
  }
  async function refreshSession() {
    let current = await api("me");
    if(current.remembered) current = await api("resume",{});
    if(!current.authenticated&&session?.authenticated) $("remember-login").checked=false;
    const changed=!session||["authenticated","uuid","name","username","csrf"].some(key=>session[key]!==current[key]);
    session = current;
    document.body.classList.toggle("login-mode", !session.authenticated);
    $("login-footer").hidden = session.authenticated;
    $("login").hidden = session.authenticated;
    $("account").hidden = !session.authenticated;
    $("identity").textContent = session.authenticated ? session.name + " · " + session.username : "";
    $("logout").hidden = !session.authenticated;
    window.webSession = session;
    if(changed) window.dispatchEvent(new CustomEvent("web-session", {detail:session}));
  }
  function refresh() {
    if(!refreshing) refreshing=refreshSession().finally(()=>{refreshing=null;});
    return refreshing;
  }
  function calculate(password, challenge) {
    return new Promise((resolve,reject) => {
      const worker = new Worker("/webaccount/crypto-worker.js");
      const timeout = setTimeout(() => {worker.terminate();reject(new Error("密码计算超时，请重试。"));},90000);
      worker.onmessage = event => {clearTimeout(timeout);worker.terminate();event.data.error ? reject(new Error(event.data.error)) : resolve(event.data);};
      worker.onerror = () => {clearTimeout(timeout);worker.terminate();reject(new Error("浏览器无法执行密码计算。"));};
      worker.postMessage({password,challenge});
    });
  }
  $("form").addEventListener("submit", async event => {
    event.preventDefault();
    $("submit").disabled = true;
    let password = $("password").value;
    $("password").value = "";
    try {
      const username = $("username").value.trim().toLowerCase();
      if (!/^[a-z0-9_.-]{3,32}$/.test(username)) throw new Error("invalid_username");
      const nonceBytes = crypto.getRandomValues(new Uint8Array(32));
      const nonce = btoa(String.fromCharCode(...nonceBytes));
      $("status").textContent = "正在验证…";
      const challenge = await api("start",{username,nonce});
      if (challenge.first !== "n=" + username + ",r=" + nonce) throw new Error("登录挑战不匹配。");
      const result = await calculate(password,challenge);
      password = "";
      const login = await api("finish",{attempt:challenge.attempt,proof:result.proof,remember:$("remember-login").checked});
      if (login.serverProof !== result.serverProof) {
        const current = await api("me");
        if (current.authenticated) await api("logout",{csrf:current.csrf});
        throw new Error("服务器验证失败。");
      }
      await refreshing;
      await refresh();
      $("status").textContent = "";
    } catch(error) {$("status").textContent = messages[error.message] || error.message;}
    finally {password = "";$("submit").disabled = false;}
  });
  $("logout").addEventListener("click", async () => {
    try {await api("logout",{csrf:session.csrf});$("remember-login").checked=false;await refreshing;await refresh();$("status").textContent = "";}
    catch(error) {$("status").textContent = messages[error.message] || error.message;}
  });
  window.webAccountRefresh = refresh;
  function resumeVisible() {
    if(!document.hidden&&session?.remembered) refresh().catch(()=>{});
  }
  document.addEventListener("visibilitychange",resumeVisible);
  window.addEventListener("focus",resumeVisible);
  setInterval(resumeVisible,60000);
  refresh().catch(() => {$("status").textContent = "无法连接账号服务，请检查服务器是否运行以及访问地址。";});
})();
