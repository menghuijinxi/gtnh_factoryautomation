package dev.gtnh.elevatorprobe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.BlockEvent;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureWalker;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.blueprint.BlueprintBill;
import dev.gtnh.factoryautomation.blueprint.BlueprintCapture;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlacement;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintState;
import dev.gtnh.factoryautomation.blueprint.BlueprintUndo;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleAssembler;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleBase;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleMiner;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModulePump;
import tectech.thing.metaTileEntity.multi.base.parameter.CompositeParameter;
import tectech.thing.metaTileEntity.multi.base.parameter.IParametrized;
import tectech.thing.metaTileEntity.multi.base.parameter.IntegerParameter;
import tectech.thing.metaTileEntity.multi.base.parameter.Parameter;

/** Real release jar, registered modules, actual blueprint transactions and native elevator ticks in a disposable world. */
@Mod(modid = "elevatorblueprintprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class ElevatorBlueprintGameProbe {
    private final Path output = Paths.get(System.getProperty("elevator.probe.output"));
    private final List<String> report = new ArrayList<>();
    private boolean ready, launched;
    private volatile boolean finished;
    private WorldServer world;
    private EntityPlayerMP player;
    private TileEntitySpaceElevator host;
    private BaseMetaTileEntity hostTile;
    private BlockPos modulePosition;
    private BlueprintData moduleBlueprint;
    private TileEntityModuleBase retired;
    private int ticks, phase, since, checks;
    private BlockPos cancelAt;
    private ForgeChunkManager.Ticket chunks;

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

    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        ForgeChunkManager.setForcedChunkLoadingCallback(this, (List<ForgeChunkManager.Ticket> old, net.minecraft.world.World loadedWorld) -> {
            for (ForgeChunkManager.Ticket ticket : old) ForgeChunkManager.releaseTicket(ticket);
        });
        ready = true;
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent public void client(TickEvent.ClientTickEvent event) {
        if (!ready || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.pauseOnLostFocus = false;
        try {
            if (finished) { mc.shutdown(); return; }
            if (!launched) {
                launched = true;
                WorldSettings settings = new WorldSettings(22102026L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
                settings.func_82750_a("2;7;1;");
                mc.launchIntegratedServer("ElevatorBlueprintProbe-" + System.currentTimeMillis(), "Disposable elevator blueprint test", settings);
            } else if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame() && mc.theWorld != null) mc.displayGuiScreen(null);
        } catch (Throwable failure) { finish(failure); }
    }

    @SubscribeEvent public void cancel(BlockEvent.PlaceEvent event) {
        if (cancelAt != null && event.x == cancelAt.x && event.y == cancelAt.y && event.z == cancelAt.z) event.setCanceled(true);
    }

    @SubscribeEvent public void server(TickEvent.ServerTickEvent event) {
        if (!ready || finished || event.phase != TickEvent.Phase.END) return;
        try {
            world = DimensionManager.getWorld(0);
            if (world == null || world.playerEntities.isEmpty()) return;
            player = (EntityPlayerMP) world.playerEntities.get(0);
            if (++ticks > 1600 || phase > 0 && ticks - since > 240) throw new AssertionError("Native elevator timeout phase=" + phase);
            if (phase == 0) {
                player.capabilities.isCreativeMode = true;
                player.setPositionAndUpdate(128, 105, 128);
                chunks = ForgeChunkManager.requestTicket(this, world, ForgeChunkManager.Type.NORMAL);
                require(chunks != null, "Disposable test chunk ticket allocated");
                for (int x = 5; x <= 12; x++) for (int z = 5; z <= 12; z++) load(x, z);
                variants();
                player.inventory.setInventorySlotContents(player.inventory.currentItem, new ItemStack(FactoryAutomation.blueprintTool));
                buildHost(); next(); return;
            }
            host.setEUVar(1_000_000_000L);
            TileEntityModuleBase current = module();
            if (phase == 1 && current.isConnected() && current.getEUVar() > 0) {
                require(true, "Original native module connects and receives elevator power");
                setParallel(current, 2);
                moduleBlueprint = BlueprintCapture.machine(player, modulePosition);
                setParallel(current, 1);
                retired = current;
                place(moduleBlueprint, modulePosition, 0);
                require(module() != retired && !retired.isConnected() && !host.mProjectModuleHatches.contains(retired), "Reconfigure retires old module and replaces elevator reference immediately");
                require(parallel(module()) == 2, "Connected module preserves blueprint parallel setting");
                next();
            } else if (phase == 2 && current.isConnected() && current.getEUVar() > 0) {
                require(BlueprintUndo.execute(player), "Native blueprint undo succeeds on powered idle module");
                require(parallel(module()) == 1 && host.mProjectModuleHatches.contains(module()), "Undo restores configuration and elevator references");
                next();
            } else if (phase == 3 && current.isConnected()) {
                cancelAt = modulePosition;
                boolean rejected = false;
                try { place(moduleBlueprint, modulePosition, 0); } catch (RuntimeException expected) { rejected = true; }
                finally { cancelAt = null; }
                require(rejected && parallel(module()) == 1, "Denied native placement rolls back module configuration");
                require(host.mProjectModuleHatches.contains(module()), "Failure rollback rebuilds native elevator module reference");
                next();
            } else if (phase == 4 && current.isConnected()) {
                retired = current;
                BlockPos sample = new BlockPos(192, 100, 192);
                world.setBlock(sample.x, sample.y, sample.z, GregTechAPI.sBlockCasingsSE, 0, 2);
                place(BlueprintCapture.region(player, sample, sample), modulePosition, 0);
                require(!retired.isConnected() && host.mProjectModuleHatches.isEmpty(), "Replacing a module with casing detaches its old object");
                place(moduleBlueprint, modulePosition, 0);
                require(host.mProjectModuleHatches.contains(module()), "Module added to an empty slot is discovered without an old connection");
                next();
            } else if (phase == 5 && current.isConnected() && current.getEUVar() > 0) {
                hostTile.disableWorking();
                place(moduleBlueprint, modulePosition, 0);
                next();
            } else if (phase == 6 && ticks - since > 30) {
                require(!current.isConnected() && !hostTile.isAllowedToWork(), "Reconfigure respects a stopped elevator");
                hostTile.enableWorking(); next();
            } else if (phase == 7 && current.isConnected()) {
                require(current.getEUVar() > 0, "Restarted host reconnects and powers the restored module");
                BlockPos sample = new BlockPos(200, 100, 200);
                int highId = -1;
                for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) {
                    IMetaTileEntity meta = GregTechAPI.METATILEENTITIES[id];
                    if (meta instanceof TileEntityModuleAssembler && ((TileEntityModuleBase) meta).getNeededMotorTier() > host.getMotorTier()) { highId = id; break; }
                }
                require(highId > 0, "Native higher motor tier module is registered");
                placeMachine(sample, highId, ForgeDirection.NORTH);
                place(BlueprintCapture.region(player, sample, sample), modulePosition, 0);
                next();
            } else if (phase == 8 && ticks - since > 30) {
                require(!current.isConnected() && current.getEUVar() == 0, "Insufficient motor tier cannot connect or power a copied module");
                require(BlueprintUndo.execute(player), "Undo after motor tier mismatch succeeds");
                next();
            } else if (phase == 9 && current.isConnected()) {
                require(current.getEUVar() > 0 && parallel(current) == 2, "Final undo reconnects original tier and restores settings");
                finish(null);
            }
        } catch (Throwable failure) { finish(failure); }
    }

    private void variants() throws Exception {
        int tested = 0;
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) {
            IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
            if (!(prototype instanceof TileEntityModuleAssembler) && !(prototype instanceof TileEntityModuleMiner)
                && !(prototype instanceof TileEntityModulePump)) continue;
            BlockPos source = new BlockPos(240 + tested * 12, 100, 128), target = new BlockPos(source.x, 100, 160);
            for (int x = source.x / 16 - 1; x <= source.x / 16 + 1; x++) for (int z = 7; z <= 11; z++) load(x, z);
            BaseMetaTileEntity tile = placeMachine(source, id, ForgeDirection.NORTH);
            TileEntityModuleBase nativeModule = (TileEntityModuleBase) tile.getMetaTileEntity();
            nativeModule.construct(new ItemStack(Items.stick), false);
            hatches(nativeModule);
            inputs(((IParametrized) nativeModule).getParameters());
            if (nativeModule instanceof TileEntityModuleMiner) {
                TileEntityModuleMiner miner = (TileEntityModuleMiner) nativeModule;
                miner.isWhitelisted = true;
                miner.filterInventory.setStackInSlot(7, new ItemStack(Blocks.diamond_ore));
            }
            nativeModule.setEUVar(777777);
            BlueprintData data = BlueprintData.decode(BlueprintCapture.machine(player, source).encode());
            require(data.cells.size() == 10, "Native " + prototype.getClass().getSimpleName() + " captures exact module footprint");
            player.capabilities.isCreativeMode = false;
            player.inventory.setInventorySlotContents(player.inventory.currentItem, new ItemStack(FactoryAutomation.blueprintTool));
            BlueprintPlan plan = new BlueprintPlan(player, data, target, tested % 4);
            for (BlueprintBill.Entry entry : plan.bill.entries) {
                require(entry.item.getItem() != new ItemStack(Blocks.diamond_ore).getItem(), "Ghost mining filter is not charged as physical ore");
                ItemStack paid = entry.item.copy(); paid.stackSize = entry.required;
                require(player.inventory.addItemStackToInventory(paid), "Test inventory contains actual module materials");
            }
            plan.query(player);
            require(BlueprintPlacement.execute(player, plan).complete, "Survival capture/encode/rotate/place succeeds for " + id);
            BlueprintData.Cell controller = data.cellAt(new BlockPos(0, 0, 0));
            BlockPos controllerAt = data.place(new BlockPos(0, 0, 0), target, tested % 4);
            BlueprintData.Cell actual = BlueprintState.capture(world, controllerAt, controllerAt, player);
            require(BlueprintState.restored(controller, actual), "Native module parameter/filter verification succeeds for " + id);
            TileEntityModuleBase copy = (TileEntityModuleBase) ((BaseMetaTileEntity) world.getTileEntity(controllerAt.x, controllerAt.y, controllerAt.z)).getMetaTileEntity();
            require(!copy.isConnected() && copy.getEUVar() == 0, "Detached copy does not inherit source power or connection");
            if (copy instanceof TileEntityModuleMiner) require(((TileEntityModuleMiner) copy).isWhitelisted
                && ((TileEntityModuleMiner) copy).filterInventory.getStackInSlot(7) != null, "Native mining filter survives real placement");
            player.capabilities.isCreativeMode = true;
            tested++;
        }
        require(tested == 9, "All three tiers of assembler, miner and pump tested");
    }

    private void buildHost() throws Exception {
        BlockPos origin = new BlockPos(128, 100, 128);
        hostTile = placeMachine(origin, id(TileEntitySpaceElevator.class), ForgeDirection.NORTH);
        host = (TileEntitySpaceElevator) hostTile.getMetaTileEntity();
        host.construct(new ItemStack(Items.stick), false);
        Map<IStructureElement<?>, List<BlockPos>> candidates = new IdentityHashMap<>();
        host.getStructureDefinition().iterate("main", world, host.getExtendedFacing(), origin.x, origin.y, origin.z, 17, 39, 14,
            IStructureWalker.ignoreBlockUnloaded((element, w, x, y, z, a, b, c) -> {
                if (w.getBlock(x, y, z) == GregTechAPI.sBlockCasingsSE && w.getBlockMetadata(x, y, z) == 0)
                    candidates.computeIfAbsent(element, ignored -> new ArrayList<>()).add(new BlockPos(x, y, z));
                return true;
            }));
        int moduleId = id(TileEntityModuleAssembler.TileEntityModuleAssemblerT1.class);
        outer: for (Map.Entry<IStructureElement<?>, List<BlockPos>> candidate : candidates.entrySet()) {
            BlockPos slot = candidate.getValue().get(0);
            BaseMetaTileEntity tile = placeMachine(slot, moduleId, ForgeDirection.NORTH);
            @SuppressWarnings("unchecked") IStructureElement<TileEntitySpaceElevator> element = (IStructureElement<TileEntitySpaceElevator>) candidate.getKey();
            if (element.check(host, world, slot.x, slot.y, slot.z)) {
                for (BlockPos position : candidate.getValue()) {
                    if (!position.equals(slot)) world.setBlock(slot.x, slot.y, slot.z, GregTechAPI.sBlockCasingsSE, 0, 2);
                    for (ForgeDirection facing : new ForgeDirection[] {ForgeDirection.NORTH, ForgeDirection.SOUTH, ForgeDirection.EAST, ForgeDirection.WEST}) {
                        tile = placeMachine(position, moduleId, facing);
                        TileEntityModuleBase module = (TileEntityModuleBase) tile.getMetaTileEntity();
                        boolean matches = true;
                        for (BlockPos p : shell(module)) matches &= world.getBlock(p.x, p.y, p.z) == GregTechAPI.sBlockCasingsSE && world.getBlockMetadata(p.x, p.y, p.z) == 0;
                        if (matches) { modulePosition = position; hatches(module); break outer; }
                    }
                    world.setBlock(position.x, position.y, position.z, GregTechAPI.sBlockCasingsSE, 0, 2);
                }
            }
            world.setBlock(slot.x, slot.y, slot.z, GregTechAPI.sBlockCasingsSE, 0, 2);
        }
        require(modulePosition != null, "Found a native elevator module slot and orientation without changing the host geometry");
        require(host.checkStructure(true, hostTile), "Native space elevator forms with copied-module test slot");
        require(module().checkStructure(true, module().getBaseMetaTileEntity()), "Native host module forms");
        hostTile.enableWorking();
        host.setEUVar(1_000_000_000L);
    }

    private void hatches(TileEntityModuleBase module) {
        List<BlockPos> shell = shell(module);
        placeMachine(shell.get(0), id(MTEHatchInputBus.class), ForgeDirection.NORTH);
        placeMachine(shell.get(1), id(MTEHatchOutputBus.class), ForgeDirection.NORTH);
        placeMachine(shell.get(2), id(MTEHatchOutput.class), ForgeDirection.NORTH);
    }

    private List<BlockPos> shell(TileEntityModuleBase module) {
        BaseMetaTileEntity base = (BaseMetaTileEntity) module.getBaseMetaTileEntity();
        List<BlockPos> result = new ArrayList<>();
        module.getStructureDefinition().iterate("main", world, module.getExtendedFacing(), base.xCoord, base.yCoord, base.zCoord, 0, 1, 0,
            IStructureWalker.ignoreBlockUnloaded((element, w, x, y, z, a, b, c) -> { result.add(new BlockPos(x, y, z)); return true; }));
        return result;
    }

    private BaseMetaTileEntity placeMachine(BlockPos p, int id, ForgeDirection facing) {
        world.setBlock(p.x, p.y, p.z, GregTechAPI.sBlockMachines, 0, 2);
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(p.x, p.y, p.z);
        if (tile.getMetaTileEntity() != null) tile.getMetaTileEntity().onRemoval();
        tile.setInitialValuesAsNBT(new NBTTagCompound(), (short) id);
        tile.setOwnerName(player.getCommandSenderName()); tile.setOwnerUuid(player.getUniqueID()); tile.setFrontFacing(facing);
        if (tile.getMetaTileEntity() instanceof TileEntityModuleBase) ((TileEntityModuleBase) tile.getMetaTileEntity()).setExtendedFacing(ExtendedFacing.of(facing));
        return tile;
    }

    private static int id(Class<?> type) {
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) if (GregTechAPI.METATILEENTITIES[id] != null && GregTechAPI.METATILEENTITIES[id].getClass() == type) return id;
        throw new AssertionError("Native machine not registered: " + type.getName());
    }

    private void place(BlueprintData data, BlockPos at, int rotation) {
        require(BlueprintPlacement.execute(player, new BlueprintPlan(player, data, at, rotation)).complete, "Blueprint transaction completes");
    }
    private void load(int x, int z) {
        world.theChunkProviderServer.loadChunk(x, z);
        ForgeChunkManager.forceChunk(chunks, new ChunkCoordIntPair(x, z));
    }
    private TileEntityModuleBase module() { return (TileEntityModuleBase) ((BaseMetaTileEntity) world.getTileEntity(modulePosition.x, modulePosition.y, modulePosition.z)).getMetaTileEntity(); }
    private static void inputs(Iterable<Parameter<?, ?>> parameters) {
        for (Parameter<?, ?> parameter : parameters) {
            if (!parameter.shouldShowInGui()) continue;
            if (parameter instanceof CompositeParameter) inputs(((CompositeParameter) parameter).getValue());
            else if (parameter instanceof IntegerParameter) ((IntegerParameter) parameter).setValue(2);
        }
    }
    private static void setParallel(TileEntityModuleBase module, int value) { ((IntegerParameter) ((IParametrized) module).getParameters().get(0)).setValue(value); }
    private static int parallel(TileEntityModuleBase module) { return ((IntegerParameter) ((IParametrized) module).getParameters().get(0)).getValue(); }
    private void next() { phase++; since = ticks; System.out.println("[ElevatorProbe] phase=" + phase); }
    private void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); checks++; report.add("PASS: " + message); }
    private synchronized void finish(Throwable failure) {
        if (finished) return;
        if (failure != null) { failure.printStackTrace(); report.add("FAIL: " + failure); }
        report.add("Checks=" + checks + "; pinned full GTNH and disposable world; native module placement and elevator power ticks.");
        try { Files.createDirectories(output); Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8); }
        catch (Exception writeFailure) { writeFailure.printStackTrace(); }
        finished = true;
    }
}
