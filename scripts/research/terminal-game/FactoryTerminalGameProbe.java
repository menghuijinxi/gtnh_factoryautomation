package dev.gtnh.terminalprobe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.definitions.IBlockDefinition;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.parts.IPatternTerminal;
import appeng.api.storage.StorageName;
import appeng.api.util.IInterfaceViewable;
import appeng.container.AEBaseContainer;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.container.implementations.ContainerPatternTermEx;
import appeng.container.implementations.ContainerInterfaceTerminal;
import appeng.me.helpers.IGridProxyable;
import appeng.tile.misc.TileSecurity;
import appeng.tile.storage.TileDrive;
import appeng.util.Platform;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.ae.terminal.RecipeReference;
import dev.gtnh.factoryautomation.ae.terminal.TerminalAccess;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContainer;
import dev.gtnh.factoryautomation.ae.terminal.TerminalContent;
import dev.gtnh.factoryautomation.ae.terminal.TerminalInterfaceTracking;
import dev.gtnh.factoryautomation.ae.terminal.TerminalMode;
import dev.gtnh.factoryautomation.ae.terminal.TerminalSession;
import dev.gtnh.factoryautomation.ae.terminal.PartFactoryTerminal;
import dev.gtnh.factoryautomation.client.TerminalScreen;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;

/** Full pinned GTNH client/server and real container packets. Creates only a fresh disposable world. */
@Mod(modid="factoryterminalprobe",version="test",dependencies="required-after:factoryautomation")
public final class FactoryTerminalGameProbe {
    private final Path output=Paths.get(System.getProperty("terminal.probe.output"));
    private final List<String> report=new ArrayList<>();
    private volatile NBTTagCompound clientRequest;
    private volatile String screenshot;
    private volatile boolean finished;
    private volatile boolean clientReady;
    private boolean ready,launched,built;
    private int ticks,phase;
    private int screenWait;
    private WorldServer world;
    private EntityPlayerMP player;
    private PartFactoryTerminal tile;
    private IInterfaceViewable provider;
    private TileSecurity security;
    private GTRecipe recipe;
    private long baseOutput;
    private String staleToken;
    private ItemStack installed;

    @Mod.EventHandler public void constructed(FMLConstructionEvent event) throws Exception {
        // Equal-version MCLib selection workaround used only in the existing disposable test instance.
        Class<?> helper=Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical=Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded=Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)),"Test MCLib versions match");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field field=helper.getDeclaredField("existingLibPackages");field.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> packages=(List<String>)field.get(null);
        packages.remove("makamys.mclib");packages.add(0,"makamys.mclib");
    }
    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        ready=true;FMLCommonHandler.instance().bus().register(this);
    }
    @SubscribeEvent public void client(TickEvent.ClientTickEvent event) {
        if(!ready||event.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getMinecraft();mc.gameSettings.pauseOnLostFocus=false;
        try {
            if(finished){mc.shutdown();return;}
            if(!launched){
                require(cpw.mods.fml.common.registry.GameRegistry.findBlock("factoryautomation","factory_terminal")==null && cpw.mods.fml.common.registry.GameRegistry.findItem("factoryautomation","factory_terminal")==null,"Legacy factory terminal block and item are not registered");
                require(!codechicken.nei.api.ItemInfo.isHidden(new ItemStack(TerminalContent.part)),"NEI lists the thin factory terminal");
                launched=true;
                WorldSettings settings=new WorldSettings(193701L,WorldSettings.GameType.CREATIVE,false,false,WorldType.FLAT);
                settings.func_82750_a("2;7;1;");
                mc.launchIntegratedServer("FactoryTerminalProbe-"+System.currentTimeMillis(),"Disposable factory terminal test",settings);
                return;
            }
            if(mc.theWorld==null||mc.thePlayer==null)return;
            clientReady=Platform.getPartFromTE(mc.theWorld.getTileEntity(0,80,0),ForgeDirection.WEST) instanceof PartFactoryTerminal && mc.thePlayer.getDistanceSq(.5,82,.5)<64;
            if(mc.currentScreen!=null&&mc.currentScreen.doesGuiPauseGame())mc.displayGuiScreen(null);
            if(clientRequest!=null && clientRequest.getString("action").equals("world")){
                mc.displayGuiScreen(null);
                mc.thePlayer.setPosition(-3,80,2.5);
                mc.thePlayer.prevPosX=mc.thePlayer.lastTickPosX=-3;mc.thePlayer.prevPosY=mc.thePlayer.lastTickPosY=80;mc.thePlayer.prevPosZ=mc.thePlayer.lastTickPosZ=2.5;
                mc.thePlayer.rotationYaw=-124;mc.thePlayer.rotationPitch=17;
                mc.thePlayer.prevRotationYaw=-124;mc.thePlayer.prevRotationPitch=17;
                screenshot="09-terminal-part-world";clientRequest=null;
            }
            if(clientRequest!=null && mc.currentScreen instanceof TerminalScreen && mc.thePlayer.openContainer instanceof TerminalContainer){
                TerminalSession session=((TerminalContainer)mc.thePlayer.openContainer).factoryautomation$terminal();
                require(session!=null,"Client container has terminal session");
                verifyLayout(mc);
                if(clientRequest.getString("action").equals("import")) {
                    gregtech.nei.GTNEIDefaultHandler handler=new gregtech.nei.GTNEIDefaultHandler(RecipeMaps.maceratorRecipes.getDefaultRecipeCategory());
                    handler.arecipes.add(handler.new CachedDefaultRecipe(recipe));
                    net.minecraft.client.gui.inventory.GuiContainer gui=(net.minecraft.client.gui.inventory.GuiContainer)mc.currentScreen;
                    require(handler.hasOverlay(gui,gui.inventorySlots,0),"Real GT NEI handler enables machine overlay on factory terminal");
                    codechicken.nei.api.IOverlayHandler overlay=handler.getOverlayHandler(gui,0);
                    require(overlay instanceof dev.gtnh.factoryautomation.client.TerminalNei,"GT NEI selects machine-aware factory overlay with NEE installed");
                    overlay.overlayRecipe(gui,handler,0,false);
                } else if(clientRequest.getString("action").equals("mode")) {
                    @SuppressWarnings("unchecked") List<net.minecraft.client.gui.GuiButton> buttons=(List<net.minecraft.client.gui.GuiButton>)field(mc.currentScreen,"buttonList");
                    TerminalMode target=TerminalMode.values()[clientRequest.getInteger("mode")];
                    int tabs=0;net.minecraft.client.gui.GuiButton selected=null;
                    for(net.minecraft.client.gui.GuiButton button:buttons)if(button instanceof dev.gtnh.factoryautomation.client.TerminalModeButton){
                        tabs++;if(((dev.gtnh.factoryautomation.client.TerminalModeButton)button).mode==target)selected=button;
                    }
                    require(tabs==4 && selected!=null,"Native universal-style page buttons are registered in the AE GUI");
                    ((appeng.client.gui.AEBaseGui)mc.currentScreen).triggerActionPerformed(selected);
                } else if(clientRequest.getString("action").equals("send")) {
                    Object controls=((TerminalScreen)mc.currentScreen).factoryautomation$panel();
                    net.minecraft.client.gui.GuiTextField multiplier=(net.minecraft.client.gui.GuiTextField)field(controls,"multiplier");
                    net.minecraft.client.gui.GuiButton send=(net.minecraft.client.gui.GuiButton)field(controls,"sendButton");
                    require(multiplier!=null && send!=null,"Multiplier and send button are embedded in the native pattern GUI");
                    multiplier.setText(clientRequest.getString("multiplier"));
                    ((appeng.client.gui.AEBaseGui)mc.currentScreen).triggerActionPerformed(send);
                } else if(clientRequest.getString("action").equals("detail")) {
                    Object master=field(mc.currentScreen,"masterList");
                    Object entry=((Map<?,?>)field(master,"list")).get(clientRequest.getLong("interface"));
                    if(entry==null)return;
                    int rowSize=(Integer)field(entry,"rowSize"),dy=(Integer)field(entry,"dispY"),slot=clientRequest.getInteger("slot");
                    if(dy<0 || ((net.minecraft.inventory.IInventory)field(entry,"inv")).getStackInSlot(slot)==null)return;
                    java.lang.reflect.Method click=entry.getClass().getDeclaredMethod("mouseClicked",int.class,int.class,int.class);click.setAccessible(true);
                    require((Boolean)click.invoke(entry,174-rowSize*18+slot%rowSize*18+2,dy+slot/rowSize*18+2,0),"Real native interface entry accepts plain left click for details");
                } else if(clientRequest.getString("action").equals("window")) {
                    int width=clientRequest.getInteger("width"),height=clientRequest.getInteger("height");
                    org.lwjgl.opengl.Display.setDisplayMode(new org.lwjgl.opengl.DisplayMode(width,height));
                    cpw.mods.fml.relauncher.ReflectionHelper.findMethod(Minecraft.class,mc,new String[]{"resize","func_71370_a"},int.class,int.class).invoke(mc,width,height);
                    verifyLayout(mc);
                } else session.request.send(clientRequest);
                clientRequest=null;
            }
        }catch(Throwable failure){finish(failure);}
    }
    @SubscribeEvent public void frame(TickEvent.RenderTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||screenshot==null)return;
        Minecraft mc=Minecraft.getMinecraft();
        if(!(mc.currentScreen instanceof TerminalScreen) && !screenshot.equals("09-terminal-part-world"))return;
        try {
            if(mc.currentScreen instanceof TerminalScreen && ((TerminalScreen)mc.currentScreen).factoryautomation$panel()==null){
                if(++screenWait<120)return;
                net.minecraft.inventory.Container c=((net.minecraft.client.gui.inventory.GuiContainer)mc.currentScreen).inventorySlots;
                Object host=c instanceof AEBaseContainer?((AEBaseContainer)c).getTarget():null;
                throw new AssertionError("Missing factory panel: gui="+mc.currentScreen.getClass()+", container="+c.getClass()+", host="+host+", part="+TerminalAccess.part(host));
            }
            screenWait=0;
            ScreenShotHelper.saveScreenshot(output.toFile(),screenshot+".png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
            screenshot=null;
        }catch(Throwable failure){finish(failure);}
    }
    @SubscribeEvent public void server(TickEvent.ServerTickEvent event) {
        if(finished||event.phase!=TickEvent.Phase.END)return;
        try {
            world=DimensionManager.getWorld(0);
            if(world==null||world.playerEntities.isEmpty())return;
            player=(EntityPlayerMP)world.playerEntities.get(0);
            if(!built){build();built=true;return;}
            if(phase<=27)player.setPositionAndUpdate(.5,82,.5);
            else {player.setPositionAndUpdate(-3,80,2.5);player.motionY=0;player.fallDistance=0;}
            if(!clientReady || clientRequest!=null || screenshot!=null)return;
            if(++ticks%50!=0)return;
            require(clientRequest==null,"Previous client action delivered");
            switch(phase++) {
                case 0:
                    require(tile.available(player),"Block connects to powered native AE network using one channel");
                    for(TerminalMode mode:TerminalMode.values())require(tile.terminal(mode).getActionableNode()==tile.getGridNode(),"Factory page uses the single mounted terminal network node: "+mode);
                    tile.getProxy().getStorage().getItemInventory().injectItems(IPatternTerminal.createBlankPattern().setStackSize(8),Actionable.MODULATE,new appeng.api.networking.security.PlayerSource(player,tile));
                    open(TerminalMode.CRAFTING);screenshot="01-block-crafting";break;
                case 1:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftingTerm,"Native crafting terminal opens");
                    mode(TerminalMode.PATTERN);break;
                case 2:
                    require(player.openContainer instanceof ContainerPatternTerm,"Block mode packet opens native pattern terminal");
                    importRecipe();break;
                case 3: {
                    require(!session().state.get().getBoolean("error"),"NEI registry reference imported through client/server packet");
                    IPatternTerminal terminal=((ContainerPatternTerm)player.openContainer).getPatternTerminal();
                    require(!terminal.isCraftingRecipe(),"Imported machine recipe uses editable processing slots");
                    require(session().state.get().getCompoundTag("reference").getString("map").equals(RecipeMaps.maceratorRecipes.unlocalizedName),"Machine type displayed in server state");
                    for(StorageName name:new StorageName[]{StorageName.CRAFTING_INPUT,StorageName.CRAFTING_OUTPUT}){
                        appeng.tile.inventory.IAEStackInventory inv=terminal.getAEInventoryByName(name);
                        for(int i=0;i<inv.getSizeInventory();i++)if(inv.getAEStackInSlot(i)!=null)inv.putAEStackInSlot(i,inv.getAEStackInSlot(i).copy().setStackSize(inv.getAEStackInSlot(i).getStackSize()*3));
                    }
                    terminal.saveAEStackInv();
                    ((ContainerPatternTerm)player.openContainer).inputsSync.markDirty();((ContainerPatternTerm)player.openContainer).outputsSync.markDirty();
                    NBTTagCompound send=action("send");send.setString("multiplier","2");clientRequest=send;
                    screenshot="02-block-pattern";break;
                }
                case 4:
                    require(session().state.get().getString("message").equals("terminal_pattern_sent"),"Edited draft automatically assigned to actual GT machine by shared web service");
                    installed=provider.getPatterns().getStackInSlot(0);
                    require(installed!=null&&decode(installed).getAEOutputs()[0].getStackSize()==baseOutput*6,"Edited amounts and multiplier both survive native encoding");
                    require(installed.getTagCompound().hasKey("faRecipe"),"Automatically installed pattern retains machine origin");
                    NBTTagCompound again=action("send");again.setString("multiplier","2");clientRequest=again;break;
                case 5:
                    require(session().state.get().getString("message").equals("terminal_pattern_existing"),"Duplicate send reuses installed pattern");
                    mode(TerminalMode.EXPANDED);break;
                case 6:
                    require(player.openContainer instanceof ContainerPatternTermEx,"Expanded native terminal opens through mode packet");
                    importRecipe();break;
                case 7:
                    require(!session().state.get().getBoolean("error"),"Expanded terminal imports machine reference and ghost recipe");
                    screenshot="03-block-expanded";mode(TerminalMode.INTERFACE);break;
                case 8:
                    require(player.openContainer instanceof ContainerInterfaceTerminal,"Native interface terminal opens");
                    long id=((TerminalInterfaceTracking)player.openContainer).factoryautomation$tracked().keySet().iterator().next();
                    NBTTagCompound detail=action("detail");detail.setLong("interface",id);detail.setInteger("slot",0);clientRequest=detail;break;
                case 9:
                    require(session().state.get().hasKey("pattern"),"Interface details synchronize actual encoded ingredients and outputs");
                    staleToken=session().state.get().getString("token");
                    NBTTagCompound resize=action("resize");resize.setString("token",staleToken);resize.setString("operation","multiply");resize.setString("count","2");clientRequest=resize;
                    screenshot="04-interface-details";break;
                case 10:
                    require(session().state.get().getString("message").equals("terminal_pattern_saved"),"Interface amounts edited through server transaction");
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*12,"Interface edit scales saved native pattern");
                    NBTTagCompound stale=action("resize");stale.setString("token",staleToken);stale.setString("operation","double");clientRequest=stale;break;
                case 11:
                    require(session().state.get().getString("message").equals("slot_changed"),"Stale detail token cannot overwrite a later edit");
                    mode(TerminalMode.INVENTORY);break;
                case 12:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerMEMonitorable && !(player.openContainer instanceof ContainerPatternTerm),"Block inventory view opens");
                    NBTTagCompound saved=new NBTTagCompound();tile.writeToNBT(saved);PartFactoryTerminal restored=new PartFactoryTerminal(new ItemStack(TerminalContent.part));
                    restored.setPartHostInfo(tile.getSide(),tile.getHost(),tile.getTile());restored.readFromNBT(saved);
                    require(restored.recipe(1).equals(tile.recipe(1))&&restored.recipe(2).equals(tile.recipe(2)),"Both terminal machine references survive native NBT save/load");
                    require(((IPatternTerminal)restored.terminal(TerminalMode.PATTERN)).getAEInventoryByName(StorageName.CRAFTING_OUTPUT).getAEStackInSlot(0).getStackSize()==baseOutput*3,"Edited pattern draft survives part save/load");
                    require(tile.getHost().getPart(ForgeDirection.UP) instanceof PartFactoryTerminal,"A second factory terminal coexists on the same cable bus");
                    PartFactoryTerminal other=(PartFactoryTerminal)tile.getHost().getPart(ForgeDirection.UP);
                    require(other.recipe(1).hasNoTags(),"Machine references belong to the selected mounted face");
                    require(((IPatternTerminal)other.terminal(TerminalMode.PATTERN)).getAEInventoryByName(StorageName.CRAFTING_OUTPUT).getAEStackInSlot(0)==null,"Recipe drafts are isolated between factory terminal faces");
                    ItemStack wireless=new ItemStack(TerminalContent.wireless);wireless.setTagCompound(new NBTTagCompound());
                    TerminalContent.wireless.setEncryptionKey(wireless,Long.toString(security.getSecurityKey()),"Test factory");
                    TerminalContent.wireless.injectAEPower(wireless,1000000);
                    require(((appeng.tile.networking.TileWireless)world.getTileEntity(2,80,1)).isActive(),"Native wireless access point is powered and connected on its back side");
                    require(AEApi.instance().registries().wireless().performCheck(wireless,player),"Native registry accepts factory wireless binding, range and charge");
                    player.closeScreen();player.inventory.currentItem=0;player.inventory.setInventorySlotContents(0,wireless);player.inventoryContainer.detectAndSendChanges();
                    TerminalContent.wireless.openGui(wireless,world,player,null);break;
                case 13:
                    require(TerminalAccess.wireless(((AEBaseContainer)player.openContainer).getTarget())!=null,"Charged wireless terminal binds and opens on same native grid");
                    mode(TerminalMode.PATTERN);break;
                case 14:
                    require(player.openContainer instanceof ContainerPatternTerm,"Wireless pattern mode opens");importRecipe();break;
                case 15:
                    require(!session().state.get().getBoolean("error"),"Wireless NEI machine import succeeds");screenshot="05-wireless-pattern";
                    mode(TerminalMode.EXPANDED);break;
                case 16:
                    require(player.openContainer instanceof ContainerPatternTermEx,"Wireless expanded mode opens");importRecipe();break;
                case 17:
                    require(!session().state.get().getBoolean("error"),"Wireless expanded machine import succeeds");mode(TerminalMode.INTERFACE);break;
                case 18:
                    require(player.openContainer instanceof ContainerInterfaceTerminal,"Wireless interface mode opens");mode(TerminalMode.INVENTORY);break;
                case 19:
                    require(TerminalAccess.wireless(((AEBaseContainer)player.openContainer).getTarget())!=null,"Wireless inventory view opens");
                    player.closeScreen();TerminalContent.wireless.openGui(player.inventory.getCurrentItem(),world,player,null);break;
                case 20:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerMEMonitorable,"Wireless inventory view reopens after closing");
                    mode(TerminalMode.CRAFTING);break;
                case 21:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftingTerm,"Wireless returns from inventory to native crafting");
                    mode(TerminalMode.PATTERN);break;
                case 22:
                    NBTTagCompound wide=action("window");wide.setInteger("width",1440);wide.setInteger("height",900);clientRequest=wide;break;
                case 23:
                    screenshot="06-wireless-pattern-wide";mode(TerminalMode.EXPANDED);break;
                case 24:
                    screenshot="07-wireless-expanded-wide";break;
                case 25:
                    NBTTagCompound narrow=action("window");narrow.setInteger("width",960);narrow.setInteger("height",540);clientRequest=narrow;break;
                case 26:
                    screenshot="08-wireless-expanded-resized";break;
                case 27:
                    player.closeScreen();player.setPositionAndUpdate(-3,80,2.5);clientRequest=action("world");break;
                case 28:
                    testRemoval();finish(null);break;
                default:throw new AssertionError("Unexpected phase");
            }
        }catch(Throwable failure){finish(failure);}
    }
    private void build() throws Exception {
        Files.createDirectories(output);
        ae(AEApi.instance().definitions().blocks().multiPart(),0,80,0);
        appeng.api.parts.IPartHost host=(appeng.api.parts.IPartHost)world.getTileEntity(0,80,0);
        host.addPart(AEApi.instance().definitions().parts().cableGlass().stack(appeng.api.util.AEColor.Transparent,1),ForgeDirection.UNKNOWN,player);
        player.capabilities.isFlying=true;player.sendPlayerAbilities();
        player.setPositionAndUpdate(-3,80,.5);player.rotationYaw=-90;player.rotationPitch=18.3F;
        require(TerminalContent.part.onItemUse(new ItemStack(TerminalContent.part),player,world,0,80,0,ForgeDirection.WEST.ordinal(),0F,.5F,.5F),"Factory terminal item uses native AE cable-bus placement");
        tile=(PartFactoryTerminal)host.getPart(ForgeDirection.WEST);
        require(tile!=null && !tile.isSolid(),"Factory terminal uses native thin terminal geometry");
        require(host.addPart(new ItemStack(TerminalContent.part),ForgeDirection.UP,player)==ForgeDirection.UP,"Factory parts mount on independent cable faces");
        for(ForgeDirection side:new ForgeDirection[]{ForgeDirection.DOWN,ForgeDirection.NORTH,ForgeDirection.SOUTH,ForgeDirection.EAST}){
            require(host.addPart(new ItemStack(TerminalContent.part),side,player)==side && ((PartFactoryTerminal)host.getPart(side)).getSide()==side,"Factory terminal mounts on native face "+side);
            host.removePart(side,false);
        }
        require(host.addPart(AEApi.instance().definitions().parts().terminal().maybeStack(1).get(),ForgeDirection.NORTH,player)==ForgeDirection.NORTH,"Factory terminal coexists with a normal AE terminal");
        ae(AEApi.instance().definitions().blocks().creativeEnergyController(),1,80,0);
        TileDrive drive=(TileDrive)ae(AEApi.instance().definitions().blocks().drive(),2,80,0);drive.setInventorySlotContents(0,AEApi.instance().definitions().items().cell64k().maybeStack(1).get());
        provider=(IInterfaceViewable)ae(AEApi.instance().definitions().blocks().iface(),0,80,1);
        security=(TileSecurity)ae(AEApi.instance().definitions().blocks().security(),1,80,1);
        ((appeng.tile.networking.TileWireless)ae(AEApi.instance().definitions().blocks().wireless(),2,80,1)).setOrientation(ForgeDirection.SOUTH,ForgeDirection.UP);
        int machineId=-1;
        for(int i=1;i<GregTechAPI.METATILEENTITIES.length;i++)if(GregTechAPI.METATILEENTITIES[i] instanceof MTEBasicMachine){
            MTEBasicMachine machine=(MTEBasicMachine)GregTechAPI.METATILEENTITIES[i];
            if(machine.getRecipeMap()==RecipeMaps.maceratorRecipes && machine.mTier==5){machineId=i;break;}
        }
        require(machineId>0,"Pinned registered macerator available");
        world.setBlock(0,80,2,GregTechAPI.sBlockMachines,0,3);BaseMetaTileEntity gt=(BaseMetaTileEntity)world.getTileEntity(0,80,2);
        gt.setInitialValuesAsNBT(null,(short)machineId);gt.setFrontFacing(ForgeDirection.SOUTH);gt.setOwnerUuid(player.getUniqueID());
        for(GTRecipe candidate:RecipeMaps.maceratorRecipes.getAllRecipes())if(candidate.mEnabled&&!candidate.mFakeRecipe&&candidate.mInputs.length==1&&candidate.mInputs[0]!=null&&candidate.mInputs[0].stackSize>0&&candidate.mOutputs.length==1&&candidate.getOutputChance(0)==10000&&candidate.mFluidInputs.length==0&&candidate.mFluidOutputs.length==0&&candidate.mEUt<=32){recipe=candidate;break;}
        require(recipe!=null,"Pinned native deterministic macerator recipe available");baseOutput=recipe.mOutputs[0].stackSize;
    }
    private net.minecraft.tileentity.TileEntity ae(IBlockDefinition definition,int x,int y,int z){
        ItemStack stack=definition.maybeStack(1).get();world.setBlock(x,y,z,Block.getBlockFromItem(stack.getItem()),stack.getItemDamage(),3);
        net.minecraft.tileentity.TileEntity result=world.getTileEntity(x,y,z);if(result instanceof IGridProxyable)((IGridProxyable)result).getProxy().setOwner(player);return result;
    }
    private void open(TerminalMode mode){Platform.openGUI(player,tile.getTile(),tile.getSide(),mode.gui);}
    private void testRemoval(){
        ItemStack blank=IPatternTerminal.createBlankPattern().getItemStack();
        ((IPatternTerminal)tile.terminal(TerminalMode.PATTERN)).getInventoryByName(StorageName.CRAFTING_PATTERN.getName()).setInventorySlotContents(0,blank.copy());
        ((IPatternTerminal)tile.terminal(TerminalMode.EXPANDED)).getInventoryByName(StorageName.CRAFTING_PATTERN.getName()).setInventorySlotContents(0,blank.copy());
        tile.getInventoryByName("crafting").setInventorySlotContents(0,new ItemStack(net.minecraft.init.Items.diamond,3));
        List<ItemStack> drops=new ArrayList<>();tile.getDrops(drops,true);
        int diamonds=0,patterns=0;for(ItemStack drop:drops){if(drop.getItem()==net.minecraft.init.Items.diamond)diamonds+=drop.stackSize;if(drop.isItemEqual(blank))patterns+=drop.stackSize;}
        require(diamonds==3 && patterns==2,"Wrench drops include real inventories from all factory pages exactly once");
        appeng.api.parts.IPartHost host=tile.getHost();
        appeng.api.parts.SelectedPart selection=new appeng.api.parts.SelectedPart(tile,tile.getSide());
        require(appeng.parts.PartPlacement.wrenchLogic(player,world,0,80,0,host,selection),"Native wrench removal succeeds");
        require(host.getPart(ForgeDirection.WEST)==null && host.getPart(ForgeDirection.UNKNOWN)!=null && host.getPart(ForgeDirection.UP) instanceof PartFactoryTerminal,"Wrench removes only the selected terminal and preserves cable and other faces");
        require(!tile.available(player),"Removed terminal invalidates its original session");
    }
    private void mode(TerminalMode mode){NBTTagCompound tag=action("mode");tag.setInteger("mode",mode.ordinal());clientRequest=tag;}
    private void importRecipe(){NBTTagCompound tag=RecipeReference.of(RecipeMaps.maceratorRecipes,recipe);tag.setString("action","import");clientRequest=tag;}
    private NBTTagCompound action(String action){NBTTagCompound tag=new NBTTagCompound();tag.setString("action",action);return tag;}
    private Object field(Object value,String name) throws Exception {
        for(Class<?> type=value.getClass();type!=null;type=type.getSuperclass()){
            try{Field field=type.getDeclaredField(name);field.setAccessible(true);return field.get(value);}catch(NoSuchFieldException ignored){}
            if(name.equals("buttonList"))try{Field field=type.getDeclaredField("field_146292_n");field.setAccessible(true);return field.get(value);}catch(NoSuchFieldException ignored){}
        }
        throw new NoSuchFieldException(name);
    }
    private void verifyLayout(Minecraft mc) throws Exception {
        Object controls=((TerminalScreen)mc.currentScreen).factoryautomation$panel();
        int top=(Integer)field(controls,"top"),height=(Integer)field(controls,"nativeHeight");
        require(top>=0 && top+height<=mc.currentScreen.height,"Native terminal frame fits the current window");
        @SuppressWarnings("unchecked") List<net.minecraft.client.gui.GuiButton> buttons=(List<net.minecraft.client.gui.GuiButton>)field(mc.currentScreen,"buttonList");
        boolean clear=true;
        for(net.minecraft.client.gui.GuiButton own:buttons)if(own instanceof dev.gtnh.factoryautomation.client.TerminalModeButton || own==field(controls,"sendButton")){
            for(net.minecraft.client.gui.GuiButton other:buttons)if(other!=own && other.visible)
                clear&=!overlaps(own,other);
        }
        require(clear,"Native page/send controls do not overlap other buttons");
        if(mc.currentScreen instanceof appeng.client.gui.implementations.GuiPatternTerm){
            net.minecraft.client.gui.GuiButton send=(net.minecraft.client.gui.GuiButton)field(controls,"sendButton");
            require(send!=null && send.yPosition>=top && send.yPosition+send.height<=top+height,"Send control is inside the native frame");
            boolean slotsBelow=true;
            for(appeng.client.gui.slots.VirtualMEPatternSlot slot:((appeng.client.gui.implementations.GuiPatternTerm)mc.currentScreen).getCraftingSlots())
                slotsBelow&=top+slot.getY()>=send.yPosition+send.height;
            require(slotsBelow,"Editable native recipe slots stay below recipe controls");
        }
    }
    private boolean overlaps(net.minecraft.client.gui.GuiButton a,net.minecraft.client.gui.GuiButton b){
        return a.xPosition<b.xPosition+b.width && a.xPosition+a.width>b.xPosition && a.yPosition<b.yPosition+b.height && a.yPosition+a.height>b.yPosition;
    }
    private TerminalSession session(){TerminalSession session=((TerminalContainer)player.openContainer).factoryautomation$terminal();require(session!=null,"Server container has terminal session");return session;}
    private ICraftingPatternDetails decode(ItemStack stack){return ((ICraftingPatternItem)stack.getItem()).getPatternForItem(stack,world);}
    private synchronized void require(boolean value,String description){if(!value)throw new AssertionError(description);report.add("PASS "+description);}
    private synchronized void finish(Throwable failure){
        if(finished)return;
        try{Files.createDirectories(output);if(failure!=null){failure.printStackTrace();report.add("FAILED "+failure);}
            Files.write(output.resolve(failure==null?"complete.txt":"failed.txt"),report,StandardCharsets.UTF_8);
        }catch(Exception write){write.printStackTrace();}finished=true;
    }
}
