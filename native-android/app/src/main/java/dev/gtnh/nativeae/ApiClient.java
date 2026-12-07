package dev.gtnh.nativeae;

import android.content.Context;
import org.json.*;
import dev.gtnh.webaccount.AccountCrypto;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

final class ApiClient {
    static final String DEFAULT="https://vat-n68.mutong1.com:21134";
    private final SecureStore store;
    private final SSLSocketFactory tls;
    private final LinkedHashMap<String,String> cookies=new LinkedHashMap<>();
    String origin=DEFAULT;
    JSONObject session=new JSONObject();
    static final class ApiError extends IOException {
        final int status;final String code;
        ApiError(int status,String code){super(message(code));this.status=status;this.code=code;}
    }
    ApiClient(Context context) throws Exception {
        store=new SecureStore(context);
        TrustManagerFactory standard=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());standard.init((KeyStore)null);
        X509TrustManager system=(X509TrustManager)standard.getTrustManagers()[0];
        X509Certificate bundled;
        try(InputStream in=context.getAssets().open("server-cert.pem")){bundled=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(in);}
        KeyStore pinned=KeyStore.getInstance(KeyStore.getDefaultType());pinned.load(null);pinned.setCertificateEntry("server",bundled);
        TrustManagerFactory pin=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());pin.init(pinned);
        X509TrustManager specific=(X509TrustManager)pin.getTrustManagers()[0];
        SSLContext ssl=SSLContext.getInstance("TLS");
        ssl.init(null,new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return system.getAcceptedIssuers();}
            public void checkClientTrusted(X509Certificate[] chain,String type)throws CertificateException{system.checkClientTrusted(chain,type);}
            public void checkServerTrusted(X509Certificate[] chain,String type)throws CertificateException{try{system.checkServerTrusted(chain,type);}catch(CertificateException failed){specific.checkServerTrusted(chain,type);}}
        }},null);tls=ssl.getSocketFactory();
        String saved=store.get();
        if(!saved.isEmpty())try {JSONObject data=new JSONObject(saved);origin=normalize(data.getString("origin"));JSONObject c=data.getJSONObject("cookies");Iterator<String> keys=c.keys();while(keys.hasNext()){String k=keys.next();cookies.put(k,c.getString(k));}}catch(Exception bad){cookies.clear();origin=DEFAULT;store.clear();}
    }
    static String normalize(String address) throws Exception {
        String value=address.trim();if(!value.contains("://"))value="https://"+value;
        URI uri=new URI(value);
        if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||uri.getRawQuery()!=null||uri.getRawFragment()!=null||!(uri.getPath()==null||uri.getPath().isEmpty()||uri.getPath().equals("/"))||uri.getPort()==0||uri.getPort()>65535)throw new IOException("请输入 HTTPS 服务器地址，例如 https://主机:端口");
        return "https://"+uri.getRawAuthority().toLowerCase(Locale.ROOT);
    }
    synchronized void setOrigin(String address)throws Exception{String next=normalize(address);if(!next.equals(origin)){origin=next;cookies.clear();session=new JSONObject();store.clear();}}
    private void save()throws Exception{JSONObject c=new JSONObject();for(Map.Entry<String,String> entry:cookies.entrySet())c.put(entry.getKey(),entry.getValue());store.put(new JSONObject().put("origin",origin).put("cookies",c).toString());}
    synchronized JSONObject get(String path)throws Exception{return request(path,null);}
    synchronized JSONObject post(String path,JSONObject data)throws Exception{return request(path,data);}
    private HttpsURLConnection connection(String path)throws Exception{
        if(!path.startsWith("/")||path.startsWith("//"))throw new IOException("无效请求地址");
        HttpsURLConnection c=(HttpsURLConnection)new URL(origin+path).openConnection();c.setSSLSocketFactory(tls);
        c.setConnectTimeout(15000);c.setReadTimeout(45000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept","application/json");c.setRequestProperty("Origin",origin);c.setRequestProperty("Cache-Control","no-cache");
        StringBuilder cookie=new StringBuilder();for(Map.Entry<String,String> e:cookies.entrySet()){if(cookie.length()>0)cookie.append("; ");cookie.append(e.getKey()).append('=').append(e.getValue());}
        if(cookie.length()>0)c.setRequestProperty("Cookie",cookie.toString());return c;
    }
    private JSONObject request(String path,JSONObject data)throws Exception{
        HttpsURLConnection c=connection("/api/v1/"+path);
        try{
            if(data!=null){c.setRequestMethod("POST");c.setRequestProperty("Content-Type","application/json");if(session.has("csrf"))c.setRequestProperty("X-CSRF-Token",session.getString("csrf"));c.setDoOutput(true);try(OutputStream out=c.getOutputStream()){out.write(data.toString().getBytes(StandardCharsets.UTF_8));}}
            int status=c.getResponseCode();
            for(Map.Entry<String,List<String>> field:c.getHeaderFields().entrySet())if("Set-Cookie".equalsIgnoreCase(field.getKey()))for(String line:field.getValue())for(HttpCookie cookie:HttpCookie.parse(line)){
                if(!cookie.getName().matches("__Host-SP(Session|Login|Remember)")||!cookie.getSecure()||cookie.getDomain()!=null||!"/".equals(cookie.getPath()))continue;
                if(cookie.getMaxAge()==0)cookies.remove(cookie.getName());else cookies.put(cookie.getName(),cookie.getValue());
            }
            save();InputStream in=status>=400?c.getErrorStream():c.getInputStream();if(in==null)throw new IOException("服务器未返回内容（"+status+"）");
            JSONObject result;try(InputStream body=in){result=new JSONObject(new String(read(body,16*1024*1024),StandardCharsets.UTF_8));}
            if(status>=300)throw new ApiError(status,result.optString("error","HTTP "+status));return result;
        }finally{c.disconnect();}
    }
    synchronized JSONObject refresh()throws Exception{session=get("auth/me");if(session.optBoolean("remembered")&&!session.optBoolean("authenticated"))session=post("auth/resume",new JSONObject());return session;}
    synchronized void login(String username,char[] password,boolean remember)throws Exception{
        AccountCrypto.Keys keys=null;
        try{
            username=AccountCrypto.username(username);String nonce=AccountCrypto.random();String first=AccountCrypto.first(username,nonce);
            JSONObject challenge=post("auth/start",new JSONObject().put("username",username).put("nonce",nonce));
            String serverFirst=challenge.getString("serverFirst");
            if(!AccountCrypto.PROTOCOL.equals(challenge.getString("protocol"))||!first.equals(challenge.getString("first"))||challenge.getInt("worldIterations")!=100000||challenge.getInt("iterations")!=600000||!serverFirst.startsWith("r="+nonce)||!serverFirst.matches("r=[A-Za-z0-9+/=_-]{40,200},s=[A-Za-z0-9+/]{43}=,i=600000"))throw new IOException("服务器登录挑战不匹配");
            String salt=serverFirst.split(",")[1].substring(2);keys=AccountCrypto.keys(password,challenge.getString("worldSalt"),salt,600000);
            String expected=AccountCrypto.serverProof(keys.serverKey,first,serverFirst);
            JSONObject result=post("auth/finish",new JSONObject().put("attempt",challenge.getString("attempt")).put("proof",AccountCrypto.proof(keys,first,serverFirst)).put("remember",remember));
            if(!MessageDigest.isEqual(AccountCrypto.decode(expected),AccountCrypto.decode(result.getString("serverProof")))){cookies.clear();store.clear();throw new IOException("服务器身份验证失败");}
            refresh();
        }finally{Arrays.fill(password,'\0');if(keys!=null)keys.clear();}
    }
    synchronized void logout()throws Exception{try{if(session.has("csrf"))post("auth/logout",new JSONObject().put("csrf",session.getString("csrf")));}finally{cookies.clear();session=new JSONObject();store.clear();}}
    byte[] image(String hash)throws Exception{if(!hash.matches("[a-f0-9]{64}"))throw new IOException("无效图标");HttpsURLConnection c;synchronized(this){c=connection("/api/v1/icons/"+hash);}c.setConnectTimeout(5000);c.setReadTimeout(8000);try{if(c.getResponseCode()!=200)throw new IOException("图标尚未同步");try(InputStream in=c.getInputStream()){byte[] bytes=read(in,131072);if(!hex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(hash))throw new IOException("图标校验失败");return bytes;}}finally{c.disconnect();}}
    static byte[] read(InputStream in,int maximum)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] block=new byte[8192];for(int n;(n=in.read(block))!=-1;){if(out.size()+n>maximum)throw new IOException("响应超过大小限制");out.write(block,0,n);}return out.toByteArray();}
    static String hex(byte[] data){StringBuilder b=new StringBuilder();for(byte v:data)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();}
    static String query(Object... values){StringBuilder result=new StringBuilder();for(int i=0;i<values.length;i+=2){result.append(result.length()==0?'?':'&').append(UriEncode(values[i])).append('=').append(UriEncode(values[i+1]));}return result.toString();}
    private static String UriEncode(Object value){try{return URLEncoder.encode(String.valueOf(value),"UTF-8");}catch(Exception impossible){throw new IllegalArgumentException(impossible);}}
    static String message(String code){switch(code){case "login_failed":return "账号或密码错误，或登录请求已过期";case "invalid_password":return "密码需要 8～128 个字符";case "invalid_username":return "账号需要 3～32 位字母、数字、点、横线或下划线";case "login_required":return "请重新登录";case "rate_limited":return "尝试次数过多，请一分钟后再试";case "permission_denied":return "当前账号没有操作权限";case "device_unavailable":return "网络未激活或所在区块未加载";case "network_unavailable":return "网络不可用，请检查供电和频道";default:return code;}}
}
