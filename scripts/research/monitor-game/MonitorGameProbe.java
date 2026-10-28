package dev.gtnh.monitorprobe;

import java.lang.reflect.Field;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.monitor.GuiMonitor;
import dev.gtnh.factoryautomation.monitor.MachineLocation;
import dev.gtnh.factoryautomation.monitor.MonitorContainer;
import dev.gtnh.factoryautomation.monitor.MonitorBlock;
import dev.gtnh.factoryautomation.monitor.MonitorData;
import dev.gtnh.factoryautomation.monitor.MonitorItem;
import dev.gtnh.factoryautomation.monitor.MonitorQuery;
import dev.gtnh.factoryautomation.monitor.MonitorResource;
import dev.gtnh.factoryautomation.monitor.MonitorRuntime;
import dev.gtnh.factoryautomation.monitor.MonitorTileIdentity;
import dev.gtnh.factoryautomation.monitor.ProductionContext;
import dev.gtnh.factoryautomation.monitor.ProductionLedger;
import dev.gtnh.factoryautomation.monitor.TileMonitor;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineBronze;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SingleRecipeCheck;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.ParallelHelper;

/** Runs the reobfuscated release with the pinned full modpack, in a new disposable world only. */
@Mod(modid = "machinemonitorprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class MonitorGameProbe {
    private final Path output = Paths.get(System.getProperty("monitor.probe.output"));
    private final List<String> report = new ArrayList<>();
    private boolean ready, launched, built;
    private volatile boolean finished, requestScreen;
    private volatile int clientPhase;
    private int ticks, phase, checks, screenFrames;
    private WorldServer world;
    private EntityPlayerMP player;
    private int multiId;
    private BaseMetaTileEntity basicTile, multiTile;
    private MonitorContainer blockContainer;
    private GTRecipe recipe;
    private String scope;

    @Mod.EventHandler public void constructed(FMLConstructionEvent event) throws Exception {
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical = Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded = Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)), "Test MCLib versions match");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field field = helper.getDeclaredField("existingLibPackages"); field.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> packages = (List<String>) field.get(null);
        packages.remove("makamys.mclib"); packages.add(0, "makamys.mclib");
    }

    @Mod.EventHandler public void init(cpw.mods.fml.common.event.FMLInitializationEvent event) {
        System.out.println("[MonitorProbe] registering temporary multiblock fixture during native registration phase");
        for (int id = 31000; id < 32000; id++) if (GregTechAPI.METATILEENTITIES[id] == null) { multiId = id; break; }
        new ProbeMulti(multiId);
    }
    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        ready = true; FMLCommonHandler.instance().bus().register(this);
        System.out.println("[MonitorProbe] listening for client/server ticks");
    }

    @SubscribeEvent public void client(TickEvent.ClientTickEvent event) {
        if (!ready || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft(); mc.gameSettings.pauseOnLostFocus = false;
        try {
            if (finished) { mc.shutdown(); return; }
            if (!launched) {
                System.out.println("[MonitorProbe] launching fresh disposable world");
                launched = true;
                WorldSettings settings = new WorldSettings(78202026L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
                settings.func_82750_a("2;7;1;");
                mc.launchIntegratedServer("MachineMonitorProbe-" + System.currentTimeMillis(), "Disposable machine monitoring test", settings);
                return;
            }
            if (mc.thePlayer == null || mc.theWorld == null) return;
            if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) mc.displayGuiScreen(null);
            if (requestScreen && mc.currentScreen instanceof GuiMonitor) {
                Field snapshot = GuiMonitor.class.getDeclaredField("snapshot"); snapshot.setAccessible(true);
                NBTTagCompound data = (NBTTagCompound) snapshot.get(mc.currentScreen);
                if (data == null || data.hasKey("error")) return;
                if (clientPhase == 0) {
                    if (data.getCompoundTag("detail").hasNoTags()) {
                        if (screenFrames == -1) return;
                        Field selected = GuiMonitor.class.getDeclaredField("selected"); selected.setAccessible(true);
                        selected.set(mc.currentScreen, data.getTagList("rows", 10).getCompoundTagAt(0).getString("id"));
                        java.lang.reflect.Method send = GuiMonitor.class.getDeclaredMethod("send"); send.setAccessible(true); send.invoke(mc.currentScreen);
                        screenFrames = -1; return;
                    }
                    if (++screenFrames < 8) return;
                    require(data.getInteger("total") >= 2, "Actual native GUI receives automatic machine directory over container packets");
                    ScreenShotHelper.saveScreenshot(output.toFile(), "01-machines.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    java.lang.reflect.Method click = GuiMonitor.class.getDeclaredMethod("func_146284_a", net.minecraft.client.gui.GuiButton.class); click.setAccessible(true);
                    click.invoke(mc.currentScreen, new net.minecraft.client.gui.GuiButton(1, 0, 0, "production"));
                    clientPhase = 1; screenFrames = 0;
                } else if (clientPhase == 1 && data.getInteger("tab") == 1) {
                    if (data.getCompoundTag("detail").hasNoTags()) {
                        if (screenFrames == -1) return;
                        Field resource = GuiMonitor.class.getDeclaredField("resource"); resource.setAccessible(true);
                        resource.setInt(mc.currentScreen, data.getTagList("rows", 10).getCompoundTagAt(0).getInteger("resource"));
                        java.lang.reflect.Method send = GuiMonitor.class.getDeclaredMethod("send"); send.setAccessible(true); send.invoke(mc.currentScreen);
                        screenFrames = -1; return;
                    }
                    if (++screenFrames < 8) return;
                    require(data.getInteger("total") > 0, "Actual native statistics tab receives exact accounting rows");
                    require(data.getString("inventory").equals("uncovered"), "Native statistics explicitly marks inventory uncovered");
                    ScreenShotHelper.saveScreenshot(output.toFile(), "02-production.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    clientPhase = 2;
                } else if (clientPhase == 3 && data.getInteger("tab") == 0) {
                    if (++screenFrames < 8) return;
                    require(mc.thePlayer.getHeldItem() == null, "Placed computer client opens with an empty hand");
                    require(data.getInteger("total") >= 2, "Placed computer receives the viewer's existing machine directory");
                    ScreenShotHelper.saveScreenshot(output.toFile(), "03-block-monitor.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    clientPhase = 4;
                }
            }
        } catch (Throwable failure) { finish(failure); }
    }

    @SubscribeEvent public void server(TickEvent.ServerTickEvent event) {
        if (!ready || event.phase != TickEvent.Phase.END || finished) return;
        try {
            world = DimensionManager.getWorld(0);
            if (world == null || world.playerEntities.isEmpty() || MonitorRuntime.data() == null) return;
            player = (EntityPlayerMP) world.playerEntities.get(0);
            if (++ticks > 1800) throw new AssertionError("Probe timeout phase=" + phase + " client=" + clientPhase);
            if (!built) {
                scope = MonitorRuntime.access(player.getUniqueID());
                if (scope == null) return;
                player.setPositionAndUpdate(1, 80, 5);
                setup(); built = true;
                return;
            }
            if (phase == 0 && ticks > 20) {
                require(MonitorRuntime.data().directory.get(MonitorRuntime.location(basicTile)) != null, "Chunk set notification discovers existing initialized GT machine");
                basic(); steam(); multi(); fluids(); identity(); query(); teams();
                require(MonitorRuntime.failures() == 0, "No monitor diagnostic failures in real native execution");
                player.inventory.setInventorySlotContents(player.inventory.currentItem, new ItemStack(FactoryAutomation.machineMonitor));
                player.openGui(FactoryAutomation.instance, MonitorItem.GUI, world, 0, 0, 0);
                require(player.openContainer instanceof MonitorContainer, "Monitoring computer opens a native server container without HTTP or AE");
                requestScreen = true; phase = 1;
            } else if (phase == 1 && clientPhase == 2) {
                MonitorContainer handheld = (MonitorContainer) player.openContainer;
                int heldSlot = player.inventory.currentItem;
                player.inventory.currentItem = (heldSlot + 1) % 9;
                require(!handheld.canInteractWith(player), "Handheld monitor still requires its original held slot");
                player.inventory.currentItem = heldSlot;
                player.closeScreen();
                block();
                screenFrames = 0; clientPhase = 3; phase = 2;
            } else if (phase == 2 && clientPhase == 4) {
                player.inventory.setInventorySlotContents(player.inventory.currentItem, new ItemStack(Items.stick));
                require(blockContainer.canInteractWith(player), "Placed computer survives changing the held item");
                player.setPositionAndUpdate(20, 80, 5);
                require(!blockContainer.canInteractWith(player), "Placed computer rejects access beyond eight blocks");
                require(new dev.gtnh.factoryautomation.gui.UpgradeGuiHandler().getServerGuiElement(MonitorBlock.GUI, player, world, 1, 80, 3) == null, "Distant block GUI open is rejected by the server");
                phase = 3;
            } else if (phase == 3) {
                require(player.openContainer != blockContainer, "Vanilla closes the monitor after the viewer walks away");
                player.setPositionAndUpdate(1, 80, 5);
                FactoryAutomation.machineMonitorBlock.onBlockActivated(world, 1, 80, 3, player, 3, 0.5F, 0.5F, 0.5F);
                blockContainer = (MonitorContainer) player.openContainer;
                java.util.ArrayList<ItemStack> drops = FactoryAutomation.machineMonitorBlock.getDrops(world, 1, 80, 3, world.getBlockMetadata(1, 80, 3), 0);
                require(drops.size() == 1 && drops.get(0).getItem() == new ItemStack(FactoryAutomation.machineMonitorBlock).getItem(), "Breaking the block returns one convertible monitor block item");
                world.setBlockToAir(1, 80, 3);
                world.setBlock(1, 80, 3, FactoryAutomation.machineMonitorBlock, 2, 3);
                require(!blockContainer.canInteractWith(player), "Replacing a computer at the same coordinates invalidates its old session");
                phase = 4;
            } else if (phase == 4) {
                require(player.openContainer != blockContainer, "Vanilla closes a removed or replaced monitor session");
                MonitorData checkpoint = new MonitorData("probe");
                NBTTagCompound saved = new NBTTagCompound(); MonitorRuntime.data().writeToNBT(saved); checkpoint.readFromNBT(saved);
                require(checkpoint.ledger.scope(scope).size() == MonitorRuntime.data().ledger.scope(scope).size(), "Native save checkpoint preserves production resource history");
                require(!checkpoint.directory.get(MonitorRuntime.location(basicTile)).online, "Reloaded directory starts dormant");
                require(checkpoint.directory.get(MonitorRuntime.location(basicTile)).id.equals(MonitorRuntime.data().directory.get(MonitorRuntime.location(basicTile)).id), "Native save checkpoint retains asset identity");
                finish(null);
            }
        } catch (Throwable failure) { finish(failure); }
    }

    private void block() {
        world.setBlock(1, 79, 5, Blocks.bedrock);
        player.setPositionAndUpdate(1, 80, 5);
        InventoryCrafting crafting = new InventoryCrafting(new MonitorContainer(null), 2, 2);
        crafting.setInventorySlotContents(0, new ItemStack(FactoryAutomation.machineMonitor));
        ItemStack placed = CraftingManager.getInstance().findMatchingRecipe(crafting, world);
        require(placed != null && placed.stackSize == 1 && placed.getItem() == new ItemStack(FactoryAutomation.machineMonitorBlock).getItem(), "Native crafting converts one handheld monitor to one placed computer");
        crafting.setInventorySlotContents(0, placed.copy());
        ItemStack portable = CraftingManager.getInstance().findMatchingRecipe(crafting, world);
        require(portable != null && portable.stackSize == 1 && portable.getItem() == FactoryAutomation.machineMonitor, "Native crafting converts one placed computer back to one handheld monitor");
        world.setBlock(1, 79, 3, Blocks.bedrock);
        player.rotationYaw = 0;
        require(placed.getItem().onItemUse(placed, player, world, 1, 79, 3, 1, 0.5F, 1, 0.5F), "Native ItemBlock placement succeeds");
        TileEntity tile = world.getTileEntity(1, 80, 3);
        require(tile instanceof TileMonitor && !tile.canUpdate(), "Placed monitor creates a registered non-ticking tile");
        require(world.getBlockMetadata(1, 80, 3) == 2, "Monitor screen faces its placer");
        NBTTagCompound saved = new NBTTagCompound(); tile.writeToNBT(saved);
        require(TileEntity.createAndLoadEntity(saved) instanceof TileMonitor, "Placed monitor survives native tile NBT serialization");
        player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
        player.inventoryContainer.detectAndSendChanges();
        FactoryAutomation.machineMonitorBlock.onBlockActivated(world, 1, 80, 3, player, 3, 0.5F, 0.5F, 0.5F);
        require(player.openContainer instanceof MonitorContainer && player.openContainer.canInteractWith(player), "Right-clicking the placed computer opens a valid server container with an empty hand");
        blockContainer = (MonitorContainer) player.openContainer;
    }

    private void setup() {
        int macerator = 0, inputBus = 0, outputBus = 0;
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) {
            IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
            if (prototype instanceof MTEBasicMachine && !(prototype instanceof MTEBasicMachineBronze) && ((MTEBasicMachine) prototype).getRecipeMap() == RecipeMaps.maceratorRecipes && ((MTEBasicMachine) prototype).mTier == 1 && macerator == 0) macerator = id;
            if (prototype != null && prototype.getClass() == MTEHatchInputBus.class && inputBus == 0) inputBus = id;
            if (prototype != null && prototype.getClass() == MTEHatchOutputBus.class && outputBus == 0) outputBus = id;
        }
        require(macerator > 0 && inputBus > 0 && outputBus > 0, "Pinned native macerator and ordinary buses available");
        basicTile = gt(0, 80, 0, macerator);
        multiTile = gt(3, 80, 0, multiId);
        ProbeMulti multi = (ProbeMulti) multiTile.getMetaTileEntity();
        multi.mInputBusses.add((MTEHatchInputBus) gt(4, 80, 0, inputBus).getMetaTileEntity());
        multi.mOutputBusses.add((MTEHatchOutputBus) gt(5, 80, 0, outputBus).getMetaTileEntity());
        for (GTRecipe candidate : RecipeMaps.maceratorRecipes.getAllRecipes()) {
            if (candidate.mEnabled && !candidate.mFakeRecipe && candidate.mInputs.length == 1 && candidate.mInputs[0] != null
                && candidate.mInputs[0].stackSize > 0 && candidate.mOutputs.length == 1 && candidate.getOutputChance(0) == 10000
                && candidate.mFluidInputs.length == 0 && candidate.mFluidOutputs.length == 0 && candidate.mEUt <= 32) { recipe = candidate; break; }
        }
        require(recipe != null, "Pinned deterministic native recipe available");
        multi.recipe = recipe;
    }

    private void basic() {
        MTEBasicMachine basic = (MTEBasicMachine) basicTile.getMetaTileEntity();
        basic.mInventory[basic.getInputSlot()] = recipe.mInputs[0].copy();
        BigInteger beforeConsumed = count(recipe.mInputs[0], false), beforeProduced = count(recipe.mOutputs[0], true);
        basicTile.increaseStoredEnergyUnits(100000, true);
        require(basic.checkRecipe() == 2, "Real GT basic machine accepts native recipe");
        System.out.println("[MonitorProbe] basic=" + basic.getClass().getName() + " scope=" + scope
            + " owner=" + MonitorRuntime.owner(basicTile) + " consumed=" + count(recipe.mInputs[0], false)
            + " before=" + beforeConsumed + " expected=" + recipe.mInputs[0].stackSize
            + " input=" + basic.mInventory[basic.getInputSlot()] + " failures=" + MonitorRuntime.failures()
            + " unassigned=" + MonitorRuntime.data().ledger.unassignedEvents);
        require(count(recipe.mInputs[0], false).subtract(beforeConsumed).equals(BigInteger.valueOf(recipe.mInputs[0].stackSize)), "Actual GTRecipe input decrement recorded exactly");
        require(count(recipe.mOutputs[0], true).equals(beforeProduced), "Preparing output arrays does not count unfinished production");
        basic.mEUt = 0; basic.mProgresstime = 0; basic.mMaxProgresstime = 1;
        basicTile.disableWorking();
        basic.onPostTick(basicTile, 121);
        require(count(recipe.mOutputs[0], true).subtract(beforeProduced).equals(BigInteger.valueOf(recipe.mOutputs[0].stackSize)), "Basic completion records actual inserted output once");
        basic.onPostTick(basicTile, 122);
        require(count(recipe.mOutputs[0], true).subtract(beforeProduced).equals(BigInteger.valueOf(recipe.mOutputs[0].stackSize)), "Subsequent ticks do not repeat basic output");
    }

    private void multi() {
        ProbeMulti multi = (ProbeMulti) multiTile.getMetaTileEntity();
        multi.mInputBusses.get(0).mInventory[0] = recipe.mInputs[0].copy();
        BigInteger before = count(recipe.mInputs[0], false), outputBefore = count(recipe.mOutputs[0], true);
        require(multi.start(), "Real common multiblock recipe wrapper executes");
        require(count(recipe.mInputs[0], false).subtract(before).equals(BigInteger.valueOf(recipe.mInputs[0].stackSize)), "Common multiblock input context attributes physical bus consumption");
        require(count(recipe.mOutputs[0], true).equals(outputBefore), "Multiblock recipe preparation does not count output");
        multiTile.disableWorking(); multi.mOutputItems = new ItemStack[] { recipe.mOutputs[0].copy() };
        multi.mMaxProgresstime = 1; multi.mProgresstime = 0; multi.run();
        require(count(recipe.mOutputs[0], true).subtract(outputBefore).equals(BigInteger.valueOf(recipe.mOutputs[0].stackSize)), "Native common completion and output transaction commit record production");
        ItemStack[] outputInventory = multi.mOutputBusses.get(0).mInventory;
        boolean found = false; for (ItemStack item : outputInventory) if (item != null && item.stackSize > 0) found = true;
        require(found, "Recorded multi output really exists in the ordinary output bus");
        before = count(recipe.mInputs[0], false);
        multi.mInputBusses.get(0).mInventory[0] = recipe.mInputs[0].copy();
        try (ProductionContext ignored = ProductionContext.begin(multiTile, false)) {
            new ParallelHelper().setMachine(multi).setRecipe(recipe).setItemInputs(multi.mInputBusses.get(0).mInventory[0]).setAvailableEUt(100000).setMaxParallel(1).setConsumption(false).build();
        }
        require(count(recipe.mInputs[0], false).equals(before), "ParallelHelper simulation copies are excluded by physical identity");
        ItemStack original = recipe.mInputs[0].copy(), empty = original.copy(); empty.stackSize = 0;
        SingleRecipeCheck lock = SingleRecipeCheck.builder(RecipeMaps.maceratorRecipes).setRecipe(recipe).setBefore(new ItemStack[] { original }, new FluidStack[0]).setAfter(new ItemStack[] { empty }, new FluidStack[0]).build();
        multi.mInputBusses.get(0).mInventory[0] = recipe.mInputs[0].copy();
        try (ProductionContext ignored = ProductionContext.begin(multiTile, false)) {
            require(lock.checkRecipeInputs(true, 1, new ItemStack[] { multi.mInputBusses.get(0).mInventory[0] }, new FluidStack[0]) == 1, "Pinned locked recipe path consumes native inputs");
        }
        require(count(recipe.mInputs[0], false).subtract(before).equals(BigInteger.valueOf(recipe.mInputs[0].stackSize)), "Locked recipe input path counted independently of GTRecipe.consumeInput");
        // Filling an output completely must not count a voided completion.
        for (int i = 0; i < outputInventory.length; i++) outputInventory[i] = new ItemStack(net.minecraft.init.Blocks.bedrock, 64);
        outputBefore = count(recipe.mOutputs[0], true);
        multi.mOutputItems = new ItemStack[] { recipe.mOutputs[0].copy() }; multi.mMaxProgresstime = 1; multi.mProgresstime = 0; multi.run();
        require(count(recipe.mOutputs[0], true).equals(outputBefore), "Full output and discarded remainder do not create available production");
    }

    private void steam() {
        int steamId = 0;
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) {
            IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
            if (prototype != null && prototype.getClass().getSimpleName().equals("MTESteamMaceratorBronze")) { steamId = id; break; }
        }
        BaseMetaTileEntity tile = gt(10, 80, 0, steamId);
        MTEBasicMachine machine = (MTEBasicMachine) tile.getMetaTileEntity();
        machine.mInventory[machine.getInputSlot()] = recipe.mInputs[0].copy();
        tile.increaseStoredSteam(100000, true); tile.enableWorking();
        BigInteger before = count(recipe.mInputs[0], false);
        machine.onPostTick(tile, 600);
        require(machine.mMaxProgresstime > 0, "Native steam machine starts overridden recipe from automatic tick");
        require(count(recipe.mInputs[0], false).subtract(before).equals(BigInteger.valueOf(recipe.mInputs[0].stackSize)), "Automatic virtual recipe call counts overridden steam macerator consumption");
        tile.disableWorking(); machine.mMaxProgresstime = 0; java.util.Arrays.fill(machine.mOutputItems, null);
    }

    private void identity() {
        require(basicTile instanceof MonitorTileIdentity, "Reobfuscated persistent identity mixin applied to GT base tile");
        java.util.UUID id = ((MonitorTileIdentity) basicTile).factoryautomation$monitorIdentity();
        NBTTagCompound saved = new NBTTagCompound(); basicTile.writeToNBT(saved);
        require(saved.getString("factoryautomationMonitorId").equals(id.toString()), "Machine identity is saved in actual native tile NBT");
        BaseMetaTileEntity restored = new BaseMetaTileEntity(); restored.setWorldObj(world); restored.readFromNBT(saved);
        require(((MonitorTileIdentity) restored).factoryautomation$monitorIdentity().equals(id), "Reloading same machine location retains physical identity");
        restored.xCoord += 10;
        require(!((MonitorTileIdentity) restored).factoryautomation$monitorIdentity().equals(id), "Blueprint copying identity to another coordinate creates a new asset");
    }

    private void fluids() {
        ProbeMulti multi = (ProbeMulti) multiTile.getMetaTileEntity();
        int input = 0, output = 0;
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) {
            IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
            if (prototype != null && prototype.getClass() == MTEHatchInput.class && input == 0) input = id;
            if (prototype != null && prototype.getClass() == MTEHatchOutput.class && output == 0) output = id;
        }
        MTEHatchInput hatch = (MTEHatchInput) gt(6, 80, 0, input).getMetaTileEntity();
        MTEHatchOutput out = (MTEHatchOutput) gt(7, 80, 0, output).getMetaTileEntity();
        multi.mInputHatches.add(hatch); multi.mOutputHatches.add(out);
        FluidStack water = FluidRegistry.getFluidStack("water", 1000), steam = FluidRegistry.getFluidStack("steam", 1000);
        GTRecipe fluidRecipe = new GTRecipe(false, new ItemStack[0], new ItemStack[0], null, null, null, null, null,
            new FluidStack[] { water }, new FluidStack[] { steam }, 20, 1, 0);
        hatch.setFillableStack(water.copy());
        BigInteger before = count(MonitorResource.fluid(water), false), produced = count(MonitorResource.fluid(steam), true);
        try (ProductionContext ignored = ProductionContext.begin(multiTile, false)) {
            fluidRecipe.consumeInput(1, new FluidStack[] { hatch.getFillableStack() }, new ItemStack[0]);
        }
        require(count(MonitorResource.fluid(water), false).subtract(before).equals(BigInteger.valueOf(1000)), "Physical input hatch fluid depletion recorded in exact mB");
        multi.mOutputItems = new ItemStack[0]; multi.mOutputFluids = new FluidStack[] { steam.copy() };
        multi.mProgresstime = 0; multi.mMaxProgresstime = 1; multi.run();
        require(out.getFluidAmount() == 1000, "Native fluid completion really fills output hatch");
        require(count(MonitorResource.fluid(steam), true).subtract(produced).equals(BigInteger.valueOf(1000)), "Committed fluid transaction records exact available output once");
    }

    private void teams() {
        serverutils.lib.data.Universe universe = serverutils.lib.data.Universe.get();
        serverutils.lib.data.ForgePlayer member = universe.getPlayer(player.getUniqueID());
        serverutils.lib.data.ForgeTeam original = member.team;
        String oldScope = scope;
        require(member.team.removeMember(member), "Native ServerUtilities team removal completes");
        String personal = MonitorRuntime.access(player.getUniqueID());
        require(personal != null && personal.startsWith("p:"), "Leave event settles immediately to final personal access");
        require(MonitorRuntime.data().directory.get(MonitorRuntime.location(basicTile)).scope.equals(oldScope), "Leaving keeps existing assets with their original team");
        BaseMetaTileEntity personalMachine = gt(9, 80, 0, basicTile.getMetaTileID());
        require(MonitorRuntime.owner(personalMachine).equals(personal), "New personal machine is attributed before first discovery batch");
        serverutils.lib.data.ForgeTeam next = new serverutils.lib.data.ForgeTeam(universe, universe.generateTeamUID((short) 20000), "monitor_probe_second", serverutils.lib.data.TeamType.SERVER);
        universe.addTeam(next);
        require(next.forceAddMember(member), "Native join to a different team completes");
        scope = MonitorRuntime.access(player.getUniqueID());
        require(scope.startsWith("t:") && !scope.equals(oldScope), "Team UUID distinguishes new team access");
        require(MonitorRuntime.data().directory.get(MonitorRuntime.location(personalMachine)).scope.equals(scope), "Personal assets migrate atomically when native join operation finishes");
        require(MonitorRuntime.data().directory.get(MonitorRuntime.location(basicTile)).scope.equals(oldScope), "Switching teams cannot move old team assets");
        require(MonitorQuery.production(MonitorRuntime.data(), scope, "", false, 0, 0, -1).getInteger("total") == 0, "New team cannot read former team history");
        // Return to the original test team so the real GUI can display the verified rows.
        require(original != null, "Original persistent team identity remains available");
        original.forceAddMember(member); scope = MonitorRuntime.access(player.getUniqueID());
    }

    private void query() {
        MonitorData data = MonitorRuntime.data();
        NBTTagCompound response = MonitorQuery.machines(data, scope, "", "all", 0, "", Integer.MIN_VALUE);
        require(response.getInteger("total") >= 2, "Authorized server query returns discovered directory");
        require(MonitorQuery.machines(data, "p:unknown:other", "", "all", 0, "", Integer.MIN_VALUE).getInteger("total") == 0, "Other personal scope cannot query these machines");
        require(MonitorQuery.production(data, "p:unknown:other", "", false, 0, 0, -1).getInteger("total") == 0, "Other personal scope cannot query production history");
        require(MonitorQuery.production(data, scope, "", false, 0, 0, -1).getInteger("total") > 0, "Current scope has native real production records");
    }

    private BaseMetaTileEntity gt(int x, int y, int z, int id) {
        world.setBlock(x, y, z, GregTechAPI.sBlockMachines, 0, 3);
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        tile.setInitialValuesAsNBT(null, (short) id); tile.setFrontFacing(ForgeDirection.SOUTH); tile.setOwnerUuid(player.getUniqueID()); tile.disableWorking();
        return tile;
    }

    private BigInteger count(ItemStack item, boolean produced) {
        return count(MonitorResource.item(item), produced);
    }

    private BigInteger count(MonitorResource identity, boolean produced) {
        ProductionLedger ledger = MonitorRuntime.data().ledger;
        Integer id = null;
        for (int i = 0; i < ledger.resources.size(); i++) if (ledger.resources.get(i).equals(identity)) id = i;
        if (id == null || !ledger.scope(scope).containsKey(id)) return BigInteger.ZERO;
        ProductionLedger.Counts counts = ledger.scope(scope).get(id).total;
        return produced ? counts.produced : counts.consumed;
    }

    private synchronized void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++; report.add("PASS: " + message);
    }
    private synchronized void finish(Throwable failure) {
        if (finished) return;
        if (failure != null) { failure.printStackTrace(); report.add("FAIL: " + failure); }
        report.add("Checks=" + checks + "; full pinned GTNH client/integrated server, disposable world; no live save.");
        try { Files.createDirectories(output); Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8); }
        catch (Exception e) { e.printStackTrace(); }
        finished = true;
    }

    public static final class ProbeMulti extends MTEMultiBlockBase {
        @Override public String[] getDescription() { return new String[] { "Temporary monitor test fixture" }; }
        @Override public void onPostTick(IGregTechTileEntity tile, long tick) { }
        GTRecipe recipe;
        ProbeMulti(int id) { super(id, "monitor.probe.multi", "Monitor Probe Multi"); }
        ProbeMulti() { super("monitor.probe.multi"); }
        @Override public IMetaTileEntity newMetaEntity(IGregTechTileEntity base) { return new ProbeMulti(); }
        @Override public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color, boolean active, boolean redstone) { return new ITexture[0]; }
        @Override public boolean checkMachine(IGregTechTileEntity tile, ItemStack stack) { return true; }
        @Override public boolean isCorrectMachinePart(ItemStack stack) { return true; }
        @Override public int getMaxEfficiency(ItemStack stack) { return 10000; }
        @Override public int getDamageToComponent(ItemStack stack) { return 0; }
        @Override public boolean explodesOnComponentBreak(ItemStack stack) { return false; }
        @Override public boolean doRandomMaintenanceDamage() { return true; }
        @Override public boolean onRunningTick(ItemStack stack) { return true; }
        @Override public boolean polluteEnvironment(int amount) { return true; }
        @Override public CheckRecipeResult checkProcessing() {
            ItemStack input = mInputBusses.get(0).mInventory[0];
            recipe.consumeInput(1, new FluidStack[0], new ItemStack[] { input });
            return CheckRecipeResultRegistry.SUCCESSFUL;
        }
        boolean start() { return checkRecipe(); }
        void run() { runMachine(getBaseMetaTileEntity(), 100); }
    }
}
