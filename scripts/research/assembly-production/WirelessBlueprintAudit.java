package dev.gtnh.assemblyprobe;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.AEApi;
import appeng.me.helpers.AENetworkProxy;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import dev.gtnh.factoryautomation.ae.wireless.WirelessAEType;
import dev.gtnh.factoryautomation.ae.wireless.WirelessContent;
import dev.gtnh.factoryautomation.ae.wireless.WirelessHatch;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import dev.gtnh.factoryautomation.blueprint.BlueprintBill;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlacement;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintState;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Native world ticks and native GUI activation after first copy and reconfiguration of sleeping ME hatches. */
public final class WirelessBlueprintAudit {
    private static final int X = 1536, Y = 90, Z = 1536;
    private final Consumer<String> log;
    private final List<BlockPos> sources = new ArrayList<>();
    private final List<BlockPos> copies = new ArrayList<>();
    private EntityPlayerMP player;
    private TileNetworkAccessPoint access;
    private BlueprintData data;
    private UUID network;
    private int phase, ticks, since, guiIndex, nextGuiTick;

    public WirelessBlueprintAudit(Consumer<String> log) { this.log = log; }

    public void initialize(Object mod) {
        ForgeChunkManager.setForcedChunkLoadingCallback(mod, (List<ForgeChunkManager.Ticket> old, net.minecraft.world.World world) -> {
            for (ForgeChunkManager.Ticket ticket : old) ForgeChunkManager.releaseTicket(ticket);
        });
    }

    public boolean tick(WorldServer world, Object mod) throws Exception {
        if (++ticks - since > 1200) throw new AssertionError("Wireless blueprint audit timed out, phase=" + phase + ", " + statuses(world));
        if (phase == 0) {
            if (world.playerEntities.isEmpty()) return false;
            player = (EntityPlayerMP) world.playerEntities.get(0);
            player.capabilities.isCreativeMode = true;
            player.setPositionAndUpdate(X, Y + 1, Z);
            ForgeChunkManager.Ticket ticket = ForgeChunkManager.requestTicket(mod, world, ForgeChunkManager.Type.NORMAL);
            require(ticket != null, "Test chunk ticket allocated");
            for (int x = X / 16 - 1; x <= X / 16 + 4; x++) for (int z = Z / 16 - 1; z <= Z / 16 + 2; z++) {
                world.theChunkProviderServer.loadChunk(x, z);
                ForgeChunkManager.forceChunk(ticket, new ChunkCoordIntPair(x, z));
            }
            world.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
            ItemStack power = AEApi.instance().definitions().blocks().creativeEnergyController().maybeStack(1).get();
            place(world, power, new BlockPos(X, Y, Z - 8));
            place(world, AEApi.instance().definitions().blocks().controller().maybeStack(1).get(), new BlockPos(X + 1, Y, Z - 8));
            place(world, new ItemStack(WirelessContent.accessPoint), new BlockPos(X + 1, Y + 1, Z - 8));
            access = (TileNetworkAccessPoint) world.getTileEntity(X + 1, Y + 1, Z - 8);
            for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) if (GregTechAPI.METATILEENTITIES[id] instanceof WirelessHatch
                && GregTechAPI.METATILEENTITIES[id].getClass().getName().startsWith("dev.gtnh.factoryautomation.ae.wireless.")) {
                BlockPos p = new BlockPos(X + sources.size() * 3, Y, Z);
                place(world, new ItemStack(GregTechAPI.sBlockMachines, 1, id), p); sources.add(p);
            }
            require(sources.size() == 8, "All eight GT wireless variants registered");
            for (WirelessAEType type : new WirelessAEType[] {WirelessAEType.INTERFACE, WirelessAEType.DUAL_INTERFACE, WirelessAEType.DRIVE, WirelessAEType.EXPORT_BUS}) {
                BlockPos p = new BlockPos(X + sources.size() * 3, Y, Z);
                place(world, type.stack(), p); sources.add(p);
            }
            next(1); return false;
        }
        if (phase == 1) {
            if (!"online".equals(access.status())) return false;
            network = access.network();
            for (BlockPos p : sources) require(WirelessRuntime.binding(tile(world, p)).bind(network, player), "Source binds");
            next(2); return false;
        }
        if (phase == 2) {
            if (ticks - since < 80 || !online(world, sources)) return false;
            List<BlueprintData.Cell> cells = new ArrayList<>();
            BlockPos origin = new BlockPos(X, Y, Z);
            for (BlockPos p : sources) cells.add(BlueprintState.capture(world, p, origin, player));
            data = BlueprintData.decode(new BlueprintData("Wireless blueprint lifecycle audit", cells).encode());
            for (BlockPos p : sources) copies.add(new BlockPos(p.x, p.y, p.z + 16));
            player.capabilities.isCreativeMode = false;
            BlueprintPlan plan = new BlueprintPlan(player, data, new BlockPos(X, Y, Z + 16), 0);
            int slot = 0;
            for (BlueprintBill.Entry entry : plan.bill.entries) { ItemStack stock = entry.item.copy(); stock.stackSize = entry.required; player.inventory.setInventorySlotContents(slot++, stock); }
            require(BlueprintPlacement.execute(player, plan).complete, "First survival copy completes");
            next(3); return false;
        }
        if (phase == 3 || phase == 4) {
            if (ticks - since < 100 || !online(world, copies)) return false;
            if (!verifyGui(world)) return false;
            if (phase == 4) {
                require(online(world, sources), "Source devices remain online");
                log.accept("PASS: eight GT wireless hatch variants and four AE devices remain online after capture/encode/decode, first survival placement, and survival reapplication over sleeping hatches. All twelve copied blocks open their native UI with a real server player after both placements. Original endpoints stay online; old GT proxies are invalidated.");
                return true;
            }
            int sleeping = 0;
            List<AENetworkProxy> previous = new ArrayList<>();
            for (BlockPos p : copies) if (tile(world, p) instanceof BaseMetaTileEntity base) {
                if (base.isTickDisabled()) sleeping++;
                previous.add(base.getProxy());
            }
            require(sleeping >= 2, "Native basic ME hatches have actually disabled idle ticks");
            BlueprintPlan plan = new BlueprintPlan(player, data, new BlockPos(X, Y, Z + 16), 0);
            require(plan.bill.entries.isEmpty(), "Reapplication needs no extra blocks");
            require(BlueprintPlacement.execute(player, plan).complete, "Reapplication completes");
            for (AENetworkProxy proxy : previous) require(proxy.getNode() == null, "Replaced GT AE proxy has no live node");
            for (BlockPos p : copies) if (tile(world, p) instanceof BaseMetaTileEntity base) require(!base.isTickDisabled(), "Reconfigured hatch resumes native ticks");
            log.accept("PASS: first copy online with native UI; reapplication resumes " + sleeping + " genuinely sleeping GT hatches and retires all eight old AE proxies.");
            next(4); return false;
        }
        throw new AssertionError("Unexpected phase");
    }

    private boolean verifyGui(WorldServer world) {
        if (ticks < nextGuiTick) return false;
        player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
        BlockPos p = copies.get(guiIndex);
        TileEntity tile = tile(world, p);
        player.setPositionAndUpdate(p.x + 0.5, p.y + 1, p.z + 0.5);
        if (tile instanceof BaseMetaTileEntity base) {
            require(base.isUseableByPlayer(player), "Native GT UI access/tick checks pass: " + base.getMetaTileID());
            require(base.onRightclick(player, ForgeDirection.NORTH, 0.5F, 0.5F, 0.5F), "Native GT right click handled");
        } else world.getBlock(p.x, p.y, p.z).onBlockActivated(world, p.x, p.y, p.z, player, 2, 0.5F, 0.5F, 0.5F);
        require(player.openContainer != player.inventoryContainer, "Right click opens native container: " + p + ", " + tile.getClass().getName() + ", index=" + guiIndex);
        log.accept("PASS: native right click opens " + player.openContainer.getClass().getName() + ", device=" + guiIndex + ", phase=" + phase);
        player.closeScreen();
        nextGuiTick = ticks + 10;
        return ++guiIndex == copies.size();
    }

    private void place(WorldServer world, ItemStack stack, BlockPos p) {
        require(((ItemBlock) stack.getItem()).placeBlockAt(stack, player, world, p.x, p.y, p.z, 1, 0.5F, 0.5F, 0.5F, 0), "Native placement succeeds");
    }
    private static TileEntity tile(WorldServer world, BlockPos p) { return world.getTileEntity(p.x, p.y, p.z); }
    private boolean online(WorldServer world, List<BlockPos> positions) { for (BlockPos p : positions) if (!"online".equals(WirelessRuntime.binding(tile(world, p)).status())) return false; return true; }
    private String statuses(WorldServer world) { StringBuilder result = new StringBuilder(); for (BlockPos p : copies.isEmpty() ? sources : copies) result.append(p).append('=').append(WirelessRuntime.binding(tile(world, p)).status()).append(' '); return result.toString(); }
    private void next(int value) { phase = value; since = ticks; guiIndex = 0; log.accept("Wireless blueprint phase=" + phase + ", tick=" + ticks); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
