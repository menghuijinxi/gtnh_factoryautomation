package dev.gtnh.catalogexport;

import cpw.mods.fml.common.*;
import cpw.mods.fml.common.event.*;
import cpw.mods.fml.common.eventhandler.*;
import cpw.mods.fml.common.gameevent.*;
import java.awt.*;
import java.awt.image.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import java.io.*;

/** Disposable offline export client; only a disposable world is used; no daily world, account or server connection. */
@Mod(modid="nativecatalogexport",version="1",acceptableRemoteVersions="*")
public final class NativeCatalogExport {
    Path out; Method render,damage,getItem;Object registry;Method registryName;
    List<Object[]> items=new ArrayList<>(),animated=new ArrayList<>();Set<String> seen=new HashSet<>(),targets;
    int tick,index,errors,animationBase,animationFrame;boolean ready,staticDone,worldRequested; Set<String> cached=new HashSet<>();BufferedWriter journal,animationJournal; List<BufferedImage> atlases; List<Set<Integer>> frameHashes; long lastFrame; int[] frameTimes=new int[64];
    ExecutorService encoder=new ThreadPoolExecutor(2,2,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(48),new ThreadPoolExecutor.CallerRunsPolicy());
    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent e){FMLCommonHandler.instance().bus().register(this);}
    static Method named(Class<?> c,String... names)throws Exception {for(Method m:c.getMethods())for(String name:names)if(m.getName().equals(name))return m;throw new NoSuchMethodException(c.getName()+Arrays.toString(names));}
    static String hash(byte[] b)throws Exception{StringBuilder s=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format("%02x",v&255));return s.toString();}
    void initialize()throws Exception {
        out=Paths.get(System.getProperty("native.export.output"));Files.createDirectories(out.resolve("icons"));
        targets=new HashSet<>(Files.readAllLines(out.resolve("targets.txt"),StandardCharsets.UTF_8));
        if(Files.exists(out.resolve("cached-keys.txt")))cached.addAll(Files.readAllLines(out.resolve("cached-keys.txt"),StandardCharsets.UTF_8));journal=Files.newBufferedWriter(out.resolve("items.jsonl"),StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        Class<?> renderer=Class.forName("dev.gtnh.factoryautomation.client.NativePresentationRenderer");
        for(Method m:renderer.getDeclaredMethods())if(m.getName().equals("render")&&m.getParameterTypes().length==2){render=m;render.setAccessible(true);}
        Class<?> itemType=Class.forName("net.minecraft.item.Item"),stackType=Class.forName("net.minecraft.item.ItemStack");
        for(Field f:itemType.getFields())if(Modifier.isStatic(f.getModifiers())&&Iterable.class.isAssignableFrom(f.getType()))registry=f.get(null);
        registryName=named(registry.getClass(),"getNameForObject","func_148750_c");getItem=named(stackType,"getItem","func_77973_b");damage=named(stackType,"getItemDamage","func_77960_j");
        Method sub=named(itemType,"getSubItems","func_150895_a"),tab=named(itemType,"getCreativeTab","func_77640_w");
        Constructor<?> make=stackType.getConstructor(itemType,int.class,int.class);
        for(Object item:(Iterable<?>)registry){
            List<Object> variants=new ArrayList<>();try{sub.invoke(item,item,tab.invoke(item),variants);}catch(Throwable t){errors++;}
            if(variants.isEmpty())variants.add(make.newInstance(item,1,0));
            for(Object stack:variants)try{
                String id=String.valueOf(registryName.invoke(registry,getItem.invoke(stack)));int meta=((Number)damage.invoke(stack)).intValue();
                Field nbt;try{nbt=stackType.getField("stackTagCompound");}catch(NoSuchFieldException obf){nbt=stackType.getField("field_77990_d");}
                Object tag=nbt.get(stack);String key=hash((id+":"+meta+":"+String.valueOf(tag)).getBytes(StandardCharsets.UTF_8));
                if(targets.contains(key)&&seen.add(key)){
                    Object[] entry=new Object[]{key,stack,id,meta};items.add(entry);
                    boolean moves=false;
                    try{Object icon=named(stackType,"getIconIndex","func_77954_c").invoke(stack);moves=((Number)named(icon.getClass(),"getFrameCount","func_110970_k").invoke(icon)).intValue()>1;}catch(Throwable ignored){}
                    try{Object mr=item.getClass().getMethod("getMaterialRenderer",int.class).invoke(item,meta);String type=mr.getClass().getSimpleName();moves|=!type.equals("GeneratedMaterialRenderer");}catch(Throwable ignored){}
                    // Multi-pass items can animate a foreground/background even when ItemStack's primary icon is static/null.
                    try{int passes=((Number)item.getClass().getMethod("getRenderPasses",int.class).invoke(item,meta)).intValue();Method layer=item.getClass().getMethod("getIcon",stackType,int.class);for(int pass=0;pass<Math.min(16,passes);pass++){Object icon=layer.invoke(item,stack,pass);if(icon!=null)moves|=((Number)named(icon.getClass(),"getFrameCount","func_110970_k").invoke(icon)).intValue()>1;}}catch(Throwable ignored){}
                    try{Class<?> halo=Class.forName("fox.spiteful.avaritia.render.IHaloRenderItem");if(halo.isInstance(item)){Object texture=halo.getMethod("getHaloTexture",stackType).invoke(item,stack);moves|=Boolean.TRUE.equals(halo.getMethod("drawPulseEffect",stackType).invoke(item,stack));if(texture!=null)moves|=((Number)named(texture.getClass(),"getFrameCount","func_110970_k").invoke(texture)).intValue()>1;}}catch(Throwable ignored){}
                    try{Class<?> type=Class.forName("net.minecraftforge.client.IItemRenderer$ItemRenderType");Object inventory=Enum.valueOf((Class)type,"INVENTORY");Object custom=Class.forName("net.minecraftforge.client.MinecraftForgeClient").getMethod("getItemRenderer",stackType,type).invoke(null,stack,inventory);if(custom!=null&&custom.getClass().getName().equals("singulariteam.eternalsingularity.render.EternalItemRenderer"))moves=true;}catch(Throwable ignored){}
                    if(id.startsWith("Avaritia:")||id.startsWith("avaritia:"))moves=true;
                    if(Boolean.getBoolean("native.export.allAnimations"))moves=true;
                    if(moves)animated.add(entry);
                }
            }catch(Throwable ignored){errors++;}
        }
        Files.write(out.resolve("discovered.txt"),(items.size()+" public catalog identities; "+animated.size()+" animation candidates; "+errors+" enumeration errors").getBytes(StandardCharsets.UTF_8));
        Path progress=out.resolve("progress.txt");if(Files.exists(progress)){java.util.regex.Matcher checkpoint=java.util.regex.Pattern.compile("animation (\\d+)/").matcher(new String(Files.readAllBytes(progress),StandardCharsets.UTF_8));if(checkpoint.find())animationBase=Integer.parseInt(checkpoint.group(1));}
        ready=true;
    }
    BufferedImage icon(Object stack)throws Exception{BufferedImage raw=(BufferedImage)render.invoke(null,stack,null);BufferedImage small=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);Graphics2D g=small.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);g.drawImage(raw,0,0,64,64,null);g.dispose();return small;}
    void save(Object[] item,BufferedImage image){encoder.execute(()->{try{ByteArrayOutputStream bytes=new ByteArrayOutputStream();ImageIO.write(image,"png",bytes);byte[] png=bytes.toByteArray();String imageKey=hash(png);Path file=out.resolve("icons/"+imageKey+".png");if(!Files.exists(file))Files.write(file,png);synchronized(this){journal.write("{\"key\":\""+item[0]+"\",\"image\":\""+imageKey+"\",\"registry\":\""+item[2]+"\",\"meta\":"+item[3]+"}\n");}}catch(Throwable t){t.printStackTrace();}});}
    void animationFrame()throws Exception {
        if(animationBase>=animated.size()){animationJournal.close();Files.write(out.resolve("complete.txt"),(index+" attempted; "+animated.size()+" animation candidates sampled; errors="+errors).getBytes(StandardCharsets.UTF_8));FMLCommonHandler.instance().exitJava(0,false);return;}
        if(lastFrame!=0&&System.currentTimeMillis()-lastFrame<50)return;
        int count=Math.min(16,animated.size()-animationBase);
        if(animationFrame==0){atlases=new ArrayList<>();frameHashes=new ArrayList<>();for(int i=0;i<count;i++){atlases.add(new BufferedImage(512,512,BufferedImage.TYPE_INT_ARGB));frameHashes.add(new HashSet<Integer>());}}
        long now=System.currentTimeMillis();if(animationFrame>0)frameTimes[animationFrame-1]=(int)Math.min(60000,now-lastFrame);lastFrame=now;
        for(int i=0;i<count;i++)try{BufferedImage image=icon(animated.get(animationBase+i)[1]);frameHashes.get(i).add(Arrays.hashCode(image.getRGB(0,0,64,64,null,0,64)));Graphics2D g=atlases.get(i).createGraphics();g.drawImage(image,animationFrame%8*64,animationFrame/8*64,null);g.dispose();}catch(Throwable t){errors++;}
        if(++animationFrame<64)return;
        frameTimes[63]=frameTimes[62];
        for(int i=0;i<count;i++)if(frameHashes.get(i).size()>1){ByteArrayOutputStream bytes=new ByteArrayOutputStream();ImageIO.write(atlases.get(i),"png",bytes);byte[] png=bytes.toByteArray();String image=hash(png);Files.write(out.resolve("icons/"+image+".png"),png);StringBuilder frames=new StringBuilder();for(int f=0;f<64;f++){if(f>0)frames.append(',');frames.append("{\"index\":").append(f).append(",\"timeMs\":").append(Math.max(10,frameTimes[f])).append('}');}animationJournal.write("{\"key\":\""+animated.get(animationBase+i)[0]+"\",\"image\":\""+image+"\",\"frameWidth\":64,\"frameHeight\":64,\"frames\":["+frames+"],\"source\":\"Minecraft native renderer, 64 timed samples; sampled loop\"}\n");}
        animationJournal.flush();animationBase+=count;animationFrame=0;lastFrame=0;Files.write(out.resolve("progress.txt"),(index+" static; animation "+animationBase+"/"+animated.size()).getBytes(StandardCharsets.UTF_8));
    }
    boolean worldReady()throws Exception {
        Class<?> mcType=Class.forName("net.minecraft.client.Minecraft");Object mc=named(mcType,"getMinecraft","func_71410_x").invoke(null);
        Field world;try{world=mcType.getField("theWorld");}catch(NoSuchFieldException obf){world=mcType.getField("field_71441_e");}
        if(world.get(mc)!=null)return true;
        if(!worldRequested){worldRequested=true;Class<?> settings=Class.forName("net.minecraft.world.WorldSettings"),gameType=Class.forName("net.minecraft.world.WorldSettings$GameType"),worldType=Class.forName("net.minecraft.world.WorldType");
            Object flat=null;for(Field f:worldType.getFields())if(Modifier.isStatic(f.getModifiers())&&f.getType()==worldType){Object value=f.get(null);if(value!=null&&String.valueOf(named(worldType,"getWorldTypeName","func_77127_a").invoke(value)).equals("flat"))flat=value;}
            Object creative=Enum.valueOf((Class)gameType,"CREATIVE"),options=settings.getConstructor(long.class,gameType,boolean.class,boolean.class,worldType).newInstance(0L,creative,false,false,flat);
            named(mcType,"launchIntegratedServer","func_71371_a").invoke(mc,"NativeIconExport","Native icon export (disposable)",options);
        }
        return false;
    }
    @SubscribeEvent public void frame(TickEvent.RenderTickEvent e){
        if(e.phase!=TickEvent.Phase.END||++tick<80)return;
        try{
            if(out==null)out=Paths.get(System.getProperty("native.export.output"));if(!worldReady())return;
            if(!ready)initialize();
            if(staticDone){animationFrame();return;}
            long start=System.nanoTime();int budget=0;
            while(index<items.size()&&budget++<16&&(System.nanoTime()-start)<40000000L){Object[] item=items.get(index++);if(cached.contains(item[0]))continue;try{save(item,icon(item[1]));}catch(Throwable t){errors++;}}
            if(animationBase==0&&index%500<16){journal.flush();Files.write(out.resolve("progress.txt"),(index+"/"+items.size()+"; errors="+errors).getBytes(StandardCharsets.UTF_8));}
            if(index>=items.size()){encoder.shutdown();encoder.awaitTermination(60,TimeUnit.SECONDS);journal.close();staticDone=true;animationJournal=Files.newBufferedWriter(out.resolve("animations.jsonl"),StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        }catch(Throwable t){t.printStackTrace();try{Files.write(out.resolve("failed.txt"),String.valueOf(t).getBytes(StandardCharsets.UTF_8));}catch(Throwable ignored){}FMLCommonHandler.instance().exitJava(1,false);}
    }
}
