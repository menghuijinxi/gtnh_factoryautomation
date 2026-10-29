package dev.gtnh.blueprintverticalprobe;

import java.lang.reflect.Field;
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
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.alignment.enumerable.Rotation;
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
import dev.gtnh.factoryautomation.blueprint.BlueprintGeometry;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlacement;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintRotation;
import dev.gtnh.factoryautomation.blueprint.BlueprintState;
import dev.gtnh.factoryautomation.blueprint.BlueprintTool;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.casing.Casings;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.common.tileentities.machines.multi.MTENaquadahFuelRefinery;

/** Full GTNH native refinery capture, six-facing focus, real placement and reformation in a disposable world. */
@Mod(modid = "blueprintverticalprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class BlueprintVerticalGameProbe {

    private final Path output = Paths.get(System.getProperty("blueprintvertical.probe.output"));
    private final List<String> report = new ArrayList<>();
    private boolean ready, launched;
    private volatile boolean finished;
    private WorldServer world;
    private EntityPlayerMP player;
    private int checks;
    private final BlockPos source = new BlockPos(128, 100, 128);
    private final BlockPos destination = new BlockPos(208, 64, 208);
    private final BlockPos reverse = new BlockPos(288, 64, 288);
    private int refineryId;

    @Mod.EventHandler
    public void constructed(FMLConstructionEvent event) throws Exception {
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical = Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded = Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)), "Test MCLib versions match");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field field = helper.getDeclaredField("existingLibPackages");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> packages = (List<String>) field.get(null);
        packages.remove("makamys.mclib"); packages.add(0, "makamys.mclib");
    }

    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) {
        ready = true;
        FMLCommonHandler.instance().bus().register(this);
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) {
        if (!ready || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.pauseOnLostFocus = false;
        try {
            if (finished) { mc.shutdown(); return; }
            if (!launched) {
                launched = true;
                WorldSettings settings = new WorldSettings(29102026L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
                settings.func_82750_a("2;7;1;");
                mc.launchIntegratedServer("BlueprintVerticalProbe-" + System.currentTimeMillis(), "Disposable blueprint vertical test", settings);
            } else if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame() && mc.theWorld != null) mc.displayGuiScreen(null);
        } catch (Throwable failure) { finish(failure); }
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (!ready || finished || event.phase != TickEvent.Phase.END) return;
        try {
            world = DimensionManager.getWorld(0);
            if (world == null || world.playerEntities.isEmpty()) return;
            player = (EntityPlayerMP) world.playerEntities.get(0);
            player.capabilities.isCreativeMode = true;
            player.setPositionAndUpdate(128, 105, 124);
            for (int x = 6; x <= 20; x++) for (int z = 6; z <= 20; z++) world.theChunkProviderServer.loadChunk(x, z);
            refineryId = id(MTENaquadahFuelRefinery.class);
            require(refineryId > 0, "Native Naquadah Fuel Refinery registered as machine ID " + refineryId);
            verify();
            finish(null);
        } catch (Throwable failure) { finish(failure); }
    }

    private void verify() throws Exception {
        BaseMetaTileEntity sourceTile = machine(source, refineryId, ExtendedFacing.DEFAULT);
        MTENaquadahFuelRefinery original = (MTENaquadahFuelRefinery) sourceTile.getMetaTileEntity();
        original.construct(new ItemStack(Items.stick), false);
        List<BlockPos> casingSlots = new ArrayList<>();
        original.getStructureDefinition().iterate(original.mName, world, original.getExtendedFacing(), source.x, source.y, source.z, 13, 13, 0,
            IStructureWalker.ignoreBlockUnloaded((element, w, x, y, z, a, b, c) -> {
                if (w.getBlock(x, y, z) == Casings.NaquadahFuelRefineryCasing.getBlock()
                    && w.getBlockMetadata(x, y, z) == Casings.NaquadahFuelRefineryCasing.getBlockMeta()) casingSlots.add(new BlockPos(x, y, z));
                return true;
            }));
        require(casingSlots.size() >= 470, "Native construct supplies refinery casings");
        Class<?>[] hatches = { MTEHatchMaintenance.class, MTEHatchInputBus.class, MTEHatchInput.class,
            MTEHatchOutput.class, MTEHatchEnergy.class, MTEHatchDynamo.class };
        for (int i = 0; i < hatches.length; i++) machine(casingSlots.get(i), id(hatches[i]), ExtendedFacing.DEFAULT);
        require(original.checkStructure(true, sourceTile), "Source native refinery forms with six actual hatches");
        BlueprintData captured = BlueprintData.decode(BlueprintCapture.machine(player, source).encode());
        require(captured.machineCapture && captured.controller != null && captured.frontFacing == 2, "Whole refinery blueprint captures and serializes its north-facing controller");
        require(captured.cells.size() > 900, "Whole structure contains native casings, glass, coils, frames and hatches");
        ItemStack tool = new ItemStack(FactoryAutomation.blueprintTool);
        player.inventory.currentItem = 0;
        player.inventory.setInventorySlotContents(0, tool);
        NBTTagCompound tag = BlueprintTool.tag(tool);
        tag.setBoolean("machineFollowRotation", true);
        BlueprintTool.write(tool, tag);
        BlueprintTool.save(tool, captured);

        int cases = 0;
        for (ForgeDirection direction : ForgeDirection.VALID_DIRECTIONS) {
            for (Rotation roll : new Rotation[] { Rotation.NORMAL, Rotation.CLOCKWISE }) {
                ExtendedFacing targetFrame = ExtendedFacing.of(direction, roll, Flip.NONE);
                clear(captured, destination);
                BaseMetaTileEntity target = machine(destination, refineryId, targetFrame);
                // The normal player ray trace hits the existing controller; no projection helper is replaced.
                lookAt(destination, direction);
                int rotation = BlueprintTool.projectionRotation(player, tool, captured);
                BlockPos anchor = BlueprintTool.anchor(player, tool, captured, rotation);
                require(captured.place(captured.controller.relative, anchor, rotation).equals(destination), "Focus pins controller for " + targetFrame);
                require(rotation == BlueprintRotation.between(ExtendedFacing.DEFAULT, targetFrame), "Focus resolves native full frame for " + targetFrame);
                if (direction == ForgeDirection.UP || direction == ForgeDirection.DOWN)
                    require(!nativeCoordinatesMatch(captured, destination, anchor, 0, targetFrame), "Old horizontal-only transform misses vertical structure for " + targetFrame);
                require(nativeCoordinatesMatch(captured, destination, anchor, rotation, targetFrame), "Projection coordinates agree with StructureLib for " + targetFrame);
                if (cases == 0) {
                    require(BlueprintTool.toggleFixed(player, tool), "Vertical projection can be fixed");
                    require(BlueprintTool.projectionRotation(player, tool, captured) == rotation, "Fixed projection preserves full transform");
                    require(!BlueprintTool.toggleFixed(player, tool), "Fixed projection can resume following");
                }
                ContainerBlueprint confirmation = new ContainerBlueprint(false, player, anchor);
                confirmation.lockProjectionRotation(rotation);
                require(confirmation.summary.getInteger("rotation") == rotation, "Confirmation retains spatial transform for " + targetFrame);
                BlueprintPlan plan = new BlueprintPlan(player, captured, anchor, rotation);
                require(plan.kept >= 1 && plan.added > 800, "Existing controller retained and native body planned for " + targetFrame);
                boolean survival = direction == ForgeDirection.UP && roll == Rotation.NORMAL;
                if (survival) {
                    for (int slot = 1; slot < player.inventory.mainInventory.length; slot++) player.inventory.setInventorySlotContents(slot, null);
                    for (BlueprintBill.Entry entry : plan.bill.entries) {
                        int remaining = entry.required;
                        while (remaining > 0) {
                            ItemStack payment = entry.item.copy(); payment.stackSize = Math.min(remaining, payment.getMaxStackSize());
                            remaining -= payment.stackSize;
                            require(player.inventory.addItemStackToInventory(payment) && payment.stackSize == 0, "Survival payment fits native inventory");
                        }
                    }
                    player.capabilities.isCreativeMode = false;
                }
                require(BlueprintPlacement.execute(player, plan).complete, "Real release-jar blueprint placement completes for " + targetFrame);
                player.capabilities.isCreativeMode = true;
                BaseMetaTileEntity placed = (BaseMetaTileEntity) world.getTileEntity(destination.x, destination.y, destination.z);
                MTENaquadahFuelRefinery copy = (MTENaquadahFuelRefinery) placed.getMetaTileEntity();
                require(BlueprintRotation.between(targetFrame, copy.getExtendedFacing()) == 0, "Actual controller alignment matches projection for " + targetFrame);
                require(copy.checkStructure(true, placed), "Copied native refinery reforms for " + targetFrame);
                int hatchCount = 0;
                for (BlueprintData.Cell cell : captured.cells) if (cell.settings.hasKey("machine") && cell != captured.controller) {
                    BlockPos p = captured.place(cell.relative, anchor, rotation);
                    BaseMetaTileEntity hatch = (BaseMetaTileEntity) world.getTileEntity(p.x, p.y, p.z);
                    require(hatch.getFrontFacing().ordinal() == BlueprintGeometry.facing(cell.settings.getCompoundTag("config").getByte("mFacing"), rotation), "Native hatch faces transformed side for " + targetFrame);
                    hatchCount++;
                }
                require(hatchCount == 6, "All six hatch orientations checked for " + targetFrame);
                if (survival) {
                    for (BlueprintBill.Entry entry : plan.bill.entries) require(amount(entry.item) == 0, "Survival vertical build debits exact required items");
                    BlueprintData vertical = BlueprintData.decode(BlueprintCapture.machine(player, destination).encode());
                    clear(vertical, reverse);
                    int back = BlueprintRotation.between(copy.getExtendedFacing(), ExtendedFacing.DEFAULT);
                    BlockPos c = vertical.rotatedPosition(vertical.controller.relative, back);
                    BlockPos backAnchor = new BlockPos(reverse.x - c.x, reverse.y - c.y, reverse.z - c.z);
                    require(BlueprintPlacement.execute(player, new BlueprintPlan(player, vertical, backAnchor, back)).complete, "Captured vertical blueprint rotates back to horizontal and places");
                    BaseMetaTileEntity backTile = (BaseMetaTileEntity) world.getTileEntity(reverse.x, reverse.y, reverse.z);
                    require(((MTENaquadahFuelRefinery) backTile.getMetaTileEntity()).checkStructure(true, backTile), "Recaptured vertical-to-horizontal refinery reforms");
                }
                cases++;
            }
        }
        require(cases == 12, "All six controller directions with two local rolls completed");
        require(original.checkStructure(true, sourceTile), "Original source remains formed after copying");
    }

    private boolean nativeCoordinatesMatch(BlueprintData data, BlockPos target, BlockPos anchor, int rotation, ExtendedFacing frame) {
        for (BlueprintData.Cell cell : data.cells) {
            int[] local = new int[3], expected = new int[3];
            ExtendedFacing.DEFAULT.getOffsetABC(new int[] { cell.relative.x, cell.relative.y, cell.relative.z }, local);
            frame.getWorldOffset(local, expected);
            if (!data.place(cell.relative, anchor, rotation).equals(new BlockPos(target.x + expected[0], target.y + expected[1], target.z + expected[2]))) return false;
        }
        return true;
    }

    private void clear(BlueprintData data, BlockPos center) {
        for (int x = center.x - 18; x <= center.x + 18; x++) for (int y = center.y - 18; y <= center.y + 18; y++) for (int z = center.z - 18; z <= center.z + 18; z++) {
            if (!world.isAirBlock(x, y, z)) { world.removeTileEntity(x, y, z); world.setBlock(x, y, z, Blocks.air, 0, 2); }
        }
    }

    private void lookAt(BlockPos at, ForgeDirection direction) {
        double x = at.x + .5 + direction.offsetX * 5, y = at.y + .5 + direction.offsetY * 5, z = at.z + .5 + direction.offsetZ * 5;
        player.setPositionAndUpdate(x, y - 1.62, z);
        double dx = at.x + .5 - player.posX, dz = at.z + .5 - player.posZ;
        player.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.rotationPitch = direction == ForgeDirection.UP ? 90 : direction == ForgeDirection.DOWN ? -90 : 0;
    }

    private BaseMetaTileEntity machine(BlockPos at, int id, ExtendedFacing alignment) {
        world.setBlock(at.x, at.y, at.z, GregTechAPI.sBlockMachines, 0, 2);
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(at.x, at.y, at.z);
        if (tile.getMetaTileEntity() != null) tile.getMetaTileEntity().onRemoval();
        tile.setInitialValuesAsNBT(new NBTTagCompound(), (short) id);
        tile.setOwnerName(player.getCommandSenderName()); tile.setOwnerUuid(player.getUniqueID());
        tile.setFrontFacing(alignment.getDirection());
        if (tile.getMetaTileEntity() instanceof MTENaquadahFuelRefinery) ((MTENaquadahFuelRefinery) tile.getMetaTileEntity()).setExtendedFacing(alignment);
        tile.disableWorking();
        return tile;
    }

    private int amount(ItemStack item) { int total = 0; for (ItemStack stack : player.inventory.mainInventory) if (BlueprintState.matches(item, stack)) total += stack.stackSize; return total; }
    private static int id(Class<?> type) { for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) { IMetaTileEntity candidate = GregTechAPI.METATILEENTITIES[id]; if (candidate != null && candidate.getClass() == type) return id; } throw new AssertionError("Missing native machine " + type); }
    private void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); checks++; report.add("PASS: " + message); }
    private synchronized void finish(Throwable failure) {
        if (finished) return;
        if (failure != null) { failure.printStackTrace(); report.add("FAIL: " + failure); }
        report.add("Checks=" + checks + "; GTNH 2.9.0-RC-1 native refinery; real capture/focus/confirmation/payment/placement/reformation in disposable world.");
        try { Files.createDirectories(output); Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8); }
        catch (Exception writeFailure) { writeFailure.printStackTrace(); }
        finished = true;
    }
}
