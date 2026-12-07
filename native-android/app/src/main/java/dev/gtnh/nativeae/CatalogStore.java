package dev.gtnh.nativeae;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

final class CatalogStore {
    private static final int BITMAP_BUDGET = 8 * 1024 * 1024;
    private final Context context;
    private SQLiteDatabase database;
    private final ExecutorService images=Executors.newFixedThreadPool(2);
    private final LruCache<String,Bitmap> bitmaps=new LruCache<String,Bitmap>(BITMAP_BUDGET){protected int sizeOf(String key,Bitmap bitmap){return bitmap.getByteCount();}};
    private final Map<String,Long> failed=new ConcurrentHashMap<>();
    private static final long RETRY_MS=10000;
    private static final class ImageRequest { final String signature; volatile boolean loading=true,complete; ImageRequest(String signature){this.signature=signature;} }
    private final Set<String> failedAnimations=Collections.synchronizedSet(new HashSet<>());
    private final Map<ImageView,View.OnAttachStateChangeListener> bindings=new WeakHashMap<>();
    private JSONObject animationsByImage=new JSONObject(),animationsByPresentation=new JSONObject(),renderedIcons=new JSONObject(),packedImages=new JSONObject();
    private boolean animationsLoaded;
    private volatile boolean closed;
    volatile int animationCount;
    CatalogStore(Context context){this.context=context;}
    synchronized void open()throws Exception {
        if(database!=null)return;
        loadAnimations();
        File destination=new File(context.getFilesDir(),"catalog-v1.db");
        if(!destination.isFile()){
            File temporary=new File(context.getFilesDir(),"catalog-v1.db.tmp");
            try(InputStream in=context.getAssets().open("catalog/catalog.db");OutputStream out=new FileOutputStream(temporary)){byte[] block=new byte[32768];for(int n;(n=in.read(block))!=-1;)out.write(block,0,n);}
            if(!temporary.renameTo(destination))throw new IOException("无法准备本地图鉴");
        }
        database=SQLiteDatabase.openDatabase(destination.getPath(),null,SQLiteDatabase.OPEN_READONLY);
    }
    synchronized JSONObject search(String query,int offset,boolean textures)throws Exception{
        open();String table=textures?"textures":"items";String where="name LIKE ? ESCAPE '\\' OR key LIKE ? ESCAPE '\\' OR groupName LIKE ? ESCAPE '\\'";
        String q="%"+query.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%";
        String[] args={q,q,q};int total;
        try(Cursor cursor=database.rawQuery("SELECT count(*) FROM "+table+" WHERE "+where,args)){cursor.moveToFirst();total=cursor.getInt(0);}
        JSONArray rows=new JSONArray();
        try(Cursor cursor=database.rawQuery("SELECT key,name,description,image,groupName FROM "+table+" WHERE "+where+" ORDER BY name,key LIMIT 60 OFFSET "+Math.max(0,offset),args)){while(cursor.moveToNext())rows.put(row(cursor,textures));}
        return new JSONObject().put("items",rows).put("total",total);
    }
    synchronized JSONObject lookup(String key)throws Exception{
        open();try(Cursor cursor=database.rawQuery("SELECT key,name,description,image,groupName FROM items WHERE key=?",new String[]{key})){return cursor.moveToFirst()?row(cursor,false):null;}
    }
    void enrich(JSONObject data,ApiClient api)throws Exception {
        LinkedHashMap<String,ArrayList<JSONObject>> resources=new LinkedHashMap<>();collect(data,resources);
        for(Map.Entry<String,ArrayList<JSONObject>> entry:resources.entrySet()){
            JSONObject offline=lookup(entry.getKey());if(offline==null)continue;
            for(JSONObject item:entry.getValue())if(item.optString("icon").isEmpty()&&item.optString("image").isEmpty())item.put("image",offline.optString("image"));
        }
        if(api==null||resources.isEmpty())return;
        JSONArray keys=new JSONArray();for(String key:resources.keySet()){if(keys.length()==64)break;keys.put(key);}
        try {
            JSONObject latest=api.post("catalog/presentations",new JSONObject().put("keys",keys));JSONArray rows=latest.optJSONArray("items");
            if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject presentation=rows.optJSONObject(i);if(presentation==null)continue;ArrayList<JSONObject> targets=resources.get(presentation.optString("presentationKey"));if(targets==null)continue;for(JSONObject item:targets)for(String field:new String[]{"name","description","icon","presentationRevision"})if(presentation.has(field))item.put(field,presentation.get(field));}
        }catch(ApiClient.ApiError error){if(error.status==401||error.status==403)throw error;}
    }
    private void collect(Object value,Map<String,ArrayList<JSONObject>> resources)throws JSONException{
        if(value instanceof JSONObject){JSONObject row=(JSONObject)value;String key=row.optString("presentationKey");if(key.matches("[a-f0-9]{64}"))resources.computeIfAbsent(key,k->new ArrayList<>()).add(row);Iterator<String> keys=row.keys();while(keys.hasNext())collect(row.get(keys.next()),resources);}
        else if(value instanceof JSONArray){JSONArray rows=(JSONArray)value;for(int i=0;i<rows.length();i++)collect(rows.get(i),resources);}
    }
    private JSONObject row(Cursor cursor,boolean texture)throws JSONException{return new JSONObject().put("key",cursor.getString(0)).put("presentationKey",texture?"":cursor.getString(0)).put("name",cursor.getString(1)).put("description",new JSONArray(cursor.getString(2))).put("image",renderedIcons.optString(cursor.getString(0),cursor.getString(3))).put("groupName",cursor.getString(4)).put("registry",texture?cursor.getString(0):"").put("texture",texture);}
    private synchronized void loadAnimations(){
        if(animationsLoaded)return;
        try(InputStream in=context.getAssets().open("catalog/animations.json")){
            JSONObject data=new JSONObject(new String(ApiClient.read(in,8*1024*1024),java.nio.charset.StandardCharsets.UTF_8));
            if(data.optInt("schema",1)==1){
                JSONObject byImage=data.optJSONObject("byImage"),byPresentation=data.optJSONObject("byPresentation");
                animationsByImage=byImage==null?new JSONObject():byImage;
                animationsByPresentation=byPresentation==null?new JSONObject():byPresentation;
                animationCount=animationsByImage.length()+animationsByPresentation.length();
            }
        }catch(Exception absentOrInvalid){/* Older catalog assets remain valid static catalogs. */}
        try(InputStream in=context.getAssets().open("catalog/rendered-index.json")){
            JSONObject rendered=new JSONObject(new String(ApiClient.read(in,32*1024*1024),java.nio.charset.StandardCharsets.UTF_8));
            renderedIcons=rendered.getJSONObject("byPresentation");packedImages=rendered.getJSONObject("images");
            JSONObject captured=rendered.optJSONObject("animations");if(captured!=null){Iterator<String> keys=captured.keys();while(keys.hasNext()){String key=keys.next();animationsByPresentation.put(key,captured.getJSONObject(key));}}
        }catch(Exception olderCatalog){/* The original bundled catalog remains usable. */}
        animationCount=animationsByImage.length()+animationsByPresentation.length();
        animationsLoaded=true;
    }
    /** Returns only exact asset/presentation mappings, never matches animated items by name. */
    synchronized JSONObject animationMetadata(JSONObject item){
        loadAnimations();
        String presentation=item.optString("presentationKey");if(presentation.isEmpty())presentation=item.optString("key");
        JSONObject metadata=animationsByPresentation.optJSONObject(presentation);
        if(metadata==null||!metadata.optString("image").matches("[a-f0-9]{64}"))metadata=animationsByImage.optJSONObject(imageHash(item));
        if(metadata==null||!metadata.optString("image").matches("[a-f0-9]{64}"))return null;
        return metadata;
    }
    private String imageHash(JSONObject item){
        String key=item.optString("presentationKey");if(key.isEmpty())key=item.optString("key");
        String bundled=renderedIcons.optString(key);if(bundled.matches("[a-f0-9]{64}"))return bundled;
        String icon=item.optString("icon");
        return icon.matches("/api/v1/icons/[a-f0-9]{64}")?icon.substring(icon.lastIndexOf('/')+1):item.optString("image");
    }
    private static void stop(Drawable drawable){if(drawable instanceof Animatable)((Animatable)drawable).stop();}
    private void watch(ImageView view){
        if(bindings.containsKey(view))return;
        View.OnAttachStateChangeListener listener=new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View host){Drawable drawable=((ImageView)host).getDrawable();if(drawable!=null){drawable.setVisible(true,false);if(drawable instanceof Animatable)((Animatable)drawable).start();}}
            public void onViewDetachedFromWindow(View host){Drawable drawable=((ImageView)host).getDrawable();stop(drawable);if(drawable!=null)drawable.setVisible(false,false);}
        };
        bindings.put(view,listener);view.addOnAttachStateChangeListener(listener);
    }
    void bind(ImageView view,JSONObject item,ApiClient api){
        loadAnimations();watch(view);
        final String signature=imageHash(item)+"|"+item.optString("presentationKey",item.optString("key"))+"|"+(api==null?"offline":api.origin);
        Object existing=view.getTag();if(existing instanceof ImageRequest){ImageRequest prior=(ImageRequest)existing;if(prior.signature.equals(signature)&&(prior.loading||prior.complete))return;}
        stop(view.getDrawable());final ImageRequest request=new ImageRequest(signature);view.setTag(request);view.setImageResource(dev.gtnh.nativeae.R.drawable.ic_launcher);
        if(closed)return;
        final String id=imageHash(item);
        final JSONObject metadata=animationMetadata(item);
        final String animatedId=metadata==null?"":metadata.optString("image");
        if(metadata==null&&!id.matches("[a-f0-9]{64}")){request.loading=false;return;}
        Bitmap memory=bitmaps.get(metadata==null?id:animatedId);
        if(memory!=null&&metadata!=null){
            try{apply(view,request,memory,metadata);return;}catch(Exception invalid){failedAnimations.add(animatedId);}
        }else if(memory!=null){view.setImageBitmap(memory);request.loading=false;request.complete=true;return;}
        try{images.execute(()->{
            if(closed||view.getTag()!=request){request.loading=false;return;}
            try {
            if(metadata!=null&&!failedAnimations.contains(animatedId)){
                try{
                    // Generated frame atlases must be bundled. A remote static PNG is not an animation source.
                    Bitmap atlas=loadBitmap(animatedId,null,true);
                    AnimatedIconDrawable.fromJson(atlas,metadata); // Validate off the UI thread.
                    view.post(()->{try{apply(view,request,atlas,metadata);}catch(Exception ignored){}});return;
                }catch(Exception invalidOrMissing){failedAnimations.add(animatedId);}
            }
            if(!id.matches("[a-f0-9]{64}"))return;
            try{Bitmap bitmap=loadBitmap(id,api,false);view.post(()->{try{apply(view,request,bitmap,null);}catch(Exception ignored){}});}
            catch(Exception ignored){}
            } finally {request.loading=false;}
        });}catch(RejectedExecutionException stopped){/* Activity closed while a recycled cell was binding. */}
    }
    private Bitmap loadBitmap(String id,ApiClient api,boolean assetOnly)throws Exception{
        Bitmap memory=bitmaps.get(id);if(memory!=null)return memory;
        byte[] bytes;
        try(InputStream in=context.getAssets().open("catalog/icons/"+id+".png")){bytes=ApiClient.read(in,BITMAP_BUDGET);}
        catch(IOException absent){
            JSONArray location=packedImages.optJSONArray(id);
            if(location!=null){
                int length=location.getInt(1);if(length<1||length>BITMAP_BUDGET)throw new IOException("Invalid packed icon size");
                bytes=new byte[length];
                try(android.content.res.AssetFileDescriptor asset=context.getAssets().openFd("catalog/rendered-icons.bin");FileInputStream input=asset.createInputStream()){
                    long offset=location.getLong(0);if(offset<0||offset+length>asset.getLength())throw new IOException("Invalid packed icon range");
                    input.getChannel().position(asset.getStartOffset()+offset);int at=0;while(at<length){int n=input.read(bytes,at,length-at);if(n<0)throw new EOFException("Truncated packed icon");at+=n;}
                }
                return decodeBitmap(id,bytes);
            }
            if(assetOnly)throw absent;
            File cache=new File(context.getCacheDir(),"icon-"+id+".png");
            byte[] cached=null;
            if(cache.isFile())try(InputStream in=new FileInputStream(cache)){
                byte[] candidate=ApiClient.read(in,131072);
                if(ApiClient.hex(java.security.MessageDigest.getInstance("SHA-256").digest(candidate)).equals(id))cached=candidate;
                else cache.delete();
            }catch(IOException corrupt){cache.delete();}
            if(cached!=null)bytes=cached;
            else{
                if(api==null||failed.getOrDefault(id,0L)>android.os.SystemClock.uptimeMillis())throw absent;
                try{bytes=api.image(id);failed.remove(id);}catch(Exception missing){failed.put(id,android.os.SystemClock.uptimeMillis()+RETRY_MS);throw missing;}
                File temporary=new File(context.getCacheDir(),"icon-"+id+"-"+Thread.currentThread().getId()+".tmp");
                try{try(OutputStream out=new FileOutputStream(temporary)){out.write(bytes);}if(!temporary.renameTo(cache))temporary.delete();}catch(IOException fullDisk){temporary.delete();}
            }
        }
        return decodeBitmap(id,bytes);
    }
    private Bitmap decodeBitmap(String id,byte[] bytes)throws IOException{
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(bounds.outWidth<=0||bounds.outHeight<=0||(long)bounds.outWidth*bounds.outHeight>BITMAP_BUDGET/4)throw new IOException("Icon bitmap exceeds cache budget");
        BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;options.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        if(bitmap==null||bitmap.getAllocationByteCount()>BITMAP_BUDGET)throw new IOException("Invalid or oversized icon bitmap");
        if(!closed)bitmaps.put(id,bitmap);return bitmap;
    }
    private void apply(ImageView view,Object request,Bitmap bitmap,JSONObject metadata)throws Exception{
        if(closed||view.getTag()!=request)return;
        stop(view.getDrawable());
        if(request instanceof ImageRequest){((ImageRequest)request).loading=false;((ImageRequest)request).complete=true;}
        if(metadata==null){view.setImageBitmap(bitmap);return;}
        AnimatedIconDrawable drawable=AnimatedIconDrawable.fromJson(bitmap,metadata);
        view.setImageDrawable(drawable);drawable.start();
    }
    void resetNetwork(){failed.clear();}
    void close(){
        closed=true;images.shutdownNow();
        for(Map.Entry<ImageView,View.OnAttachStateChangeListener> entry:bindings.entrySet()){
            ImageView view=entry.getKey();if(view!=null){stop(view.getDrawable());view.removeOnAttachStateChangeListener(entry.getValue());}
        }
        bindings.clear();if(database!=null)database.close();bitmaps.evictAll();
    }
}
