package dev.gtnh.assemblyprobe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.AEApi;
import appeng.api.definitions.IBlockDefinition;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.MachineSource;
import appeng.util.Platform;
import appeng.api.storage.data.IAEStack;
import appeng.me.helpers.IGridProxyable;
import appeng.tile.storage.TileDrive;
import appeng.util.inv.MEInventoryCrafting;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEFluidStack;
import com.glodblock.github.loader.ItemAndBlockHolder;
import com.glodblock.github.util.FluidPatternDetails;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.ae.wireless.WirelessContent;
import dev.gtnh.factoryautomation.ae.wireless.WirelessHatch;
import dev.gtnh.factoryautomation.assembly.AssemblyDispatchController;
import dev.gtnh.factoryautomation.assembly.AssemblyDispatchData;
import dev.gtnh.factoryautomation.assembly.AssemblyDispatchPort;
import dev.gtnh.factoryautomation.assembly.AssemblyLedger;
import dev.gtnh.factoryautomation.assembly.AssemblyPatternInput;
import dev.gtnh.factoryautomation.assembly.AssemblyPlan;
import dev.gtnh.factoryautomation.assembly.AssemblyRuntime;
import dev.gtnh.factoryautomation.assembly.AssemblyStacks;
import dev.gtnh.factoryautomation.assembly.AssemblyWaila;
import ggfab.mte.MTEAdvAssLine;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEExtendedPowerMultiBlockBase;
import gregtech.common.tileentities.machines.multi.MTEAssemblyLine;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import gregtech.api.util.AssemblyLineUtils;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTUtility;
import gregtech.api.enums.VoidingMode;
import gregtech.api.recipe.check.CheckRecipeResult;

/** Temporary mod for a fresh, disposable test world. Never included in the release artifact. */
@Mod(modid = "assemblydispatchprobe", version = "production-test", dependencies = "required-after:factoryautomation")
public final class AssemblyProductionProbe {
    private final Path output = Paths.get(System.getProperty("assembly.probe.output"));
    private final List<String> report = new ArrayList<>();
    private final List<MTEExtendedPowerMultiBlockBase<?>> lines = new ArrayList<>();
    private final List<BaseMetaTileEntity> energy = new ArrayList<>();
    private final List<MTEHatchOutputBus> outputs = new ArrayList<>();
    private final List<WirelessHatch> endpoints = new ArrayList<>();
    private final List<TileNetworkAccessPoint> accessPoints = new ArrayList<>();
    private AssemblyDispatchController master;
    private AssemblyPatternInput source;
    private WorldServer world;
    private EntityPlayer owner;
    private UUID network;
    private RecipeAssemblyLine recipe;
    private boolean ready, launched, built, supplied, finished;
    private int ticks, startTick, lastOutputTick, generated;
    private int maximumNativeBatch;
    private int[] outputByLine;
    private boolean patternInstalled;
    private boolean standardGuardsVerified;
    private java.util.concurrent.Future<ICraftingJob> job;
    private ICraftingLink link;
    private final boolean cpu = Boolean.getBoolean("assembly.probe.cpu");
    private final boolean standardLine = Boolean.getBoolean("assembly.probe.standardLine");
    private final boolean removalAudit = Boolean.getBoolean("assembly.probe.removalAudit");
    private final boolean allRemovalAudit = Boolean.getBoolean("assembly.probe.allRemovalAudit");
    private int auditPhase, auditTick;
    private TileNetworkAccessPoint replacementAccess;
    private AssemblyStacks expectedReturns = new AssemblyStacks();
    private final int lineCount = Integer.getInteger("assembly.probe.lines", 32);
    private final int craftsPerLine = Integer.getInteger("assembly.probe.crafts", 16);
    private final WirelessMultiWorldAudit multiWorldAudit = Boolean.getBoolean("assembly.probe.wirelessMultiWorldAudit")
        ? new WirelessMultiWorldAudit(this::log) : null;
    private final WirelessConservationAudit conservationAudit = Boolean.getBoolean("assembly.probe.wirelessConservationAudit")
        ? new WirelessConservationAudit(this::log) : null;
    private final WirelessBlueprintAudit wirelessBlueprintAudit = Boolean.getBoolean("assembly.probe.wirelessBlueprintAudit")
        ? new WirelessBlueprintAudit(this::log) : null;
    private final AssemblyDistributionAudit distributionAudit = Boolean.getBoolean("assembly.probe.distributionAudit")
        ? new AssemblyDistributionAudit(this::log) : null;

    @Mod.EventHandler public void constructed(FMLConstructionEvent event) throws Exception {
        // Work around an equal-version library selection conflict only in this disposable process.
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical = Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded = Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)), "Equal MCLib versions");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field field = helper.getDeclaredField("existingLibPackages"); field.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> packages = (List<String>) field.get(null);
        packages.remove("makamys.mclib"); packages.add(0, "makamys.mclib");
    }

    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        if (multiWorldAudit != null) multiWorldAudit.initialize(this);
        if (conservationAudit != null) conservationAudit.initialize(this);
        if (wirelessBlueprintAudit != null) wirelessBlueprintAudit.initialize(this);
        FMLCommonHandler.instance().bus().register(this);
        ready = true;
        log("Loaded full GTNH; production fixture will create a new flat world.");
    }

    @SubscribeEvent public void clientTick(TickEvent.ClientTickEvent event) {
        if (!ready || event.phase != TickEvent.Phase.END) return;
        // Keep the disposable integrated server ticking if focus changes or a pause screen opens.
        Minecraft client = Minecraft.getMinecraft();
        client.gameSettings.pauseOnLostFocus = false;
        if (launched) {
            if (client.theWorld != null && client.currentScreen != null && client.currentScreen.doesGuiPauseGame()) client.displayGuiScreen(null);
            return;
        }
        launched = true;
        try {
            WorldSettings settings = new WorldSettings(739031L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
            settings.func_82750_a("2;7;1;");
            Minecraft.getMinecraft().gameSettings.pauseOnLostFocus = false;
            Minecraft.getMinecraft().launchIntegratedServer("AssemblyDispatchProbe-" + System.currentTimeMillis(), "Disposable assembly production test", settings);
        } catch (Throwable failure) { finish(failure); }
    }

    @SubscribeEvent public void serverTick(TickEvent.ServerTickEvent event) {
        if (finished || event.phase != TickEvent.Phase.END) return;
        try {
            world = DimensionManager.getWorld(0);
            if (world == null) return;
            ticks++;
            if (distributionAudit != null) {
                if (distributionAudit.tick(world, this)) finish(null);
                return;
            }
            if (wirelessBlueprintAudit != null) {
                if (wirelessBlueprintAudit.tick(world, this)) finish(null);
                return;
            }
            if (conservationAudit != null) {
                if (conservationAudit.tick(world)) finish(null);
                return;
            }
            if (multiWorldAudit != null) {
                if (multiWorldAudit.tick(world)) finish(null);
                return;
            }
            if (Boolean.getBoolean("assembly.probe.quantumBlueprintAudit")) {
                QuantumBlueprintAudit.run(world, this::log);
                finish(null);
                return;
            }
            if (!built) { build(); built = true; return; }
            // Removed machines must no longer receive fixture power, maintenance or any other callbacks.
            if (allRemovalAudit && supplied && auditPhase > 0) { auditAllRemoved(); return; }
            for (BaseMetaTileEntity hatch : energy) hatch.setStoredEU(1000000000000L);
            // A creative maintenance fixture isolates material dispatch from random maintenance failures.
            for (MTEExtendedPowerMultiBlockBase<?> line : lines) {
                line.mWrench = line.mScrewdriver = line.mSoftMallet = line.mHardHammer = line.mSolderingTool = line.mCrowbar = true;
            }
            if (!supplied) {
                if (ticks > 5000) throw new AssertionError("Fixture readiness/crafting CPU deadline exceeded");
                if (ticks % 100 == 0) status("waiting for structures and wireless channels");
                boolean online = master.operational();
                for (WirelessHatch endpoint : endpoints) online &= AssemblyRuntime.online(endpoint);
                if (!online) {
                    if (ticks > 4000) throw new AssertionError("Fixture did not become ready");
                    return;
                }
                for (MTEExtendedPowerMultiBlockBase<?> line : lines) require(line.checkStructure(true, line.getBaseMetaTileEntity()), "Native assembly line structure valid");
                if (!patternInstalled) {
                    source.setInventorySlotContents(0, pattern(recipe));
                    patternInstalled = true;
                    if (cpu) {
                        int total = lineCount * craftsPerLine;
                        MachineSource action = new MachineSource((appeng.api.networking.security.IActionHost) source.getBaseMetaTileEntity());
                        for (ItemStack item : recipe.mInputs) {
                            ItemStack stock = item.copy(); stock.stackSize *= total;
                            require(Platform.poweredInsert(source.getProxy().getEnergy(), source.getProxy().getStorage().getItemInventory(), AEItemStack.create(stock), action) == null, "AE stores real item stock");
                        }
                        for (FluidStack fluid : recipe.mFluidInputs) {
                            FluidStack stock = fluid.copy(); stock.amount *= total;
                            require(Platform.poweredInsert(source.getProxy().getEnergy(), source.getProxy().getStorage().getFluidInventory(), AEFluidStack.create(stock), action) == null, "AE stores real fluid stock");
                        }
                        log("AE CPU: source pattern installed, raw materials inserted into real item/fluid cells.");
                    }
                }
                ICraftingPatternDetails details = source.dispatchSlots()[0].getPatternDetails();
                require(details != null && AssemblyPlan.matches(recipe, details), "Actual recipe matches encoded pattern");
                if (standardLine && !standardGuardsVerified) {
                    verifyStandardGuards(details);
                    standardGuardsVerified = true;
                }
                if (cpu) {
                    ICraftingGrid grid = source.getProxy().getCrafting();
                    if (job == null) {
                        if (grid.getCraftingMultiPatterns().isEmpty() || grid.getCpus().isEmpty()) return;
                        log("AE CPU: patterns=" + grid.getCraftingMultiPatterns().size() + ", cpus=" + grid.getCpus().size());
                        ItemStack request = recipe.mOutput.copy(); request.stackSize *= lineCount * craftsPerLine;
                        job = grid.beginCraftingJob(world, source.getProxy().getNode().getGrid(), new MachineSource((appeng.api.networking.security.IActionHost) source.getBaseMetaTileEntity()), (IAEStack<?>) AEItemStack.create(request), null);
                        return;
                    }
                    if (!job.isDone()) return;
                    ICraftingJob planned = job.get();
                    log("AE job: simulation=" + planned.isSimulation() + ", bytes=" + planned.getByteTotal());
                    for (ICraftingCPU processor : grid.getCpus()) log("AE CPU state: storage=" + processor.getAvailableStorage() + ", busy=" + processor.isBusy() + ", coprocessors=" + processor.getCoProcessors() + ", supported=" + planned.supportsCPUCluster(processor));
                    if (planned.isSimulation()) {
                        appeng.api.storage.data.IItemList<IAEStack<?>> plan = AEApi.instance().storage().createAEStackList();
                        planned.populatePlan(plan);
                        for (IAEStack<?> entry : plan) log("AE plan: " + entry + " stored=" + entry.getStackSize() + " requestable=" + entry.getCountRequestable());
                    }
                    link = grid.submitJob(planned, null, null, true, new MachineSource((appeng.api.networking.security.IActionHost) source.getBaseMetaTileEntity()));
                    require(link != null, "Native AE CPU accepts actual recipe job");
                } else for (int i = 0; i < lineCount * craftsPerLine; i++) {
                    MEInventoryCrafting table = new MEInventoryCrafting(new Container() {
                        @Override public boolean canInteractWith(EntityPlayer player) { return false; }
                    }, 6, 6);
                    int slot = 0;
                    for (ItemStack item : recipe.mInputs) table.setInventorySlotContents(slot++, AEItemStack.create(item));
                    for (FluidStack fluid : recipe.mFluidInputs) table.setInventorySlotContents(slot++, AEFluidStack.create(fluid));
                    require(source.pushPattern(details, table), "Native pattern push accepts complete material set");
                }
                for (MTEExtendedPowerMultiBlockBase<?> line : lines) line.getBaseMetaTileEntity().enableWorking();
                supplied = true; startTick = lastOutputTick = ticks;
                log("SUPPLIED: " + (lineCount * craftsPerLine) + " complete actual recipes via " + (cpu ? "actual AE crafting CPU job" : "native pushPattern") + "; " + lineCount + (standardLine ? " ordinary AL, shared source, 2A UXV." : " AAL, shared source, 64A UHV."));
            }
            if (allRemovalAudit) { auditAllRemoved(); return; }
            if (removalAudit) { auditRemoval(); return; }
            if (standardLine) for (MTEExtendedPowerMultiBlockBase<?> line : lines) {
                int planned = 0;
                if (line.mOutputItems != null) for (ItemStack item : line.mOutputItems) if (item != null) planned += item.stackSize;
                maximumNativeBatch = Math.max(maximumNativeBatch, planned / recipe.mOutput.stackSize);
            }
            for (int b = 0; b < outputs.size(); b++) for (int i = 0; i < outputs.get(b).mInventory.length; i++) {
                MTEHatchOutputBus bus = outputs.get(b);
                ItemStack item = bus.mInventory[i];
                if (item == null) continue;
                require(GTUtility.areStacksEqual(item, recipe.mOutput), "Only requested output produced");
                generated += item.stackSize;
                outputByLine[b] += item.stackSize;
                if (cpu) require(Platform.poweredInsert(source.getProxy().getEnergy(), source.getProxy().getStorage().getItemInventory(), AEItemStack.create(item), new MachineSource((appeng.api.networking.security.IActionHost) source.getBaseMetaTileEntity())) == null, "Output enters actual AE crafting job");
                bus.mInventory[i] = null;
                lastOutputTick = ticks;
            }
            if (ticks % 100 == 0) status("production");
            if (generated == lineCount * craftsPerLine * recipe.mOutput.stackSize) {
                if (cpu && !cpuComplete()) {
                    require(!link.isCanceled(), "AE job has not been cancelled");
                    if (ticks - lastOutputTick > 100) throw new AssertionError("AE job still waiting after all native outputs returned");
                    return;
                }
                require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "No stranded reservation");
                require(AssemblyDispatchData.get().ledger.refunds().isEmpty(), "Normal production has no refund");
                for (ItemStack item : source.dispatchSlots()[0].getItemInputs()) require(item.stackSize == 0, "No stranded cached items");
                for (FluidStack fluid : source.dispatchSlots()[0].getFluidInputs()) require(fluid.amount == 0, "No stranded cached fluids");
                log("PASS: native world production completed " + generated + " outputs in " + (ticks - startTick) + " ticks, zero stranded tickets/material.");
                log("Output per line: " + Arrays.toString(outputByLine));
                if (standardLine && Boolean.getBoolean("assembly.probe.batch") && craftsPerLine >= 2) {
                    require(maximumNativeBatch > 1, "Ordinary line actually ran multiple recipes per native batch");
                    log("PASS: ordinary native batch parallel observed=" + maximumNativeBatch);
                }
                if (cpu) {
                    appeng.api.storage.data.IAEItemStack stored = source.getProxy().getStorage().getItemInventory().getStorageList().findPrecise(AEItemStack.create(recipe.mOutput));
                    require(stored != null && stored.getStackSize() == generated, "All requested outputs remain in actual AE storage");
                    log("PASS: actual AE crafting CPU idle, used storage=0, remaining work=0; all " + generated + " outputs stored in AE.");
                }
                finish(null);
            }
            if (ticks - lastOutputTick > 2400) throw new AssertionError("No output for 2400 ticks; possible stall");
            if (ticks - startTick > 10000) throw new AssertionError("Production deadline exceeded");
        } catch (Throwable failure) { finish(failure); }
    }

    private void build() throws Exception {
        owner = FakePlayerFactory.getMinecraft(world);
        outputByLine = new int[lineCount];
        // GTNH disables implicit generation from arbitrary block access; load every fixture chunk explicitly.
        for (int cx = -2; cx <= 8; cx++) for (int cz = -3; cz <= 8; cz++) world.theChunkProviderServer.loadChunk(cx, cz);
        world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
        world.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
        world.setSpawnLocation(0, 100, 0);
        String target = System.getProperty("assembly.probe.recipe", "Energy_Cluster");
        ItemStack product = ItemList.valueOf(target).get(1);
        for (RecipeAssemblyLine candidate : RecipeAssemblyLine.sAssemblylineRecipes)
            if (GTUtility.areStacksEqual(candidate.mOutput, product)) { recipe = candidate; break; }
        require(recipe != null, "Actual GTNH assembly recipe exists: " + target);
        log("RECIPE: " + target + ", stages=" + recipe.mInputs.length + ", fluids=" + recipe.mFluidInputs.length + ", EUt=" + recipe.mEUt + ", duration=" + recipe.mDuration);
        ItemStack checkPattern = pattern(recipe);
        ICraftingPatternDetails checkDetails = ((appeng.api.implementations.ICraftingPatternItem) checkPattern.getItem()).getPatternForItem(checkPattern, world);
        log("PATTERN inputs: " + Arrays.toString(Arrays.stream(checkDetails.getAEInputs()).map(s -> s.getClass().getSimpleName() + ":" + s.getStackSize()).toArray()));
        require(AssemblyPlan.matches(recipe, checkDetails), "Encoded actual recipe passes read-back before fixture construction");
        // The hollow controller ring exposes 32 independent 32-channel access point faces.
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) if (x == 0 || x == 4 || z == 0 || z == 4) {
            ae(AEApi.instance().definitions().blocks().creativeEnergyController(), x, 90, z - 20);
            for (int dy : new int[]{-1, 1}) {
                require(world.setBlock(x, 90 + dy, z - 20, WirelessContent.accessPoint, 0, 3), "Access point placed in loaded world chunk");
                TileNetworkAccessPoint point = (TileNetworkAccessPoint) world.getTileEntity(x, 90 + dy, z - 20);
                require(point != null, "Access point native tile created");
                point.placed(owner, new ItemStack(WirelessContent.accessPoint));
                accessPoints.add(point);
            }
        }
        TileDrive drive = (TileDrive) ae(AEApi.instance().definitions().blocks().drive(), -1, 90, -20);
        drive.setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get());
        drive.setInventorySlotContents(1, new ItemStack(ItemAndBlockHolder.CELL1024KM));
        if (cpu) {
            ae(AEApi.instance().definitions().blocks().craftingStorage16384k(), 5, 90, -20);
            ae(AEApi.instance().definitions().blocks().craftingAccelerator64x(), 6, 90, -20);
        }
        master = (AssemblyDispatchController) gt(0, 90, 8, 31920, ForgeDirection.NORTH).getMetaTileEntity();
        master.construct(new ItemStack(net.minecraft.init.Items.stick), false);
        source = (AssemblyPatternInput) gt(-1, 90, 8, 31921, ForgeDirection.NORTH).getMetaTileEntity();
        AssemblyDispatchPort port = (AssemblyDispatchPort) gt(1, 90, 8, 31922, ForgeDirection.NORTH).getMetaTileEntity();
        endpoints.add(source); endpoints.add(port);
        // Wireless bindings need an established numbered grid, so these are set after its normal boot.
        int lineId = metaId(standardLine ? MTEAssemblyLine.class : MTEAdvAssLine.class);
        int powerId = standardLine ? ItemList.Hatch_Energy_UXV.get(1).getItemDamage() : energyId();
        int outputId = ItemList.Hatch_Output_Bus_IV.get(1).getItemDamage();
        int maintenanceId = ItemList.Hatch_Maintenance.get(1).getItemDamage();
        for (int i = 0; i < lineCount; i++) {
            int x = 16 + (i % 4) * 24, z = 16 + (i / 4) * 8, y = 90;
            MTEExtendedPowerMultiBlockBase<?> line = (MTEExtendedPowerMultiBlockBase<?>) gt(x, y, z, lineId, ForgeDirection.NORTH).getMetaTileEntity();
            ItemStack trigger = new ItemStack(net.minecraft.init.Items.stick, 16);
            ((IConstructable) line).construct(trigger, false);
            require(world.getBlock(x, y, z + 1) == GregTechAPI.sBlockCasings2 && world.getBlockMetadata(x, y, z + 1) == 9, "Native constructed first-slice coordinates match fixture");
            require(world.getBlock(x - 15, y, z + 1) == GregTechAPI.sBlockCasings2, "Native construct created all 16 slices");
            // StructureLib's local A axis points west for a north-facing controller.
            for (int stage = 0; stage < 16; stage++) endpoints.add((WirelessHatch) gt(x - stage, y - 2, z + 1, 31923, ForgeDirection.DOWN).getMetaTileEntity());
            for (int f = 0; f < recipe.mFluidInputs.length; f++) endpoints.add((WirelessHatch) gt(x - 1 - f, y - 2, z, 31924, ForgeDirection.DOWN).getMetaTileEntity());
            gt(x - 6, y - 2, z, maintenanceId, ForgeDirection.DOWN);
            MTEHatchOutputBus out = (MTEHatchOutputBus) gt(x - 15, y - 2, z, outputId, ForgeDirection.DOWN).getMetaTileEntity();
            energy.add(gt(x, y + 1, z + 1, powerId, ForgeDirection.UP));
            ItemStack stick = ItemList.Tool_DataStick.get(1);
            require(AssemblyLineUtils.setAssemblyLineRecipeOnDataStick(stick, recipe), "Real research data stick encoded");
            line.mInventory[1] = stick;
            lines.add(line); outputs.add(out);
            line.setBatchMode(Boolean.getBoolean("assembly.probe.batch"));
        }
        log("BUILT: " + lineCount + (standardLine ? " real ordinary AL structures" : " real AAL structures") + ", master and numbered AE network; wireless endpoints=" + endpoints.size());
    }

    private void verifyStandardGuards(ICraftingPatternDetails details) throws Exception {
        MTEAssemblyLine line = (MTEAssemblyLine) lines.get(0);
        require(!line.checkProcessing().wasSuccessful(), "Empty cache cannot start ordinary line");
        MEInventoryCrafting table = new MEInventoryCrafting(new Container() {
            @Override public boolean canInteractWith(EntityPlayer player) { return false; }
        }, 6, 6);
        int index = 0;
        for (ItemStack item : recipe.mInputs) table.setInventorySlotContents(index++, AEItemStack.create(item));
        for (FluidStack fluid : recipe.mFluidInputs) table.setInventorySlotContents(index++, AEFluidStack.create(fluid));
        require(source.pushPattern(details, table), "Guard fixture injects one complete actual recipe");
        ItemStack stick = line.mInventory[1];
        line.mInventory[1] = null;
        require(!line.checkProcessing().wasSuccessful(), "Ordinary line still requires research data");
        line.mInventory[1] = stick;
        java.util.ArrayList<gregtech.api.metatileentity.implementations.MTEHatchEnergy> hatches = new java.util.ArrayList<>(line.mEnergyHatches);
        line.mEnergyHatches.clear();
        CheckRecipeResult noPower = line.checkProcessing();
        require(!noPower.wasSuccessful(), "Ordinary line rejects insufficient native power");
        line.mEnergyHatches.addAll(hatches);
        require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Failed power check restores all reserved material");
        MTEHatchOutputBus outputBus = outputs.get(0);
        for (int i = 0; i < outputBus.mInventory.length; i++) outputBus.mInventory[i] = new ItemStack(net.minecraft.init.Blocks.stone, 64);
        line.setVoidingMode(VoidingMode.VOID_NONE);
        require(!line.checkProcessing().wasSuccessful(), "Ordinary line retains output protection");
        Arrays.fill(outputBus.mInventory, null);
        require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Full output does not strand a reservation");
        NBTTagCompound tag = new NBTTagCompound();
        line.saveNBTData(tag);
        require(tag.hasKey("factoryAssembly"), "Ordinary dispatch identity saved with native progress");
        MTEAssemblyLine restored = new MTEAssemblyLine("ordinary_reload_guard");
        // The dispatch loader shares the native base NBT path; check its state using the saved identity.
        ((dev.gtnh.factoryautomation.assembly.AssemblyLineAccess) restored).factoryautomation$assemblyState().load(tag);
        NBTTagCompound after = new NBTTagCompound();
        ((dev.gtnh.factoryautomation.assembly.AssemblyLineAccess) restored).factoryautomation$assemblyState().save(after);
        require(tag.getCompoundTag("factoryAssembly").equals(after.getCompoundTag("factoryAssembly")), "Ordinary line identity round-trips");
        AssemblyPlan remaining = AssemblyPlan.create(recipe, source.dispatchSlots()[0].getItemInputs(), source.dispatchSlots()[0].getFluidInputs(), 1);
        require(remaining != null, "All failed probes preserve the complete concrete recipe");
        remaining.withdraw(source.dispatchSlots()[0].getItemInputs(), source.dispatchSlots()[0].getFluidInputs());
        require(AssemblyDispatchData.get().ledger.refunds().isEmpty(), "Failed probes return to original pattern rather than AE refunds");
        log("PASS: ordinary native checks reject empty cache, missing research, insufficient power and full output; all test material restored exactly; dispatch identity saved.");
    }

    private void auditAllRemoved() throws Exception {
        require(!cpu && lineCount == 1 && craftsPerLine == 8, "All-removal audit uses one real line and eight complete supplies");
        require(ticks - startTick < 2400, "All-removal audit deadline");
        if (auditPhase == 0) {
            boolean advanced = false;
            for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) advanced |= ticket.nextStage() >= 3;
            if (!advanced) return;
            require(AssemblyDispatchData.get().ledger.tickets().stream().anyMatch(AssemblyLedger.Ticket::started), "Production has started batches");
            require(!source.dispatchSlots()[0].isEmpty(), "Production still has unstarted cache");
            expectedReturns = allRemainingMaterials();
            log("BEFORE: expected unconsumed materials=" + AssemblyWaila.rows(expectedReturns));
            int removed = clearAuditBox(-3, 8, 87, 94, -23, -13);
            require(removed == 49, "All 16 AE controllers, 32 access points and the drive were physically removed");
            accessPoints.clear();
            auditTick = ticks; auditPhase = 1;
            log("ACTION: physically removed entire AE network first: " + removed + " blocks. Waiting for normal wireless disconnection.");
            return;
        }
        if (auditPhase == 1) {
            if (ticks - auditTick < 40) return;
            for (WirelessHatch endpoint : endpoints) require(!AssemblyRuntime.online(endpoint), "Every wireless endpoint really offline before removal");
            require(counts(allRemainingMaterials()).equals(counts(expectedReturns)), "Disconnect retains all expected unconsumed material");
            int removed = clearAuditBox(-3, 20, 84, 97, 4, 21);
            require(removed > 100, "Actual AAL, all its hatches and the complete master structure removed");
            for (int x = -3; x <= 20; x++) for (int y = 84; y <= 97; y++) for (int z = -23; z <= 21; z++)
                require(world.isAirBlock(x, y, z), "No fixture block remains after full demolition");
            require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "All custody tickets released after full demolition");
            require(counts(pendingMaterials()).equals(counts(expectedReturns)), "Every unconsumed material is in the saved return queue after full demolition");
            require(dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData.get().directory().pointCount(network) == 0, "Original network has no remaining access point");
            energy.clear(); lines.clear(); outputs.clear(); endpoints.clear();
            source = null; master = null;
            auditTick = ticks; auditPhase = 2;
            log("ACTION: removed all remaining " + removed + " machine/casing/hatch blocks. Entire fixture region is now air; no source, master, line or AE block remains.");
            return;
        }
        if (auditPhase == 2) {
            if (ticks - auditTick < 100) return;
            require(counts(pendingMaterials()).equals(counts(expectedReturns)), "Queue retains exact materials while every block is absent for 100 ticks");
            // Read back the actual compressed WorldSavedData file, rather than an in-memory NBT copy.
            world.saveAllChunks(true, null);
            world.mapStorage.saveAllData();
            java.io.File savedFile = world.getSaveHandler().getMapFileFromName("factoryautomation_assembly_dispatch");
            NBTTagCompound disk;
            try (java.io.FileInputStream input = new java.io.FileInputStream(savedFile)) {
                disk = net.minecraft.nbt.CompressedStreamTools.readCompressed(input).getCompoundTag("data");
            }
            AssemblyLedger fromDisk = AssemblyLedger.load(disk.getCompoundTag("ledger"));
            AssemblyStacks diskReturns = new AssemblyStacks();
            for (AssemblyStacks pending : fromDisk.refunds().values()) addAll(diskReturns, pending);
            require(fromDisk.tickets().isEmpty() && counts(diskReturns).equals(counts(expectedReturns)), "Actual disk save holds every material with all blocks absent");
            AssemblyDispatchData.get().readFromNBT(disk);
            log("PASS: all blocks absent for 100 ticks; exact return queue saved to and reloaded from actual world .dat file: " + savedFile);
            ae(AEApi.instance().definitions().blocks().creativeEnergyController(), 0, 90, -20);
            TileDrive drive = (TileDrive) ae(AEApi.instance().definitions().blocks().drive(), -1, 90, -20);
            drive.setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get());
            drive.setInventorySlotContents(1, new ItemStack(ItemAndBlockHolder.CELL1024KM));
            world.setBlock(0, 91, -20, WirelessContent.accessPoint, 0, 3);
            replacementAccess = (TileNetworkAccessPoint) world.getTileEntity(0, 91, -20);
            replacementAccess.placed(owner, new ItemStack(WirelessContent.accessPoint));
            source = (AssemblyPatternInput) gt(-1, 90, 8, 31921, ForgeDirection.NORTH).getMetaTileEntity();
            auditTick = ticks; auditPhase = 3;
            log("ACTION: rebuilt only minimal AE controller + drive with empty item/fluid cells + one access point, and placed one new blank pattern input. No master or assembly line rebuilt.");
            return;
        }
        if (auditPhase == 3) {
            if (!"online".equals(replacementAccess.status())) return;
            require(replacementAccess.restore(network, owner), "Replacement access point joins original numbered network through normal restore API");
            require(source.wirelessBinding().bind(network, owner), "Blank replacement source bound to original numbered network");
            auditTick = ticks; auditPhase = 4;
            log("ACTION: restored original numbered network identity and bound only the new blank pattern input.");
            return;
        }
        if (!AssemblyRuntime.online(source)) return;
        if (auditPhase == 4 && !AssemblyDispatchData.get().ledger.refunds().isEmpty()) return;
        AssemblyStacks actual = new AssemblyStacks();
        for (appeng.api.storage.data.IAEItemStack item : source.getProxy().getStorage().getItemInventory().getStorageList()) if (item.getStackSize() > 0) actual.add(item.getItemStack());
        for (appeng.api.storage.data.IAEFluidStack fluid : source.getProxy().getStorage().getFluidInventory().getStorageList()) if (fluid.getStackSize() > 0) actual.add(fluid.getFluidStack());
        require(counts(actual).equals(counts(expectedReturns)), "Actual AE item/fluid cells contain exact original unconsumed material after full demolition");
        require(AssemblyDispatchData.get().ledger.refunds().isEmpty() && AssemblyDispatchData.get().ledger.tickets().isEmpty(), "All returns settled without stranded tickets");
        require(source.dispatchSlots()[0] == null || source.dispatchSlots()[0].getPatternDetails() == null, "Refund requires no installed pattern");
        require(world.isAirBlock(0, 90, 8) && world.isAirBlock(16, 90, 16), "Master and AAL remain absent throughout refund");
        if (auditPhase == 4) {
            auditTick = ticks; auditPhase = 5;
            log("PASS: all unconsumed items and fluids returned into actual AE cells using only the replacement pattern input, without rebuilding master or AAL. Watching for duplicate returns.");
            return;
        }
        if (ticks - auditTick < 100) return;
        log("PASS: AE counts remain exact after another 100 ticks; no duplicate refund. RETURNED: " + AssemblyWaila.rows(actual));
        log("LIMIT: all-blocks-absent persistence used actual world .dat save/read in one running client, not a full client restart.");
        finish(null);
    }

    private AssemblyStacks allRemainingMaterials() {
        AssemblyStacks all = pendingMaterials();
        for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) addAll(all, ticket.remainder());
        for (gregtech.common.tileentities.machines.MTEHatchCraftingInputME.PatternSlot<?> slot : source.dispatchSlots()) if (slot != null) {
            for (ItemStack item : slot.getItemInputs()) all.add(item);
            for (FluidStack fluid : slot.getFluidInputs()) all.add(fluid);
        }
        return all;
    }

    private AssemblyStacks pendingMaterials() {
        AssemblyStacks all = new AssemblyStacks();
        for (AssemblyStacks pending : AssemblyDispatchData.get().ledger.refunds().values()) addAll(all, pending);
        return all;
    }

    private void addAll(AssemblyStacks into, AssemblyStacks from) {
        for (ItemStack item : from.items) into.add(item);
        for (FluidStack fluid : from.fluids) into.add(fluid);
    }

    private int clearAuditBox(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        int removed = 0;
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
            if (world.isAirBlock(x, y, z)) continue;
            require(world.setBlockToAir(x, y, z), "Physical block removal succeeds");
            removed++;
        }
        return removed;
    }

    private void auditRemoval() throws Exception {
        require(!cpu && lineCount == 1 && craftsPerLine >= 8, "Removal audit uses one real line, eight or more native protocol supplies");
        if (ticks - startTick > 2400) throw new AssertionError("Removal audit deadline exceeded");
        if (auditPhase == 4) {
            if (!master.loaded() || !master.operational()) {
                if (ticks % 100 == 0) status("waiting for replacement controller native structure check");
                require(ticks - auditTick < 300, "Replacement controller becomes operational");
                return;
            }
            ICraftingPatternDetails details = source.dispatchSlots()[0].getPatternDetails();
            for (int n = 0; n < craftsPerLine; n++) {
                MEInventoryCrafting table = new MEInventoryCrafting(new Container() {
                    @Override public boolean canInteractWith(EntityPlayer player) { return false; }
                }, 6, 6);
                int slot = 0;
                for (ItemStack item : recipe.mInputs) table.setInventorySlotContents(slot++, AEItemStack.create(item));
                for (FluidStack fluid : recipe.mFluidInputs) table.setInventorySlotContents(slot++, AEFluidStack.create(fluid));
                require(source.pushPattern(details, table), "New master receives next removal audit's complete recipe materials");
            }
            for (MTEExtendedPowerMultiBlockBase<?> line : lines) line.getBaseMetaTileEntity().enableWorking();
            auditPhase = 2;
            return;
        }
        if (auditPhase == 0 || auditPhase == 2) {
            boolean advanced = false;
            for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) advanced |= ticket.nextStage() >= 3;
            if (!advanced) return;
            NBTTagCompound view = AssemblyWaila.controller(master);
            require(view.getInteger("started") > 0 && view.getTagList("cached", 10).tagCount() > 0, "Actual running line retains waiting cache for removal audit");
            NBTTagCompound nativePacket = new NBTTagCompound();
            source.getWailaNBTData((net.minecraft.entity.player.EntityPlayerMP) owner, (TileEntity) source.getBaseMetaTileEntity(), nativePacket, world, -1, 90, 8);
            require(nativePacket.getCompoundTag(AssemblyWaila.TAG).getTagList("cached", 10).tagCount() > 0, "Actual native source Waila packet includes hidden machine cache");
            require(!source.inventories().hasNext(), "Waila display does not expose materials to ordinary machines");
            NBTTagCompound controllerPacket = new NBTTagCompound();
            master.getExtraWailaNBT((net.minecraft.entity.player.EntityPlayerMP) owner, (TileEntity) master.getBaseMetaTileEntity(), controllerPacket, world, 0, 90, 8);
            List<String> overlay = new ArrayList<>();
            AssemblyWaila.append(overlay, controllerPacket, true);
            require(overlay.stream().anyMatch(s -> s.contains("mB")), "Waila renderer shows real fluid amounts");
            log("PASS: actual controller/source Waila packets show waiting cache and running remainders; native generic inventory stays empty.");
            log("WAILA: " + overlay);
            for (String section : new String[]{"cached", "reserved", "processing"}) {
                net.minecraft.nbt.NBTTagList rows = view.getTagList(section, 10);
                for (int i = 0; i < rows.tagCount(); i++) {
                    NBTTagCompound row = rows.getCompoundTagAt(i);
                    if (row.hasKey("item")) {
                        ItemStack stack = GTUtility.loadItem(row.getCompoundTag("item")); stack.stackSize = (int) row.getLong("amount"); expectedReturns.add(stack);
                    } else {
                        FluidStack stack = FluidStack.loadFluidStackFromNBT(row.getCompoundTag("fluid")); stack.amount = (int) row.getLong("amount"); expectedReturns.add(stack);
                    }
                }
            }
            if (auditPhase == 0) {
                require(world.setBlockToAir(0, 90, 8), "Remove actual controller block during production");
                master.onRemoval(); // A repeated notification must not return a second copy.
                log("ACTION: removed actual controller with running batches and waiting cache.");
                auditPhase = 1;
            } else {
                require(source.wirelessBinding().bind(null, owner), "Disconnect source before destroying it");
                AssemblyPatternInput removed = source;
                require(world.setBlockToAir(-1, 90, 8), "Remove actual offline pattern input block during production");
                removed.onRemoval();
                require(!AssemblyDispatchData.get().ledger.refunds().isEmpty(), "Offline removal retains real material in saved return queue");
                require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Destroyed source releases all its running and waiting custody");
                NBTTagCompound saved = new NBTTagCompound(); AssemblyDispatchData.get().writeToNBT(saved);
                AssemblyDispatchData.get().readFromNBT(saved); AssemblyDispatchData.get().markDirty();
                source = (AssemblyPatternInput) gt(-1, 90, 8, 31921, ForgeDirection.NORTH).getMetaTileEntity();
                endpoints.remove(removed); endpoints.add(source);
                require(source.wirelessBinding().bind(network, owner), "Replacement source binds original supply network");
                auditPhase = 3;
                log("ACTION: removed offline source; round-tripped persistent return queue, then placed replacement on original network.");
            }
            auditTick = ticks;
            return;
        }
        if (ticks - auditTick < 30 || !AssemblyRuntime.online(source)) return;
        if (!AssemblyDispatchData.get().ledger.refunds().isEmpty()) return;
        require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "No stranded custody after removal");
        require(source.dispatchSlots()[0] == null || source.dispatchSlots()[0].isEmpty(), "No duplicate cached material after removal");
        AssemblyStacks actual = new AssemblyStacks();
        for (appeng.api.storage.data.IAEItemStack item : source.getProxy().getStorage().getItemInventory().getStorageList()) if (item.getStackSize() > 0) actual.add(item.getItemStack());
        for (appeng.api.storage.data.IAEFluidStack fluid : source.getProxy().getStorage().getFluidInventory().getStorageList()) if (fluid.getStackSize() > 0) actual.add(fluid.getFluidStack());
        require(counts(actual).equals(counts(expectedReturns)), "Real AE storage equals every unconsumed cached/reserved material, without consumed stages or duplicate refunds");
        for (MTEExtendedPowerMultiBlockBase<?> line : lines) require(line.mMaxProgresstime == 0, "Interrupted native line progress cleared");
        for (MTEHatchOutputBus output : outputs) for (ItemStack item : output.mInventory) require(item == null, "Stopped batch cannot emit output after refund");
        if (auditPhase == 3) {
            log("PASS: offline pattern-input destruction survives saved ledger round-trip and returns exact materials through replacement source; no duplicate refund or ghost output.");
            finish(null);
            return;
        }
        log("PASS: actual controller destruction returns both waiting cache and all unconsumed running materials to actual AE cells, exactly once.");
        master = (AssemblyDispatchController) gt(0, 90, 8, 31920, ForgeDirection.NORTH).getMetaTileEntity();
        // Existing casing and hatches remain in place; wait for the newly placed native tile's initialization.
        auditTick = ticks;
        auditPhase = 4;
    }

    private Map<NBTTagCompound, Long> counts(AssemblyStacks stacks) {
        Map<NBTTagCompound, Long> counts = new java.util.HashMap<>();
        net.minecraft.nbt.NBTTagList rows = AssemblyWaila.rows(stacks);
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = (NBTTagCompound) rows.getCompoundTagAt(i).copy();
            long amount = row.getLong("amount"); row.removeTag("amount"); counts.put(row, amount);
        }
        return counts;
    }

    private BaseMetaTileEntity gt(int x, int y, int z, int id, ForgeDirection face) {
        world.setBlock(x, y, z, GregTechAPI.sBlockMachines, 0, 3);
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        tile.setInitialValuesAsNBT(null, (short) id);
        tile.setFrontFacing(face);
        tile.setOwnerUuid(owner.getUniqueID()); tile.setOwnerName(owner.getCommandSenderName());
        tile.enableWorking();
        return tile;
    }

    private TileEntity ae(IBlockDefinition definition, int x, int y, int z) {
        ItemStack stack = definition.maybeStack(1).get();
        Block block = Block.getBlockFromItem(stack.getItem());
        world.setBlock(x, y, z, block, stack.getItemDamage(), 3);
        return world.getTileEntity(x, y, z);
    }

    private int metaId(Class<?> type) {
        for (int i = 1; i < GregTechAPI.METATILEENTITIES.length; i++) if (type.isInstance(GregTechAPI.METATILEENTITIES[i])) return i;
        throw new AssertionError("Missing registered meta " + type);
    }

    private int energyId() {
        int id = gregtech.api.enums.MetaTileEntityIDs.UHV64AEnergyHatch.ID;
        tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti mte = (tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti) GregTechAPI.METATILEENTITIES[id];
        require(mte.maxEUInput() == GTValues.V[9] && mte.maxWorkingAmperesIn() == 64, "Registered 64A UHV energy hatch");
        log("POWER: " + mte.getClass().getName() + " id=" + id + " voltage=" + mte.maxEUInput() + " working amperes=" + mte.maxWorkingAmperesIn());
        return id;
    }

    private ItemStack pattern(RecipeAssemblyLine recipe) {
        FluidPatternDetails details = new FluidPatternDetails(new ItemStack(ItemAndBlockHolder.PATTERN));
        List<IAEStack<?>> inputs = new ArrayList<>();
        for (ItemStack item : recipe.mInputs) inputs.add(AEItemStack.create(item));
        for (FluidStack fluid : recipe.mFluidInputs) inputs.add(AEFluidStack.create(fluid));
        require(details.setInputs(inputs.toArray(new IAEStack<?>[0])), "Pattern inputs encoded");
        require(details.setOutputs(new IAEStack<?>[]{AEItemStack.create(recipe.mOutput)}), "Pattern outputs encoded");
        ItemStack encoded = details.writeToStack();
        // Serialize typed modern inputs, rather than the helper's legacy item-only fluid-drop view.
        encoded.getTagCompound().setTag("in", FluidPatternDetails.writeStackArray(inputs.toArray(new IAEStack<?>[0])));
        encoded.getTagCompound().setTag("Inputs", FluidPatternDetails.writeStackArray(inputs.toArray(new IAEStack<?>[0])));
        return encoded;
    }

    private void status(String phase) throws Exception {
        if (network == null) {
            for (TileNetworkAccessPoint point : accessPoints) if (point.network() != null && "online".equals(point.status())) { network = point.network(); break; }
            if (network != null) {
                for (TileNetworkAccessPoint point : accessPoints) require(point.restore(network, owner), "Access points share numbered network");
                for (WirelessHatch endpoint : endpoints) require(endpoint.wirelessBinding().bind(network, owner), "Wireless endpoint bound");
            }
        }
        int online = 0; for (WirelessHatch endpoint : endpoints) if (AssemblyRuntime.online(endpoint)) online++;
        StringBuilder lineInfo = new StringBuilder();
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            MTEExtendedPowerMultiBlockBase<?> line = lines.get(i);
            NBTTagCompound tag = new NBTTagCompound(); line.saveNBTData(tag);
            lineInfo.append(" line").append(i).append("={valid:").append(line.checkStructure(false, line.getBaseMetaTileEntity())).append(", enabled:").append(line.getBaseMetaTileEntity().isAllowedToWork()).append(", buses:").append(line.mInputBusses.size()).append(", hatch:").append(line.mInputHatches.size()).append(", progress:").append(line.mProgresstime).append('/').append(line.mMaxProgresstime).append(", slices:").append(Arrays.toString(tag.getIntArray(MTEAdvAssLine.TAG_KEY_PROGRESS_TIMES))).append('}');
        }
        Map<String,Integer> endpointStates = new TreeMap<>();
        for (WirelessHatch endpoint : endpoints) {
            String state = endpoint.wirelessBinding().status();
            endpointStates.put(state, endpointStates.getOrDefault(state, 0) + 1);
        }
        if (cpu && AssemblyRuntime.online(source)) {
            lineInfo.append(" AEpatterns=").append(source.getProxy().getCrafting().getCraftingMultiPatterns().size())
                .append(" CPUs=").append(source.getProxy().getCrafting().getCpus().size())
                .append(" job=").append(job == null ? "absent" : job.isDone() ? "planned" : "planning");
        }
        if (!master.operational() || online < endpoints.size()) {
            Field errors = gregtech.api.metatileentity.implementations.MTEMultiBlockBase.class.getDeclaredField("structureErrors"); errors.setAccessible(true);
            lineInfo.append(" masterErrors=").append(errors.get(master));
            for (int i = 0; i < Math.min(1, lines.size()); i++) lineInfo.append(" lineErrors=").append(errors.get(lines.get(i)));
        }
        log("tick=" + ticks + " phase=" + phase + " master=" + master.operational() + " endpoints=" + online + "/" + endpoints.size() + endpointStates + " output=" + generated + " tickets=" + AssemblyDispatchData.get().ledger.tickets().size() + lineInfo);
    }

    private boolean cpuComplete() throws Exception {
        // A player-style standalone job has no requester/link nexus. Inspect the actual CPU, as the terminal does.
        for (ICraftingCPU processor : source.getProxy().getCrafting().getCpus()) {
            if (processor.isBusy() || processor.getUsedStorage() != 0 || processor.getRemainingItemCount() != 0) return false;
        }
        return true;
    }

    private synchronized void finish(Throwable failure) {
        if (finished) return;
        finished = true;
        if (failure != null) {
            failure.printStackTrace(); log("FAIL: " + failure);
            try {
                if (cpu && AssemblyRuntime.online(source)) for (ICraftingCPU processor : source.getProxy().getCrafting().getCpus()) log("CPU diagnostic: busy=" + processor.isBusy() + ", used=" + processor.getUsedStorage() + ", remaining=" + processor.getRemainingItemCount());
                Map<Integer,Integer> ticketStages = new TreeMap<>();
                for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) ticketStages.put(ticket.nextStage(), ticketStages.getOrDefault(ticket.nextStage(), 0) + 1);
                log("Ticket next-stage counts: " + ticketStages);
            } catch (Exception diagnosticFailure) { log("Diagnostic failure: " + diagnosticFailure); }
        }
        if (wirelessBlueprintAudit == null && multiWorldAudit == null && conservationAudit == null && !Boolean.getBoolean("assembly.probe.quantumBlueprintAudit")) log(cpu ? "SCOPE: real world, real AE cells and crafting CPU job; fixture provides power and collects/returns native output bus items to AE." : "LIMIT: materials pushed through the real AE pattern reception protocol by the fixture; no AE crafting CPU job submission in this test.");
        try { Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8); }
        catch (Exception e) { e.printStackTrace(); }
        FMLCommonHandler.instance().exitJava(failure == null ? 0 : 1, false);
    }

    private void log(String value) {
        System.out.println("[ASSEMBLY-PRODUCTION] " + value);
        report.add(value);
        try { Files.write(output.resolve("progress.txt"), report, StandardCharsets.UTF_8); } catch (Exception ignored) {}
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
