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
import dev.gtnh.factoryautomation.ae.terminal.TerminalPreferences;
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
    private int recipeFrameWait;
    private WorldServer world;
    private EntityPlayerMP player;
    private PartFactoryTerminal tile;
    private IInterfaceViewable provider;
    private TileSecurity security;
    private GTRecipe recipe;
    private long baseOutput;
    private String staleToken;
    private long savedReply;
    private ItemStack installed;
    private net.minecraft.item.Item noRecipeItem;
    private net.minecraft.item.Item shapedResult,shapelessResult;
    private appeng.client.gui.implementations.GuiCraftConfirm planScreen;
    private int planWindow;
    private codechicken.nei.recipe.GuiCraftingRecipe importScreen;
    private net.minecraft.client.gui.inventory.GuiContainer importTarget;
    private int importFrames;
    private String sharedQuery="终端共享浏览";
    private boolean checkingSharedView;
    private int sharedViewFrames;
    private final List<GTRecipe> solidifierDuplicates=new ArrayList<>();
    private String solidifierFingerprint;
    private GTRecipe optionalOutputRecipe;
    private int optionalOutputCase;
    private long optionalOutputBlanks;

    @Mod.EventHandler public void preInit(cpw.mods.fml.common.event.FMLPreInitializationEvent event) {
        noRecipeItem=new net.minecraft.item.Item().setUnlocalizedName("terminal_probe_no_recipe");
        cpw.mods.fml.common.registry.GameRegistry.registerItem(noRecipeItem,"no_recipe");
        shapedResult=new net.minecraft.item.Item().setUnlocalizedName("terminal_probe_shaped");
        shapelessResult=new net.minecraft.item.Item().setUnlocalizedName("terminal_probe_shapeless");
        cpw.mods.fml.common.registry.GameRegistry.registerItem(shapedResult,"workbench_shaped");
        cpw.mods.fml.common.registry.GameRegistry.registerItem(shapelessResult,"workbench_shapeless");
        cpw.mods.fml.common.registry.GameRegistry.addRecipe(new net.minecraft.item.crafting.ShapedRecipes(3,3,workbenchGrid(false),new ItemStack(shapedResult,2)));
        cpw.mods.fml.common.registry.GameRegistry.addRecipe(new net.minecraft.item.crafting.ShapelessRecipes(new ItemStack(shapelessResult,3),java.util.Arrays.asList(workbenchGrid(true)[0],workbenchGrid(true)[1])));
    }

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
            if(clientRequest!=null && clientRequest.getString("action").equals("planNei") && mc.currentScreen instanceof appeng.client.gui.implementations.GuiCraftConfirm){
                testPlanNei(mc);clientRequest=null;
            }
            if(clientRequest!=null && clientRequest.getString("action").equals("planReturn") && mc.currentScreen instanceof codechicken.nei.recipe.GuiRecipe){
                key(mc,(char)27,org.lwjgl.input.Keyboard.KEY_ESCAPE);
                require(mc.currentScreen==planScreen && mc.thePlayer.openContainer.windowId==planWindow,"NEI Escape returns to the same crafting plan and window");
                require(((appeng.client.gui.widgets.MEGuiTextField)field(planScreen,"searchField")).getText().equals(new ItemStack(net.minecraft.init.Items.iron_ingot).getDisplayName()),"Returning from NEI preserves the plan's search filter");
                screenshot=TerminalAccess.wireless(((AEBaseContainer)planScreen.inventorySlots).getTarget())==null?"14-block-plan-return":"16-wireless-plan-return";
                clientRequest=null;
            }
            if(clientRequest!=null && importScreen!=null){
                if(++importFrames<20)return;
                require(mc.currentScreen==importScreen,"Real NEI recipe screen remains open before transfer");
                codechicken.nei.recipe.GuiOverlayButton button=null;
                codechicken.nei.recipe.RecipePageManager pages=(codechicken.nei.recipe.RecipePageManager)field(importScreen,"handlerPages");
                for(codechicken.nei.Widget widget:pages.getCurrentPageWidgets())if(widget instanceof codechicken.nei.recipe.NEIRecipeWidget)
                    for(codechicken.nei.recipe.GuiRecipeButton candidate:((codechicken.nei.recipe.NEIRecipeWidget)widget).getRecipeButtons())if(candidate instanceof codechicken.nei.recipe.GuiOverlayButton)button=(codechicken.nei.recipe.GuiOverlayButton)candidate;
                require(button!=null,"Real NEI recipe widget creates its plus button with NEE installed");
                require(button.firstGui==importTarget,"Actual NEI plus button retains the factory import target");
                require(button.enabled && button.handlerRef.canFillCraftingGrid(importTarget),"Actual NEI plus-button validation accepts factory recipe: "+button.handleTooltip(new ArrayList<>()));
                require(!button.requireShiftForOverlayRecipe(),"Factory recipe import uses a single unmodified plus click");
                button.mouseReleased(button.xPosition+1,button.yPosition+1);
                require(mc.currentScreen==importTarget,"NEI plus click returns to its live factory source window");
                importScreen=null;importTarget=null;clientRequest=null;return;
            }
            if(clientRequest!=null && clientRequest.getString("action").equals("importPlan") && mc.currentScreen instanceof appeng.client.gui.implementations.GuiCraftConfirm){
                openImportScreen(mc);return;
            }
            if(clientRequest!=null && clientRequest.getString("action").equals("importWorkbench") && mc.currentScreen instanceof appeng.client.gui.implementations.GuiCraftConfirm){
                planScreen=(appeng.client.gui.implementations.GuiCraftConfirm)mc.currentScreen;
                if(mc.thePlayer.openContainer.windowId!=player.openContainer.windowId)return;
                ItemStack result=new ItemStack(clientRequest.getBoolean("shapeless")?shapelessResult:shapedResult);
                codechicken.nei.recipe.ShapedRecipeHandler workbench=clientRequest.getBoolean("shapeless")?new codechicken.nei.recipe.ShapelessRecipeHandler():new codechicken.nei.recipe.ShapedRecipeHandler();
                workbench.loadCraftingRecipes(result);
                require(workbench.numRecipes()>0,"Workbench fixture remains registered in the real NEI handler: "+result.getUnlocalizedName());
                require(TerminalAccess.supports(((AEBaseContainer)planScreen.inventorySlots).getTarget()),"Workbench plan retains the native factory host: "+((AEBaseContainer)planScreen.inventorySlots).getTarget().getClass());
                require((Integer)field(planScreen,"rows")>0,"Workbench plan has visible list rows");
                @SuppressWarnings("unchecked") List<appeng.api.storage.data.IAEStack<?>> visible=(List<appeng.api.storage.data.IAEStack<?>>)field(planScreen,"filteredVisual");
                visible.clear();visible.add(appeng.util.item.AEItemStack.create(result));
                ((appeng.client.gui.widgets.GuiScrollbar)field(planScreen,"scrollbar")).setCurrentScroll(0);
                click(mc,planScreen.getGuiLeft()+65,planScreen.getGuiTop()+30);
                require(mc.currentScreen instanceof codechicken.nei.recipe.GuiCraftingRecipe,"Real plan item click opens its registered workbench recipe (screen="+mc.currentScreen.getClass()+", result="+result.getUnlocalizedName()+", mode="+field(planScreen,"displayMode")+")");
                importScreen=(codechicken.nei.recipe.GuiCraftingRecipe)mc.currentScreen;importTarget=planScreen;importFrames=0;
                return;
            }
            if(clientRequest!=null && clientRequest.getString("action").equals("importCrafting") && mc.currentScreen instanceof appeng.client.gui.implementations.GuiCraftConfirm){
                ((TerminalContainer)mc.thePlayer.openContainer).factoryautomation$terminal().request.send(clientRequest);
                clientRequest=null;return;
            }
            if(clientRequest!=null && mc.currentScreen instanceof TerminalScreen && mc.thePlayer.openContainer instanceof TerminalContainer){
                TerminalSession session=((TerminalContainer)mc.thePlayer.openContainer).factoryautomation$terminal();
                require(session!=null,"Client container has terminal session");
                verifyLayout(mc);
                if(clientRequest.getString("action").equals("import") || clientRequest.getString("action").equals("importDuplicate")) {
                    openImportScreen(mc);return;
                } else if(clientRequest.getString("action").equals("mode")) {
                    if(checkingSharedView)verifySharedView(mc);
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
                    selectInterface(mc,clientRequest.getLong("interface"),clientRequest.getInteger("slot"));
                } else if(clientRequest.getString("action").equals("interfaceInput")) {
                    Object controls=((TerminalScreen)mc.currentScreen).factoryautomation$panel();
                    if(session.state.get().getString("message").equals("terminal_pattern_saved")){
                        Object list=field(mc.currentScreen,"masterList");
                        Object entry=((Map<?,?>)field(list,"list")).get(session.state.get().getLong("interface"));
                        ItemStack displayed=((net.minecraft.inventory.IInventory)field(entry,"inv")).getStackInSlot(session.state.get().getInteger("slot"));
                        require(ItemStack.areItemStacksEqual(displayed,ItemStack.loadItemStackFromNBT(session.state.get().getCompoundTag("pattern"))),"Native interface list immediately displays the saved pattern quantities");
                    }
                    net.minecraft.client.gui.GuiTextField field=(net.minecraft.client.gui.GuiTextField)field(controls,"interfaceMultiplier");
                    require(field!=null,"Inline multiplier exists on the native interface screen");
                    click(mc,field.xPosition+3,field.yPosition+4);
                    require(field.isFocused(),"Native mouse click focuses the inline multiplier");
                    require(!(Boolean)field(controls,"pending") && field(controls,"queuedRequest")==null,"Inline keyboard editing has no pending request");
                    require(!((appeng.client.gui.widgets.MEGuiTextField)field(mc.currentScreen,"searchFieldNames")).isFocused(),"Multiplier focus clears native search focus");
                    if(clientRequest.hasKey("count")) {
                        field.setCursorPositionEnd();
                        int length=field.getText().length();
                        for(int i=0;i<length;i++)key(mc,'\b',org.lwjgl.input.Keyboard.KEY_BACK);
                        for(char c:clientRequest.getString("count").toCharArray())key(mc,c,c=='0'?org.lwjgl.input.Keyboard.KEY_0:org.lwjgl.input.Keyboard.KEY_1+c-'1');
                        require(field.getText().equals(clientRequest.getString("count")),"Real keyboard events edit only the inline input text (actual="+field.getText()+", expected="+clientRequest.getString("count")+", focused="+field.isFocused()+", pending="+field(controls,"pending")+", gui="+mc.currentScreen.getClass()+")");
                    }
                    String finish=clientRequest.getString("finish");
                    if(finish.equals("enter"))key(mc,'\r',org.lwjgl.input.Keyboard.KEY_RETURN);
                    if(finish.equals("numpad"))key(mc,'\r',org.lwjgl.input.Keyboard.KEY_NUMPADENTER);
                    if(finish.equals("tab"))key(mc,'\t',org.lwjgl.input.Keyboard.KEY_TAB);
                    if(finish.equals("escape"))key(mc,(char)27,org.lwjgl.input.Keyboard.KEY_ESCAPE);
                    if(finish.equals("blur"))click(mc,(Integer)field(controls,"left")+8,(Integer)field(controls,"top")+14);
                    if(clientRequest.hasKey("selectSlot"))selectInterface(mc,session.state.get().getLong("interface"),clientRequest.getInteger("selectSlot"));
                } else if(clientRequest.getString("action").equals("sharedSearch")) {
                    appeng.client.gui.widgets.MEGuiTextField search=(appeng.client.gui.widgets.MEGuiTextField)field(mc.currentScreen,"searchField");
                    search.setText(sharedQuery);
                    if(((appeng.api.storage.data.IDisplayRepo)field(mc.currentScreen,"repo")).size()<100)return;
                    appeng.client.gui.widgets.GuiScrollbar bar=(appeng.client.gui.widgets.GuiScrollbar)field(mc.currentScreen,"scrollBar");bar.setCurrentScroll(3);
                    require(bar.getCurrentScroll()==3,"Shared inventory fixture has enough matching items to scroll");
                    checkingSharedView=true;
                } else if(clientRequest.getString("action").equals("verifyShared")) {
                    if(mc.thePlayer.openContainer.windowId!=player.openContainer.windowId || ((appeng.api.storage.data.IDisplayRepo)field(mc.currentScreen,"repo")).size()!=160)return;
                    // A fresh window needs inventory synchronization and a rendered frame before scroll restoration.
                    if(++sharedViewFrames<10)return;
                    verifySharedView(mc);
                    sharedViewFrames=0;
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
        if(!(mc.currentScreen instanceof TerminalScreen) && !(mc.currentScreen instanceof codechicken.nei.recipe.GuiRecipe) && !screenshot.equals("09-terminal-part-world"))return;
        try {
            if(mc.currentScreen instanceof codechicken.nei.recipe.GuiRecipe){
                if(++recipeFrameWait<20)return;
                codechicken.nei.recipe.GuiRecipe<?> recipeGui=(codechicken.nei.recipe.GuiRecipe<?>)mc.currentScreen;
                require(!recipeGui.getRecipeIndices().isEmpty(),"NEI populates visible recipe entries after opening from the plan");
                require(recipeGui.getHandler().numRecipes()>0,"NEI selected handler contains real matching recipes");
            }
            if(mc.currentScreen instanceof TerminalScreen && !(mc.currentScreen instanceof appeng.client.gui.implementations.GuiCraftConfirm) && ((TerminalScreen)mc.currentScreen).factoryautomation$panel()==null){
                if(++screenWait<120)return;
                net.minecraft.inventory.Container c=((net.minecraft.client.gui.inventory.GuiContainer)mc.currentScreen).inventorySlots;
                Object host=c instanceof AEBaseContainer?((AEBaseContainer)c).getTarget():null;
                throw new AssertionError("Missing factory panel: gui="+mc.currentScreen.getClass()+", container="+c.getClass()+", host="+host+", part="+TerminalAccess.part(host));
            }
            screenWait=0;
            recipeFrameWait=0;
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
            if(phase<=87 || phase>=100)player.setPositionAndUpdate(.5,82,.5);
            else {player.setPositionAndUpdate(-3,80,2.5);player.motionY=0;player.fallDistance=0;}
            if(!clientReady || clientRequest!=null || screenshot!=null)return;
            if(++ticks%50!=0)return;
            require(clientRequest==null,"Previous client action delivered");
            switch(phase++) {
                case 0:
                    if(Boolean.getBoolean("terminal.probe.multiplayerBaseline")){testSharedInventorySettings(true);finish(null);return;}
                    testPlayerPreferences();
                    testSharedInventorySettings(false);
                    require(tile.available(player),"Block connects to powered native AE network using one channel");
                    for(TerminalMode mode:TerminalMode.values())require(tile.terminal(mode).getActionableNode()==tile.getGridNode(),"Factory page uses the single mounted terminal network node: "+mode);
                    tile.getProxy().getStorage().getItemInventory().injectItems(IPatternTerminal.createBlankPattern().setStackSize(8),Actionable.MODULATE,new appeng.api.networking.security.PlayerSource(player,tile));
                    if(Boolean.getBoolean("terminal.probe.optionalOutputsOnly")){prepareOptionalOutputFixture();phase=100;break;}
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
                    if(Boolean.getBoolean("terminal.probe.workbenchOnly")){
                        ItemStack wireless=new ItemStack(TerminalContent.wireless);wireless.setTagCompound(new NBTTagCompound());
                        TerminalContent.wireless.setEncryptionKey(wireless,Long.toString(security.getSecurityKey()),"Workbench import fixture");
                        TerminalContent.wireless.injectAEPower(wireless,1000000);
                        player.inventory.currentItem=0;player.inventory.setInventorySlotContents(0,wireless);player.inventoryContainer.detectAndSendChanges();
                        phase=75;break;
                    }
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
                    require(session().state.get().hasKey("pattern"),"Selecting a pattern synchronizes its inline edit snapshot");
                    staleToken=session().state.get().getString("token");savedReply=session().state.get().getLong("reply");
                    interfaceInput("2","");screenshot="04-inline-interface";break;
                case 10:
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*6,"Typing a multiplier does not change the real pattern");
                    require(session().state.get().getLong("reply")==savedReply,"Typing emits no server request");
                    interfaceInput(null,"enter");break;
                case 11:
                    require(session().state.get().getString("message").equals("terminal_pattern_saved"),"Enter commits the inline multiplier through the shared transaction");
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*12,"Completed edit scales the real interface pattern");
                    savedReply=session().state.get().getLong("reply");interfaceInput(null,"blur");break;
                case 12:
                    require(session().state.get().getLong("reply")==savedReply,"Refocusing and leaving an unchanged value does not resubmit");
                    interfaceInput("3","");break;
                case 13:
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*12,"Further typing preserves the saved multiplier until completion");
                    interfaceInput(null,"blur");break;
                case 14:
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*18,"Focus loss commits 3x of the original selection instead of compounding 2x and 3x");
                    require(session().state.get().getLong("multiplier")==3,"Saved multiplier is returned to the inline field");
                    screenshot="10-inline-interface-saved";interfaceInput("1","tab");break;
                case 15:
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*6,"Tab completion can restore the original quantities with multiplier one");
                    savedReply=session().state.get().getLong("reply");interfaceInput("9","escape");break;
                case 16:
                    require(player.openContainer instanceof ContainerInterfaceTerminal,"Escape cancels field editing without closing the terminal");
                    require(session().state.get().getLong("reply")==savedReply,"Escape cancellation does not send an edit");
                    interfaceInput("0","enter");break;
                case 17:
                    require(session().state.get().getLong("reply")==savedReply,"Invalid zero multiplier does not send or write a pattern");
                    interfaceInput("9223372036854775807","enter");break;
                case 18:
                    require(session().state.get().getString("message").equals("pattern_amount_overflow"),"Overflow is rejected by the server without writing");
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*6,"Rejected input preserves the original pattern");
                    NBTTagCompound stale=action("resize");stale.setString("token",staleToken);stale.setString("count","2");clientRequest=stale;break;
                case 19:
                    require(session().state.get().getString("message").equals("slot_changed"),"Stale edit token cannot overwrite a later edit");
                    ((ContainerInterfaceTerminal)player.openContainer).doAction(player,appeng.helpers.InventoryAction.MULTIPLY_PATTERN,0,session().state.get().getLong("interface"));
                    interfaceInput("2","enter");break;
                case 20:
                    require(session().state.get().getString("message").equals("slot_changed"),"Concurrent slot changes are rejected with the current edit token");
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*12,"Concurrent replacement is preserved");
                    NBTTagCompound reselect=action("detail");reselect.setLong("interface",session().state.get().getLong("interface"));reselect.setInteger("slot",0);clientRequest=reselect;break;
                case 21:
                    require(session().state.get().getLong("multiplier")==1,"Reselecting resets the multiplier basis to the current pattern");
                    player.inventory.setItemStack(installed.copy());
                    ((ContainerInterfaceTerminal)player.openContainer).doAction(player,appeng.helpers.InventoryAction.PICKUP_OR_SET_DOWN,1,session().state.get().getLong("interface"));break;
                case 22:
                    interfaceInput("3","");clientRequest.setInteger("selectSlot",1);break;
                case 23:
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*36,"Clicking another pattern first commits the old selection");
                    require(decode(provider.getPatterns().getStackInSlot(1)).getAEOutputs()[0].getStackSize()==baseOutput*6,"Completing an edit cannot write into the newly clicked slot");
                    require(session().state.get().getInteger("slot")==1 && session().state.get().getLong("multiplier")==1 && !session().state.get().getBoolean("error"),"Queued selection opens the new inline target after the prior edit reply");
                    mode(TerminalMode.INVENTORY);break;
                case 24:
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
                case 25:
                    require(TerminalAccess.wireless(((AEBaseContainer)player.openContainer).getTarget())!=null,"Charged wireless terminal binds and opens on same native grid");
                    mode(TerminalMode.PATTERN);break;
                case 26:
                    require(player.openContainer instanceof ContainerPatternTerm,"Wireless pattern mode opens");importRecipe();break;
                case 27:
                    require(!session().state.get().getBoolean("error"),"Wireless NEI machine import succeeds");screenshot="05-wireless-pattern";
                    mode(TerminalMode.EXPANDED);break;
                case 28:
                    require(player.openContainer instanceof ContainerPatternTermEx,"Wireless expanded mode opens");importRecipe();break;
                case 29:
                    require(!session().state.get().getBoolean("error"),"Wireless expanded machine import succeeds");mode(TerminalMode.INTERFACE);break;
                case 30:
                    require(player.openContainer instanceof ContainerInterfaceTerminal,"Wireless interface mode opens");
                    NBTTagCompound wirelessDetail=action("detail");wirelessDetail.setLong("interface",((TerminalInterfaceTracking)player.openContainer).factoryautomation$tracked().keySet().iterator().next());wirelessDetail.setInteger("slot",0);clientRequest=wirelessDetail;break;
                case 31:
                    interfaceInput("2","numpad");break;
                case 32:
                    require(decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].getStackSize()==baseOutput*72,"Wireless interface supports inline multiplier completion with keypad Enter");
                    screenshot="11-inline-wireless-interface";mode(TerminalMode.INVENTORY);break;
                case 33:
                    require(TerminalAccess.wireless(((AEBaseContainer)player.openContainer).getTarget())!=null,"Wireless inventory view opens");
                    player.closeScreen();TerminalContent.wireless.openGui(player.inventory.getCurrentItem(),world,player,null);break;
                case 34:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerMEMonitorable,"Wireless inventory view reopens after closing");
                    mode(TerminalMode.CRAFTING);break;
                case 35:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftingTerm,"Wireless returns from inventory to native crafting");
                    mode(TerminalMode.PATTERN);break;
                case 36:
                    NBTTagCompound wide=action("window");wide.setInteger("width",1440);wide.setInteger("height",900);clientRequest=wide;break;
                case 37:
                    screenshot="06-wireless-pattern-wide";mode(TerminalMode.EXPANDED);break;
                case 38:
                    screenshot="07-wireless-expanded-wide";break;
                case 39:
                    NBTTagCompound narrow=action("window");narrow.setInteger("width",960);narrow.setInteger("height",540);clientRequest=narrow;break;
                case 40:
                    screenshot="08-wireless-expanded-resized";break;
                case 41:
                    reopen(TerminalMode.EXPANDED);mode(TerminalMode.PATTERN);break;
                case 42:
                    reopen(TerminalMode.PATTERN);mode(TerminalMode.CRAFTING);break;
                case 43:
                    reopen(TerminalMode.CRAFTING);mode(TerminalMode.INTERFACE);break;
                case 44:
                    reopen(TerminalMode.INTERFACE);mode(TerminalMode.INVENTORY);break;
                case 45:
                    reopen(TerminalMode.INVENTORY);
                    player.closeScreen();player.setSneaking(true);
                    TerminalContent.wireless.onItemRightClick(player.inventory.getCurrentItem(),world,player);
                    player.setSneaking(false);
                    require(TerminalPreferences.lastMode(player)==TerminalMode.CRAFTING,"Sneak right click cycles the player's fifth page back to crafting");
                    TerminalContent.wireless.onItemRightClick(player.inventory.getCurrentItem(),world,player);break;
                case 46:
                    require(player.openContainer.getClass()==TerminalMode.CRAFTING.gui.getContainerClass(),"Wireless opens the mode selected by sneak right click");
                    mode(TerminalMode.PATTERN);break;
                case 47:
                    player.closeScreen();
                    require(tile.onPartActivate(player,net.minecraft.util.Vec3.createVectorHelper(0,.5,.5)),"Native part activation handles reopening");
                    require(player.openContainer.getClass()==TerminalMode.PATTERN.gui.getContainerClass(),"Factory part directly restores the player's last pattern page");
                    screenshot="12-remembered-pattern";break;
                case 48:
                    openCraftPlan(false);break;
                case 49:
                    require(((appeng.container.implementations.ContainerCraftConfirm)player.openContainer).getUsedBytes()>0,"Mounted factory terminal calculates a real native crafting plan");
                    clientRequest=action("planNei");break;
                case 50:
                    clientRequest=action("planReturn");break;
                case 51:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftConfirm && player.openContainer.windowId==planWindow,"NEI viewing and returning retain the live server crafting plan");
                    require(TerminalPreferences.lastMode(player)==TerminalMode.PATTERN,"Crafting-plan and NEI subpages do not replace the player's preferred terminal type");
                    openCraftPlan(true);break;
                case 52:
                    require(((appeng.container.implementations.ContainerCraftConfirm)player.openContainer).getUsedBytes()>0,"Wireless factory terminal calculates a real native crafting plan");
                    clientRequest=action("planNei");break;
                case 53:
                    clientRequest=action("planReturn");break;
                case 54:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftConfirm && player.openContainer.windowId==planWindow,"Wireless plan remains open on the server after NEI navigation");
                    clientRequest=action("importPlan");break;
                case 55:
                    require(player.openContainer instanceof ContainerPatternTerm && !session().state.get().getBoolean("error"),"GT plus clicked from plan NEI opens the player's native pattern page and imports successfully");
                    require(session().state.get().getCompoundTag("reference").getString("map").equals(RecipeMaps.maceratorRecipes.unlocalizedName),"Plan-origin import retains the server-resolved GT machine type");
                    testSharedStorage();
                    boolean stocked=true;
                    for(int i=0;i<160;i++)stocked&=tile.getProxy().getStorage().getItemInventory().injectItems(appeng.util.item.AEItemStack.create(new ItemStack(net.minecraft.init.Items.stick).setStackDisplayName(sharedQuery+" "+i)),Actionable.MODULATE,new appeng.api.networking.security.PlayerSource(player,tile))==null;
                    require(stocked,"All 160 distinct shared-view entries fit in the fixture's three storage cells");
                    clientRequest=action("sharedSearch");break;
                case 56:mode(TerminalMode.CRAFTING);break;
                case 57:mode(TerminalMode.EXPANDED);break;
                case 58:mode(TerminalMode.INVENTORY);break;
                case 59:mode(TerminalMode.INTERFACE);break;
                case 60:mode(TerminalMode.PATTERN);break;
                case 61:
                    clientRequest=action("verifyShared");break;
                case 62:
                    player.closeScreen();tile.onPartActivate(player,net.minecraft.util.Vec3.createVectorHelper(0,.5,.5));
                    clientRequest=action("verifyShared");break;
                case 63:mode(TerminalMode.CRAFTING);break;
                case 64:mode(TerminalMode.EXPANDED);break;
                case 65:mode(TerminalMode.INVENTORY);break;
                case 66:
                    testActiveViewerIsolation();clientRequest=action("verifyShared");screenshot="17-shared-inventory";break;
                case 67:
                    checkingSharedView=false;prepareDuplicateSolidifier();mode(TerminalMode.PATTERN);break;
                case 68:clientRequest=action("importDuplicate");break;
                case 69:
                    verifyDuplicateSolidifier();screenshot="18-duplicate-solidifier-pattern";mode(TerminalMode.EXPANDED);break;
                case 70:clientRequest=action("importDuplicate");break;
                case 71:
                    verifyDuplicateSolidifier();screenshot="19-duplicate-solidifier-expanded";
                    player.closeScreen();TerminalContent.wireless.onItemRightClick(player.inventory.getCurrentItem(),world,player);break;
                case 72:clientRequest=action("importDuplicate");break;
                case 73:
                    verifyDuplicateSolidifier();
                    NBTTagCompound sendDuplicate=action("send");sendDuplicate.setString("multiplier","2");clientRequest=sendDuplicate;break;
                case 74:
                    require(session().state.get().getString("message").equals("terminal_pattern_sent"),"Equivalent duplicate solidifier recipe is automatically installed into the configured solidifier (state="+session().state.get()+")");
                    ItemStack solidifierPattern=null;
                    for(int i=0;i<provider.numSlots();i++){
                        ItemStack installedPattern=provider.getPatterns().getStackInSlot(i);
                        if(installedPattern!=null && installedPattern.getTagCompound().getCompoundTag("faRecipe").getString("recipe").equals(solidifierFingerprint))solidifierPattern=installedPattern;
                    }
                    require(solidifierPattern!=null && decode(solidifierPattern).getAEInputs()[0].getStackSize()==288 && decode(solidifierPattern).getAEOutputs()[0].getStackSize()==2,"Duplicate solidifier pattern retains fluid input, output and multiplier without consuming its mold");
                    require(solidifierPattern.getTagCompound().getCompoundTag("faRecipe").getString("recipe").equals(solidifierFingerprint),"Encoded duplicate recipe preserves its server-verified origin");break;
                case 75:
                    TerminalPreferences.remember(player,TerminalMode.EXPANDED);openCraftPlan(false);break;
                case 76:workbenchRequest(false);break;
                case 77:
                    verifyWorkbench(false,false);openCraftPlan(true);break;
                case 78:workbenchRequest(true);break;
                case 79:
                    verifyWorkbench(true,true);openCraftPlan(false);break;
                case 80:workbenchRequest(true);break;
                case 81:
                    verifyWorkbench(false,true);TerminalPreferences.remember(player,TerminalMode.EXPANDED);openCraftPlan(true);break;
                case 82:workbenchRequest(false);break;
                case 83:
                    verifyWorkbench(true,false);openCraftPlan(false);break;
                case 84: {
                    NBTTagCompound invalid=action("importCrafting");invalid.setTag("inputs",new net.minecraft.nbt.NBTTagList());clientRequest=invalid;break;
                }
                case 85:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftConfirm && player.openContainer.windowId==planWindow && session().state.get().getBoolean("error"),"Invalid workbench payload leaves the live plan open");
                    NBTTagCompound impossible=action("importCrafting");net.minecraft.nbt.NBTTagList invalidGrid=new net.minecraft.nbt.NBTTagList();
                    for(int i=0;i<9;i++)invalidGrid.appendTag(i==0?new ItemStack(noRecipeItem).writeToNBT(new NBTTagCompound()):new NBTTagCompound());
                    impossible.setTag("inputs",invalidGrid);clientRequest=impossible;break;
                case 86:
                    require(player.openContainer instanceof appeng.container.implementations.ContainerCraftConfirm && player.openContainer.windowId==planWindow && session().state.get().getBoolean("error"),"Unregistered workbench recipe is rejected before replacing the plan");
                    open(TerminalMode.PATTERN);break;
                case 87:
                    require(((ContainerPatternTerm)player.openContainer).getPatternTerminal().getAEInventoryByName(StorageName.CRAFTING_INPUT).getAEStackInSlot(0).getItemStackForNEI().getItem()==net.minecraft.init.Items.iron_ingot,"Rejected workbench requests preserve the previous pattern draft");break;
                case 88:
                    player.closeScreen();player.setPositionAndUpdate(-3,80,2.5);clientRequest=action("world");break;
                case 89:
                    testRemoval();finish(null);break;
                case 100:openOptionalOutputPattern();break;
                case 101: {
                    NBTTagCompound tag=RecipeReference.of(RecipeMaps.cannerRecipes,optionalOutputRecipe);tag.setString("action","import");clientRequest=tag;break;
                }
                case 102: {
                    require(!session().state.get().getBoolean("error"),"Bucket draining recipe imports into "+optionalOutputLabel());
                    appeng.tile.inventory.IAEStackInventory out=((ContainerPatternTerm)player.openContainer).getPatternTerminal().getAEInventoryByName(StorageName.CRAFTING_OUTPUT);
                    require(out.getAEStackInSlot(0) instanceof appeng.api.storage.data.IAEItemStack && out.getAEStackInSlot(1) instanceof appeng.api.storage.data.IAEFluidStack,"Native import initially includes both bucket and fluid");
                    out.putAEStackInSlot(0,null);saveOptionalOutputDraft();
                    optionalOutputBlanks=blankCount();sendOptionalOutput();break;
                }
                case 103: {
                    require(session().state.get().getString("message").equals("terminal_pattern_sent"),"Removing bucket output allows automatic send: "+optionalOutputLabel()+" (state="+session().state.get()+")");
                    installed=provider.getPatterns().getStackInSlot(0).copy();
                    ICraftingPatternDetails details=decode(installed);
                    require(!details.isCraftable() && details.getAEOutputs().length==1 && details.getAEOutputs()[0] instanceof appeng.api.storage.data.IAEFluidStack,"Installed native processing pattern contains only the retained fluid");
                    require(details.getAEOutputs()[0].getStackSize()==64000 && ((appeng.api.storage.data.IAEFluidStack)details.getAEOutputs()[0]).getFluidStack().isFluidEqual(new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER,1000)),"Retained fluid preserves its identity and 64x quantity");
                    require(details.getCondensedAEInputs().length==1 && details.getCondensedAEInputs()[0].getStackSize()==64 && details.getCondensedAEInputs()[0].getItemStackForNEI().getItem()==net.minecraft.init.Items.water_bucket,"Filled bucket input is preserved and scaled to 64");
                    require(installed.getTagCompound().getCompoundTag("faRecipe").getString("recipe").equals(RecipeReference.fingerprint(optionalOutputRecipe)),"Omitting an output preserves server-verified canner provenance");
                    require(blankCount()==optionalOutputBlanks-1,"Successful send consumes exactly one blank pattern");
                    screenshot="21-optional-outputs-"+optionalOutputLabel();sendOptionalOutput();break;
                }
                case 104: {
                    require(session().state.get().getString("message").equals("terminal_pattern_existing") && blankCount()==optionalOutputBlanks-1,"Repeating the same fluid-only send reuses its installed pattern");
                    appeng.tile.inventory.IAEStackInventory out=((ContainerPatternTerm)player.openContainer).getPatternTerminal().getAEInventoryByName(StorageName.CRAFTING_OUTPUT);
                    for(int i=0;i<out.getSizeInventory();i++)out.putAEStackInSlot(i,null);
                    saveOptionalOutputDraft();sendOptionalOutput();break;
                }
                case 105: {
                    verifyOptionalOutputRejected("Empty output draft");
                    ((ContainerPatternTerm)player.openContainer).getPatternTerminal().getAEInventoryByName(StorageName.CRAFTING_OUTPUT).putAEStackInSlot(0,appeng.util.item.AEItemStack.create(new ItemStack(noRecipeItem)));
                    saveOptionalOutputDraft();sendOptionalOutput();break;
                }
                case 106:
                    verifyOptionalOutputRejected("Unrelated output draft");
                    require(((ContainerPatternTerm)player.openContainer).getPatternTerminal().getAEInventoryByName(StorageName.CRAFTING_OUTPUT).getAEStackInSlot(0).getItemStackForNEI().getItem()==noRecipeItem,"Rejected send retains the editable draft");
                    if(++optionalOutputCase<4){openOptionalOutputPattern();phase=101;}else finish(null);break;
                default:throw new AssertionError("Unexpected phase");
            }
        }catch(Throwable failure){finish(failure);}
    }
    private void openImportScreen(Minecraft mc) throws Exception {
        boolean duplicate=clientRequest.getString("action").equals("importDuplicate");
        boolean optional=clientRequest.getString("map").equals(RecipeMaps.cannerRecipes.unlocalizedName);
        gregtech.nei.GTNEIDefaultHandler handler=new gregtech.nei.GTNEIDefaultHandler((duplicate?RecipeMaps.fluidSolidifierRecipes:optional?RecipeMaps.cannerRecipes:RecipeMaps.maceratorRecipes).getDefaultRecipeCategory());
        handler.arecipes.add(handler.new CachedDefaultRecipe(duplicate?solidifierDuplicates.get((phase-69)/2):optional?optionalOutputRecipe:recipe));
        importTarget=(net.minecraft.client.gui.inventory.GuiContainer)mc.currentScreen;
        ArrayList<codechicken.nei.recipe.ICraftingHandler> handlers=new ArrayList<>();handlers.add(handler);
        java.lang.reflect.Constructor<codechicken.nei.recipe.GuiCraftingRecipe> constructor=codechicken.nei.recipe.GuiCraftingRecipe.class.getDeclaredConstructor(ArrayList.class);constructor.setAccessible(true);
        importScreen=constructor.newInstance(handlers);importFrames=0;mc.displayGuiScreen(importScreen);
    }
    private ItemStack[] workbenchGrid(boolean shapeless){
        ItemStack[] grid=new ItemStack[9];grid[0]=new ItemStack(net.minecraft.init.Items.iron_ingot);
        // GTNH removes some vanilla ingredient combinations during startup. Keep this fixture unique.
        grid[shapeless?1:8]=new ItemStack(shapeless?noRecipeItem:net.minecraft.init.Items.stick);return grid;
    }
    private void prepareOptionalOutputFixture(){
        optionalOutputRecipe=gregtech.api.enums.GTValues.RA.stdBuilder().itemInputs(new ItemStack(net.minecraft.init.Items.water_bucket)).itemOutputs(new ItemStack(net.minecraft.init.Items.bucket)).fluidOutputs(new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER,1000)).duration(16).eut(1).nbtSensitive().noBuffer().addTo(RecipeMaps.cannerRecipes).iterator().next();
        world.setBlockToAir(0,80,1);world.setBlock(0,80,1,com.glodblock.github.loader.ItemAndBlockHolder.INTERFACE,0,3);
        provider=(IInterfaceViewable)world.getTileEntity(0,80,1);((IGridProxyable)provider).getProxy().setOwner(player);
        int machineId=-1;
        for(int i=1;i<GregTechAPI.METATILEENTITIES.length;i++)if(GregTechAPI.METATILEENTITIES[i] instanceof MTEBasicMachine){
            MTEBasicMachine machine=(MTEBasicMachine)GregTechAPI.METATILEENTITIES[i];
            if(machine.getRecipeMap()==RecipeMaps.cannerRecipes && machine.mTier==5){machineId=i;break;}
        }
        require(machineId>0,"Pinned registered fluid canner available");
        world.setBlockToAir(0,80,2);world.setBlock(0,80,2,GregTechAPI.sBlockMachines,0,3);
        BaseMetaTileEntity gt=(BaseMetaTileEntity)world.getTileEntity(0,80,2);gt.setInitialValuesAsNBT(null,(short)machineId);gt.setFrontFacing(ForgeDirection.SOUTH);gt.setOwnerUuid(player.getUniqueID());
        ItemStack wireless=new ItemStack(TerminalContent.wireless);wireless.setTagCompound(new NBTTagCompound());
        TerminalContent.wireless.setEncryptionKey(wireless,Long.toString(security.getSecurityKey()),"Optional output fixture");TerminalContent.wireless.injectAEPower(wireless,1000000);
        player.inventory.currentItem=0;player.inventory.setInventorySlotContents(0,wireless);player.inventoryContainer.detectAndSendChanges();
    }
    private String optionalOutputLabel(){return (optionalOutputCase<2?"part":"wireless")+(optionalOutputCase%2==0?"-pattern":"-expanded");}
    private void openOptionalOutputPattern(){
        for(int i=0;i<provider.numSlots();i++)provider.getPatterns().setInventorySlotContents(i,null);
        player.closeScreen();TerminalMode mode=optionalOutputCase%2==0?TerminalMode.PATTERN:TerminalMode.EXPANDED;
        TerminalPreferences.remember(player,mode);
        if(optionalOutputCase<2)open(mode);else TerminalContent.wireless.onItemRightClick(player.inventory.getCurrentItem(),world,player);
        require(player.openContainer.getClass()==mode.gui.getContainerClass(),"Optional output scenario opens "+optionalOutputLabel());
    }
    private void saveOptionalOutputDraft(){
        ContainerPatternTerm pattern=(ContainerPatternTerm)player.openContainer;pattern.getPatternTerminal().saveAEStackInv();pattern.outputsSync.markDirty();
    }
    private long blankCount() throws appeng.me.GridAccessException {
        appeng.api.storage.data.IAEItemStack blank=tile.getProxy().getStorage().getItemInventory().getStorageList().findPrecise(IPatternTerminal.createBlankPattern());return blank==null?0:blank.getStackSize();
    }
    private void sendOptionalOutput(){clientRequest=action("send");clientRequest.setString("multiplier","64");}
    private void verifyOptionalOutputRejected(String kind) throws appeng.me.GridAccessException {
        require(session().state.get().getBoolean("error") && session().state.get().getString("message").equals("recipe_output_changed"),kind+" is rejected: "+optionalOutputLabel());
        require(blankCount()==optionalOutputBlanks-1 && ItemStack.areItemStacksEqual(installed,provider.getPatterns().getStackInSlot(0)),"Rejected send preserves blanks and installed pattern");
    }
    private void workbenchRequest(boolean shapeless){
        clientRequest=action("importWorkbench");clientRequest.setBoolean("shapeless",shapeless);
    }
    private void verifyWorkbench(boolean wireless,boolean shapeless){
        require(player.openContainer.getClass()==ContainerPatternTerm.class && !session().state.get().getBoolean("error"),"Workbench import opens ordinary native pattern page even after expanded preference");
        ContainerPatternTerm pattern=(ContainerPatternTerm)player.openContainer;IPatternTerminal terminal=pattern.getPatternTerminal();
        require((TerminalAccess.wireless(pattern.getTarget())!=null)==wireless,"Workbench import preserves thin/wireless factory target");
        require(pattern.isCraftingMode() && terminal.isCraftingRecipe(),"Workbench import enables native crafting mode");
        require(!session().state.get().getCompoundTag("reference").hasKey("recipe"),"Workbench import clears previous machine origin");
        ItemStack[] expectedGrid=workbenchGrid(shapeless);
        for(int i=0;i<9;i++){
            appeng.api.storage.data.IAEStack<?> actual=terminal.getAEInventoryByName(StorageName.CRAFTING_INPUT).getAEStackInSlot(i);
            require(expectedGrid[i]==null?actual==null:actual!=null && actual.getStackSize()==1 && actual.getItemStackForNEI().getItem()==expectedGrid[i].getItem(),"Workbench shape, gaps and unit quantities preserved at slot "+i);
        }
        net.minecraft.inventory.IInventory patterns=terminal.getInventoryByName(StorageName.CRAFTING_PATTERN.getName());
        patterns.setInventorySlotContents(1,null);patterns.setInventorySlotContents(0,IPatternTerminal.createBlankPattern().getItemStack());
        pattern.encode();ItemStack encoded=patterns.getStackInSlot(1);
        require(encoded!=null && decode(encoded).isCraftable(),"Imported workbench draft encodes as a real crafting pattern");
        require(decode(encoded).getAEOutputs()[0].getItemStackForNEI().getItem()==(shapeless?shapelessResult:shapedResult) && decode(encoded).getAEOutputs()[0].getStackSize()==(shapeless?3:2),"Encoded workbench output is recalculated from the server recipe");
        require(!encoded.getTagCompound().hasKey("faRecipe"),"Crafting pattern has no stale GT machine provenance");
        patterns.setInventorySlotContents(1,null);
        screenshot="20-workbench-"+(wireless?"wireless":"part")+(shapeless?"-shapeless":"-shaped");
    }
    private void findDuplicateSolidifier() throws Exception {
        ItemStack goal=gregtech.api.util.GTOreDictUnificator.get(gregtech.api.enums.OrePrefixes.stickLong,gregtech.api.enums.Materials.Tin,1);
        for(GTRecipe candidate:RecipeMaps.fluidSolidifierRecipes.getAllRecipes())if(candidate.mEnabled && !candidate.mFakeRecipe && candidate.mOutputs.length==1 && dev.gtnh.factoryautomation.ae.pattern.PatternRecipe.same(candidate.mOutputs[0],goal) && candidate.mFluidInputs.length==1 && candidate.mFluidInputs[0].amount==144 && candidate.mEUt==120 && candidate.mDuration==300){
            if(solidifierFingerprint==null)solidifierFingerprint=RecipeReference.fingerprint(candidate);
            if(solidifierFingerprint.equals(RecipeReference.fingerprint(candidate)))solidifierDuplicates.add(candidate);
        }
        require(solidifierDuplicates.size()==3,"Pinned registry reproduces all three identical long tin rod solidifier recipes (count="+solidifierDuplicates.size()+")");
        for(GTRecipe duplicate:solidifierDuplicates){
            require(RecipeReference.resolve(RecipeReference.of(RecipeMaps.fluidSolidifierRecipes,duplicate)).map==RecipeMaps.fluidSolidifierRecipes,"Each actual duplicate resolves to the registered fluid solidifier map");
            report.add("INFO Duplicate registration owners="+duplicate.owners+", class="+duplicate.getClass().getName());
        }
    }
    private void prepareDuplicateSolidifier() {
        List<ItemStack> previousPatterns=new ArrayList<>();
        for(int i=0;i<provider.numSlots();i++){
            ItemStack pattern=provider.getPatterns().getStackInSlot(i);previousPatterns.add(pattern==null?null:pattern.copy());
        }
        // The earlier macerator fixture uses an item-only interface. Solidifier patterns need fluid support.
        world.setBlockToAir(0,80,1);world.setBlock(0,80,1,com.glodblock.github.loader.ItemAndBlockHolder.INTERFACE,0,3);
        provider=(IInterfaceViewable)world.getTileEntity(0,80,1);((IGridProxyable)provider).getProxy().setOwner(player);
        for(int i=0;i<previousPatterns.size();i++)provider.getPatterns().setInventorySlotContents(i,previousPatterns.get(i));
        require(java.util.Arrays.stream(provider.getSupportedStackTypes()).anyMatch(type->type==appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE),"Solidifier fixture uses a real fluid-capable AE interface");
        int machineId=-1;
        for(int i=1;i<GregTechAPI.METATILEENTITIES.length;i++)if(GregTechAPI.METATILEENTITIES[i] instanceof MTEBasicMachine){
            MTEBasicMachine machine=(MTEBasicMachine)GregTechAPI.METATILEENTITIES[i];
            if(machine.getRecipeMap()==RecipeMaps.fluidSolidifierRecipes && machine.mTier==5){machineId=i;break;}
        }
        require(machineId>0,"Pinned registered fluid solidifier available");
        world.setBlockToAir(0,80,2);world.setBlock(0,80,2,GregTechAPI.sBlockMachines,0,3);
        BaseMetaTileEntity gt=(BaseMetaTileEntity)world.getTileEntity(0,80,2);gt.setInitialValuesAsNBT(null,(short)machineId);gt.setFrontFacing(ForgeDirection.SOUTH);gt.setOwnerUuid(player.getUniqueID());
        MTEBasicMachine machine=(MTEBasicMachine)gt.getMetaTileEntity();
        machine.setInventorySlotContents(machine.getInputSlot(),gregtech.api.enums.ItemList.Shape_Mold_Rod_Long.get(1));
    }
    private void verifyDuplicateSolidifier(){
        require(player.openContainer instanceof ContainerPatternTerm && !session().state.get().getBoolean("error"),"Actual NEI plus imports an equivalent duplicate into "+player.openContainer.getClass().getSimpleName());
        NBTTagCompound reference=session().state.get().getCompoundTag("reference");
        require(reference.getString("recipe").equals(solidifierFingerprint) && reference.getString("map").equals(RecipeMaps.fluidSolidifierRecipes.unlocalizedName),"Imported duplicate keeps its fluid solidifier identity");
        require(reference.getTagList("catalysts",10).tagCount()==1 && reference.getInteger("eut")==120 && reference.getInteger("duration")==300,"Imported duplicate retains the long-rod mold, voltage and duration");
        IPatternTerminal terminal=((ContainerPatternTerm)player.openContainer).getPatternTerminal();
        appeng.api.storage.data.IAEStack<?> input=terminal.getAEInventoryByName(StorageName.CRAFTING_INPUT).getAEStackInSlot(0);
        require(input instanceof appeng.api.storage.data.IAEFluidStack && input.getStackSize()==144 && terminal.getAEInventoryByName(StorageName.CRAFTING_OUTPUT).getAEStackInSlot(0).getStackSize()==1,"Duplicate import writes 144mB fluid and one long tin rod into the editable ghost slots");
    }
    private void verifySharedView(Minecraft mc) throws Exception {
        boolean interfaces=mc.currentScreen instanceof appeng.client.gui.implementations.GuiInterfaceTerminal;
        appeng.client.gui.widgets.MEGuiTextField search=(appeng.client.gui.widgets.MEGuiTextField)field(mc.currentScreen,interfaces?"searchFieldOutputs":"searchField");
        require(search.getText().equals(sharedQuery),"Factory pages retain one shared query: "+mc.currentScreen.getClass().getSimpleName());
        if(!interfaces){
            appeng.api.util.IConfigManager settings=((appeng.container.implementations.ContainerMEMonitorable)mc.thePlayer.openContainer).getConfigManager();
            require(settings.getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.NAME && settings.getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.ALL && settings.getSetting(appeng.api.config.Settings.SORT_DIRECTION)==appeng.api.config.SortDir.ASCENDING,"Live client's inventory view remains its own after native container synchronization");
            int scroll=((appeng.client.gui.widgets.GuiScrollbar)field(mc.currentScreen,"scrollBar")).getCurrentScroll();
            require(scroll==3,"Factory inventory pages retain the shared scroll position after network synchronization (gui="+mc.currentScreen.getClass().getSimpleName()+", scroll="+scroll+", pending="+field(mc.currentScreen,"factoryautomation$restoreScroll")+", saved="+((dev.gtnh.factoryautomation.client.TerminalViewState)field(mc.currentScreen,"factoryautomation$view")).scroll()+", clientWindow="+mc.thePlayer.openContainer.windowId+", serverWindow="+player.openContainer.windowId+")");
            require(((appeng.api.storage.data.IDisplayRepo)field(mc.currentScreen,"repo")).size()==160,"Shared query filters the same 160 actual network entries on each inventory page");
        }
    }
    private void testSharedStorage() throws Exception {
        for(TerminalMode mode:new TerminalMode[]{TerminalMode.CRAFTING,TerminalMode.PATTERN,TerminalMode.EXPANDED,TerminalMode.INVENTORY}){
            appeng.parts.reporting.AbstractPartTerminal view=(appeng.parts.reporting.AbstractPartTerminal)tile.terminal(mode);
            require(view.getTypeFilter(player)==tile.getTypeFilter(player),"Mounted factory pages share the player's item/fluid filters: "+mode);
            require(field(view.getPinsHandler(player),"pinsInv")==field(tile.getPinsHandler(player),"pinsInv"),"Mounted factory pages share the player's pinned inventory: "+mode);
            view.saveSearchString(sharedQuery,player);
            require(sharedQuery.equals(tile.getSearchString(player)),"Native search persistence is shared across factory pages: "+mode);
        }
        net.minecraftforge.common.util.FakePlayer second=net.minecraftforge.common.util.FakePlayerFactory.get(world,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-000000000088"),"OtherSearchPlayer"));
        ((appeng.parts.reporting.AbstractPartTerminal)tile.terminal(TerminalMode.PATTERN)).saveSearchString("other-player-query",second);
        require(sharedQuery.equals(tile.getSearchString(player)) && "other-player-query".equals(tile.getSearchString(second)),"Shared factory search persistence remains isolated by player");
    }
    private void testSharedInventorySettings(boolean baseline) throws Exception {
        net.minecraftforge.common.util.FakePlayer first=new net.minecraftforge.common.util.FakePlayer(world,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-000000000089"),"InventoryUserOne"));
        net.minecraftforge.common.util.FakePlayer second=new net.minecraftforge.common.util.FakePlayer(world,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-000000000090"),"InventoryUserTwo"));
        appeng.container.implementations.ContainerMEMonitorable a=new appeng.container.implementations.ContainerMEMonitorable(first.inventory,tile);
        appeng.container.implementations.ContainerMEMonitorable b=new appeng.container.implementations.ContainerMEMonitorable(second.inventory,tile);
        first.openContainer=a;second.openContainer=b;
        try {
            require(a.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.NAME,"First player starts with stable name sorting");
            new appeng.core.sync.packets.PacketValueConfig("SORT_BY","AMOUNT").serverPacketData(null,null,second);
            new appeng.core.sync.packets.PacketValueConfig("VIEW_MODE","CRAFTABLE").serverPacketData(null,null,second);
            new appeng.core.sync.packets.PacketValueConfig("SORT_DIRECTION","DESCENDING").serverPacketData(null,null,second);
            require(b.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.AMOUNT && b.getConfigManager().getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.CRAFTABLE,"Second player's native setting packets change its own inventory view");
            if(baseline){
                require(a.getConfigManager()==b.getConfigManager() && a.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.AMOUNT && a.getConfigManager().getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.CRAFTABLE,"BASELINE REPRODUCED: another player's native packets replace the first player's sorting and visible item mode on the same factory part");
                return;
            }
            require(a.getConfigManager()!=b.getConfigManager() && a.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.NAME && a.getConfigManager().getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.ALL && a.getConfigManager().getSetting(appeng.api.config.Settings.SORT_DIRECTION)==appeng.api.config.SortDir.ASCENDING,"Another player's native packets cannot reorder or refilter the first player's inventory");
            for(TerminalMode mode:new TerminalMode[]{TerminalMode.CRAFTING,TerminalMode.PATTERN,TerminalMode.EXPANDED,TerminalMode.INVENTORY}){
                appeng.api.storage.ITerminalHost host=(appeng.api.storage.ITerminalHost)tile.terminal(mode);
                appeng.container.implementations.ContainerMEMonitorable next=mode==TerminalMode.CRAFTING?new appeng.container.implementations.ContainerCraftingTerm(second.inventory,host):mode==TerminalMode.PATTERN?new ContainerPatternTerm(second.inventory,host):mode==TerminalMode.EXPANDED?new ContainerPatternTermEx(second.inventory,host):new appeng.container.implementations.ContainerMEMonitorable(second.inventory,host);
                require(next.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.AMOUNT && next.getConfigManager().getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.CRAFTABLE && next.getConfigManager().getSetting(appeng.api.config.Settings.SORT_DIRECTION)==appeng.api.config.SortDir.DESCENDING,"The same player's inventory view survives native page switches: "+mode);
                next.onContainerClosed(second);
            }
            PartFactoryTerminal other=(PartFactoryTerminal)tile.getHost().getPart(ForgeDirection.UP);
            appeng.container.implementations.ContainerMEMonitorable otherPart=new appeng.container.implementations.ContainerMEMonitorable(second.inventory,other);
            require(otherPart.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.AMOUNT,"Another mounted factory part restores the player's own sorting");otherPart.onContainerClosed(second);
            ItemStack wireless=new ItemStack(TerminalContent.wireless);wireless.setTagCompound(new NBTTagCompound());
            TerminalContent.wireless.setEncryptionKey(wireless,Long.toString(security.getSecurityKey()),"Inventory isolation fixture");
            appeng.api.storage.ITerminalHost wirelessHost=(appeng.api.storage.ITerminalHost)TerminalContent.wireless.getGuiObject(wireless,world,second,0,5,0);
            appeng.container.implementations.ContainerMEMonitorable wirelessView=new appeng.container.implementations.ContainerMEMonitorable(second.inventory,wirelessHost);
            require(wirelessView.getConfigManager().getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.CRAFTABLE && wirelessView.getConfigManager().getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.AMOUNT,"Wireless factory view restores the same player's settings");wirelessView.onContainerClosed(second);
            NBTTagCompound saved=new NBTTagCompound();second.writeToNBT(saved);
            net.minecraftforge.common.util.FakePlayer reloaded=new net.minecraftforge.common.util.FakePlayer(world,second.getGameProfile());reloaded.readFromNBT(saved);
            require(TerminalPreferences.inventoryView(reloaded).getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.AMOUNT,"Player NBT save/load preserves inventory sorting across login");
            net.minecraftforge.common.util.FakePlayer respawned=new net.minecraftforge.common.util.FakePlayer(world,second.getGameProfile());respawned.clonePlayer(reloaded,false);
            require(TerminalPreferences.inventoryView(respawned).getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.CRAFTABLE,"Forge respawn cloning preserves the player's inventory view");
            appeng.parts.reporting.PartTerminal normal=(appeng.parts.reporting.PartTerminal)tile.getHost().getPart(ForgeDirection.NORTH);
            require(normal!=null,"Ordinary AE terminal fixture remains mounted beside the factory part");
            appeng.container.implementations.ContainerMEMonitorable nativeView=new appeng.container.implementations.ContainerMEMonitorable(second.inventory,normal);require(nativeView.getConfigManager()==normal.getConfigManager(),"Ordinary AE terminals retain their native configuration source");nativeView.onContainerClosed(second);
        } finally {
            a.onContainerClosed(first);b.onContainerClosed(second);
            tile.getConfigManager().putSetting(appeng.api.config.Settings.SORT_BY,appeng.api.config.SortOrder.NAME);
            tile.getConfigManager().putSetting(appeng.api.config.Settings.VIEW_MODE,appeng.api.config.ViewItems.ALL);
            tile.getConfigManager().putSetting(appeng.api.config.Settings.SORT_DIRECTION,appeng.api.config.SortDir.ASCENDING);
        }
    }
    private void testActiveViewerIsolation() throws Exception {
        require(player.openContainer instanceof appeng.container.implementations.ContainerMEMonitorable && TerminalAccess.part(((AEBaseContainer)player.openContainer).getTarget())==tile,"Live multiplayer regression uses the active client's mounted factory inventory");
        net.minecraftforge.common.util.FakePlayer second=new net.minecraftforge.common.util.FakePlayer(world,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-000000000091"),"ConcurrentViewer"));
        appeng.container.implementations.ContainerMEMonitorable other=new ContainerPatternTerm(second.inventory,(appeng.api.storage.ITerminalHost)tile.terminal(TerminalMode.PATTERN));second.openContainer=other;
        try {
            for(int i=0;i<8;i++){
                new appeng.core.sync.packets.PacketValueConfig("SORT_BY",i%2==0?"MOD":"AMOUNT").serverPacketData(null,null,second);
                new appeng.core.sync.packets.PacketValueConfig("VIEW_MODE",i%2==0?"ALL":"CRAFTABLE").serverPacketData(null,null,second);
                other.saveSearchString("other-player-"+i);
            }
            appeng.api.util.IConfigManager own=((appeng.container.implementations.ContainerMEMonitorable)player.openContainer).getConfigManager();
            require(own.getSetting(appeng.api.config.Settings.SORT_BY)==appeng.api.config.SortOrder.NAME && own.getSetting(appeng.api.config.Settings.VIEW_MODE)==appeng.api.config.ViewItems.ALL && sharedQuery.equals(tile.getSearchString(player)),"Repeated native sorting, display and search changes by another viewer leave the active player's state intact");
        } finally {other.onContainerClosed(second);}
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
        TileDrive drive=(TileDrive)ae(AEApi.instance().definitions().blocks().drive(),2,80,0);
        for(int i=0;i<3;i++)drive.setInventorySlotContents(i,AEApi.instance().definitions().items().cell64k().maybeStack(1).get());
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
        findDuplicateSolidifier();
    }
    private net.minecraft.tileentity.TileEntity ae(IBlockDefinition definition,int x,int y,int z){
        ItemStack stack=definition.maybeStack(1).get();world.setBlock(x,y,z,Block.getBlockFromItem(stack.getItem()),stack.getItemDamage(),3);
        net.minecraft.tileentity.TileEntity result=world.getTileEntity(x,y,z);if(result instanceof IGridProxyable)((IGridProxyable)result).getProxy().setOwner(player);return result;
    }
    private void open(TerminalMode mode){Platform.openGUI(player,tile.getTile(),tile.getSide(),mode.gui);}
    private void openCraftPlan(boolean wireless){
        player.closeScreen();
        if(wireless){TerminalContent.wireless.openGui(player.inventory.getCurrentItem(),world,player,null);Platform.openGUI(player,null,null,appeng.core.sync.GuiBridge.GUI_CRAFTING_CONFIRM,0);}
        else Platform.openGUI(player,tile.getTile(),tile.getSide(),appeng.core.sync.GuiBridge.GUI_CRAFTING_CONFIRM);
        require(player.openContainer instanceof appeng.container.implementations.ContainerCraftConfirm,"Native factory crafting confirmation container opens");
        appeng.container.implementations.ContainerCraftConfirm confirm=(appeng.container.implementations.ContainerCraftConfirm)player.openContainer;
        appeng.api.storage.data.IAEStack<?> requested=decode(provider.getPatterns().getStackInSlot(0)).getAEOutputs()[0].copy().setStackSize(baseOutput);
        confirm.setItemToCraft(requested);
        appeng.api.networking.crafting.ICraftingGrid crafting=tile.getGridNode().getGrid().getCache(appeng.api.networking.crafting.ICraftingGrid.class);
        confirm.setJob(crafting.beginCraftingJob(world,confirm.getGrid(),new appeng.api.networking.security.PlayerSource(player,tile),requested,null));
        planWindow=confirm.windowId;
    }
    private void testPlanNei(Minecraft mc) throws Exception {
        planScreen=(appeng.client.gui.implementations.GuiCraftConfirm)mc.currentScreen;
        require(!((List<?>)field(planScreen,"visual")).isEmpty(),"Real crafting-plan item updates reach the client");
        List<appeng.api.storage.data.IAEStack<?>> fixtures=new ArrayList<>();
        for(int i=0;i<16;i++)fixtures.add(appeng.util.item.AEItemStack.create(new ItemStack(net.minecraft.init.Blocks.wool,1,i)).setStackSize(100+i));
        fixtures.add(appeng.util.item.AEItemStack.create(new ItemStack(net.minecraft.init.Items.iron_ingot)).setStackSize(2048));
        fixtures.add(appeng.util.item.AEItemStack.create(new ItemStack(noRecipeItem)).setStackSize(99));
        fixtures.add(appeng.util.item.AEFluidStack.create(new net.minecraftforge.fluids.FluidStack(net.minecraftforge.fluids.FluidRegistry.WATER,1234)));
        planScreen.postUpdate(fixtures,(byte)2);
        List<?> visible=(List<?>)field(planScreen,"filteredVisual");
        for(int column=0;column<3;column++){
            appeng.api.storage.data.IAEStack<?> target=null;
            for(int i=column;i<visible.size();i+=3){appeng.api.storage.data.IAEStack<?> entry=(appeng.api.storage.data.IAEStack<?>)visible.get(i);ItemStack stack=entry.getItemStackForNEI();if(stack!=null && stack.getItem()==net.minecraft.item.Item.getItemFromBlock(net.minecraft.init.Blocks.wool)){target=entry;break;}}
            require(target!=null,"Recipe fixture exists in native plan column "+column);
            openPlanEntry(mc,target,0,true);
        }
        appeng.api.storage.data.IAEStack<?> last=null;
        for(Object value:visible){appeng.api.storage.data.IAEStack<?> entry=(appeng.api.storage.data.IAEStack<?>)value;if(entry.getItemStackForNEI()!=null && entry.getItemStackForNEI().getItem()==net.minecraft.item.Item.getItemFromBlock(net.minecraft.init.Blocks.wool))last=entry;}
        openPlanEntry(mc,last,0,true);
        appeng.api.storage.data.IAEStack<?> iron=null,empty=null,water=null;
        for(Object value:visible){appeng.api.storage.data.IAEStack<?> entry=(appeng.api.storage.data.IAEStack<?>)value;ItemStack stack=entry.getItemStackForNEI();if(stack!=null && stack.getItem()==net.minecraft.init.Items.iron_ingot)iron=entry;if(stack!=null && stack.getItem()==noRecipeItem)empty=entry;if(entry instanceof appeng.api.storage.data.IAEFluidStack)water=entry;}
        openPlanEntry(mc,iron,1,true);
        openPlanEntry(mc,water,1,true);
        openPlanEntry(mc,empty,0,false);
        appeng.client.gui.widgets.MEGuiTextField search=(appeng.client.gui.widgets.MEGuiTextField)field(planScreen,"searchField");
        search.setText(new ItemStack(net.minecraft.init.Items.iron_ingot).getDisplayName());planScreen.postUpdate(java.util.Collections.emptyList(),(byte)2);
        int left=planScreen.getGuiLeft(),top=planScreen.getGuiTop();
        click(mc,left+9+68+5,top+22+23+5);require(mc.currentScreen==planScreen,"Empty cells in the filtered plan do not open a recipe");
        click(mc,left+8,top+22+5);require(mc.currentScreen==planScreen,"Plan margins do not open the previously hovered recipe");
        invokeGui(mc,new String[]{"mouseClicked","func_73864_a"},new Class<?>[]{int.class,int.class,int.class},left+9+5,top+22+5,2);require(mc.currentScreen==planScreen,"Middle click preserves the native plan behavior");
        openPlanEntry(mc,iron,0,true,false);
        screenshot=TerminalAccess.wireless(((AEBaseContainer)planScreen.inventorySlots).getTarget())==null?"13-block-plan-nei":"15-wireless-plan-nei";
    }
    private void openPlanEntry(Minecraft mc,appeng.api.storage.data.IAEStack<?> target,int button,boolean opens) throws Exception {openPlanEntry(mc,target,button,opens,true);}
    private void openPlanEntry(Minecraft mc,appeng.api.storage.data.IAEStack<?> target,int button,boolean opens,boolean back) throws Exception {
        require(target!=null,"Expected item or fluid exists in the native plan");
        List<?> visible=(List<?>)field(planScreen,"filteredVisual");int index=visible.indexOf(target);
        appeng.client.gui.widgets.GuiScrollbar scroll=(appeng.client.gui.widgets.GuiScrollbar)field(planScreen,"scrollbar");scroll.setCurrentScroll(index/3);
        int savedScroll=scroll.getCurrentScroll();String savedSearch=((appeng.client.gui.widgets.MEGuiTextField)field(planScreen,"searchField")).getText();long quantity=target.getStackSize();
        int x=planScreen.getGuiLeft()+9+index%3*68+56,y=planScreen.getGuiTop()+22+(index/3-savedScroll)*23+8;
        invokeGui(mc,new String[]{"mouseClicked","func_73864_a"},new Class<?>[]{int.class,int.class,int.class},x,y,button);
        require(opens ? (button==0?mc.currentScreen instanceof codechicken.nei.recipe.GuiCraftingRecipe:mc.currentScreen instanceof codechicken.nei.recipe.GuiUsageRecipe) : mc.currentScreen==planScreen,"Native plan click opens the requested NEI view only when recipes exist (button="+button+", scroll="+savedScroll+")");
        require(target.getStackSize()==quantity,"NEI lookup does not mutate the plan's item/fluid quantity");
        if(opens){require(((codechicken.nei.recipe.GuiRecipe<?>)mc.currentScreen).firstGui==planScreen,"NEI recipe history retains the original factory crafting plan");if(back){key(mc,(char)27,org.lwjgl.input.Keyboard.KEY_ESCAPE);require(mc.currentScreen==planScreen,"NEI Escape returns to the same plan instance");require(((appeng.client.gui.widgets.MEGuiTextField)field(planScreen,"searchField")).getText().equals(savedSearch) && scroll.getCurrentScroll()==savedScroll,"NEI return preserves the plan's filter and scroll position");}}
    }
    private void testPlayerPreferences(){
        com.mojang.authlib.GameProfile firstProfile=new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-000000000074"),"TerminalUserOne");
        net.minecraftforge.common.util.FakePlayer first=new net.minecraftforge.common.util.FakePlayer(world,firstProfile);
        net.minecraftforge.common.util.FakePlayer second=new net.minecraftforge.common.util.FakePlayer(world,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-000000000075"),"TerminalUserTwo"));
        require(TerminalPreferences.lastMode(first)==TerminalMode.CRAFTING,"A player without a preference defaults to crafting");
        TerminalPreferences.remember(first,TerminalMode.PATTERN);
        require(TerminalPreferences.lastMode(second)==TerminalMode.CRAFTING,"Another player does not inherit the first player's terminal page");
        TerminalPreferences.remember(second,TerminalMode.INTERFACE);
        require(TerminalPreferences.lastMode(first)==TerminalMode.PATTERN && TerminalPreferences.lastMode(second)==TerminalMode.INTERFACE,"Different players retain independent terminal choices");
        NBTTagCompound saved=new NBTTagCompound();first.writeToNBT(saved);
        net.minecraftforge.common.util.FakePlayer reloaded=new net.minecraftforge.common.util.FakePlayer(world,firstProfile);reloaded.readFromNBT(saved);
        require(TerminalPreferences.lastMode(reloaded)==TerminalMode.PATTERN,"Native player NBT save/load preserves the terminal page across login");
        net.minecraftforge.common.util.FakePlayer respawned=new net.minecraftforge.common.util.FakePlayer(world,firstProfile);respawned.clonePlayer(reloaded,false);
        require(TerminalPreferences.lastMode(respawned)==TerminalMode.PATTERN,"Forge death/respawn cloning preserves the player's terminal page");
        second.getEntityData().getCompoundTag(net.minecraft.entity.player.EntityPlayer.PERSISTED_NBT_TAG).setString("factoryautomation.lastTerminalMode","REMOVED_MODE");
        require(TerminalPreferences.lastMode(second)==TerminalMode.CRAFTING,"An unknown saved terminal mode safely defaults to crafting");
        require(TerminalPreferences.lastMode(player)==TerminalMode.CRAFTING,"Other players' saved choices do not change the active player's preference");
    }
    private void reopen(TerminalMode mode){
        require(TerminalPreferences.lastMode(player)==mode,"The real native page switch remembers the player's mode: "+mode);
        player.closeScreen();tile.onPartActivate(player,net.minecraft.util.Vec3.createVectorHelper(0,.5,.5));
        require(player.openContainer.getClass()==mode.gui.getContainerClass(),"Native mounted-part activation restores "+mode);
        player.closeScreen();PartFactoryTerminal other=(PartFactoryTerminal)tile.getHost().getPart(ForgeDirection.UP);other.onPartActivate(player,net.minecraft.util.Vec3.createVectorHelper(.5,1,.5));
        require(player.openContainer.getClass()==mode.gui.getContainerClass() && TerminalAccess.part(((AEBaseContainer)player.openContainer).getTarget())==other,"Another factory part restores the same player's choice on its own mounted face: "+mode);
        player.closeScreen();ItemStack stack=player.inventory.getCurrentItem();
        stack.getTagCompound().setInteger("mode",mode==TerminalMode.INTERFACE?0:3);stack.getTagCompound().setBoolean("faInventory",mode!=TerminalMode.INVENTORY);
        TerminalContent.wireless.onItemRightClick(stack,world,player);
        require(player.openContainer.getClass()==mode.gui.getContainerClass() && TerminalAccess.wireless(((AEBaseContainer)player.openContainer).getTarget())==stack,"Wireless right click restores the player's choice despite another mode on the item: "+mode);
    }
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
    private void interfaceInput(String count,String finish){
        NBTTagCompound input=action("interfaceInput");if(count!=null)input.setString("count",count);input.setString("finish",finish);clientRequest=input;
    }
    private void selectInterface(Minecraft mc,long id,int slot) throws Exception {
        Object master=field(mc.currentScreen,"masterList");
        Object entry=((Map<?,?>)field(master,"list")).get(id);
        require(entry!=null,"Selected native interface entry exists");
        int rowSize=(Integer)field(entry,"rowSize"),dy=(Integer)field(entry,"dispY");
        require(dy>=0 && ((net.minecraft.inventory.IInventory)field(entry,"inv")).getStackInSlot(slot)!=null,"Selected pattern is visible in the native interface list");
        Object controls=((TerminalScreen)mc.currentScreen).factoryautomation$panel();
        click(mc,(Integer)field(controls,"left")+10+174-rowSize*18+slot%rowSize*18+2,(Integer)field(controls,"top")+52+dy+slot/rowSize*18+2);
        require(mc.currentScreen instanceof appeng.client.gui.implementations.GuiInterfaceTerminal,"Selecting a pattern stays on the native interface screen");
    }
    private void click(Minecraft mc,int x,int y) throws Exception {
        invokeGui(mc,new String[]{"mouseClicked","func_73864_a"},new Class<?>[]{int.class,int.class,int.class},x,y,0);
    }
    private void key(Minecraft mc,char typed,int key) throws Exception {
        // Pinned lwjgl3ify redirects normal text insertion to its separate GLFW text callback buffer.
        if(typed>='0' && typed<='9')((StringBuilder)Class.forName("me.eigenraven.lwjgl3ify.client.TextFieldHandler").getField("textBuffer").get(null)).append(typed);
        invokeGui(mc,new String[]{"keyTyped","func_73869_a"},new Class<?>[]{char.class,int.class},typed,key);
    }
    private void invokeGui(Minecraft mc,String[] names,Class<?>[] types,Object... args) throws Exception {
        for(Class<?> type=mc.currentScreen.getClass();type!=null;type=type.getSuperclass())for(String name:names){
            try{java.lang.reflect.Method method=type.getDeclaredMethod(name,types);method.setAccessible(true);method.invoke(mc.currentScreen,args);return;}catch(NoSuchMethodException ignored){}
        }
        throw new NoSuchMethodException(names[0]);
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
        if(mc.currentScreen instanceof appeng.client.gui.implementations.GuiInterfaceTerminal){
            net.minecraft.client.gui.GuiTextField input=(net.minecraft.client.gui.GuiTextField)field(controls,"interfaceMultiplier");
            if(input!=null){
                int left=(Integer)field(controls,"left");
                require(input.xPosition>=left+129 && input.xPosition+input.width<=left+200 && input.yPosition>=top+12 && input.yPosition+input.height<=top+28,"Inline multiplier fits the unused upper-right header space");
                require(buttons.stream().allMatch(b->b instanceof dev.gtnh.factoryautomation.client.TerminalModeButton || b instanceof appeng.client.gui.widgets.GuiImgButton || b instanceof appeng.client.gui.widgets.GuiTabButton || b instanceof com.glodblock.github.client.gui.GuiFCImgButton),"Interface editing adds no Apply button");
            }
        }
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
