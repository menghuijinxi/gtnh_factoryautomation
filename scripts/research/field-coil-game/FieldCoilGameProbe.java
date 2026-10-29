package dev.gtnh.fieldcoilprobe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.BlockEvent;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.DetectionResult;
import dev.gtnh.factoryautomation.upgrade.GregTechUpgradeDetector;
import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;
import dev.gtnh.factoryautomation.upgrade.UpgradePreview;
import dev.gtnh.factoryautomation.upgrade.UpgradeService;
import goodgenerator.loader.Loaders;

/** Executes release-jar upgrade transactions on real registered coils in a disposable full-GTNH world. */
@Mod(modid = "fieldcoilprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class FieldCoilGameProbe {

    private final Path output = Paths.get(System.getProperty("fieldcoil.probe.output"));
    private final List<String> report = new ArrayList<>();
    private final BlockPos origin = new BlockPos(132, 100, 132);
    private boolean ready, launched;
    private volatile boolean finished;
    private int checks;
    private WorldServer world;
    private EntityPlayerMP player;
    private GregTechUpgradeDetector detector;
    private UpgradeService service;
    private Block[] coils;
    private boolean cancel;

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
        packages.remove("makamys.mclib");
        packages.add(0, "makamys.mclib");
    }

    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) {
        ready = true;
        FMLCommonHandler.instance().bus().register(this);
        MinecraftForge.EVENT_BUS.register(this);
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
                mc.launchIntegratedServer("FieldCoilProbe-" + System.currentTimeMillis(), "Disposable field coil upgrade test", settings);
            } else if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame() && mc.theWorld != null) mc.displayGuiScreen(null);
        } catch (Throwable failure) { finish(failure); }
    }

    @SubscribeEvent
    public void cancelPlacement(BlockEvent.PlaceEvent event) {
        if (cancel && event.world == world && event.x == origin.x + 2 && event.y == origin.y && event.z == origin.z) event.setCanceled(true);
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (!ready || finished || event.phase != TickEvent.Phase.END) return;
        try {
            world = DimensionManager.getWorld(0);
            if (world == null || world.playerEntities.isEmpty()) return;
            player = (EntityPlayerMP) world.playerEntities.get(0);
            coils = new Block[] { Loaders.FRF_Coil_1, Loaders.FRF_Coil_2, Loaders.FRF_Coil_3, Loaders.FRF_Coil_4 };
            player.setPositionAndUpdate(132, 105, 132);
            world.theChunkProviderServer.loadChunk(8, 8);
            detector = GregTechUpgradeDetector.create();
            service = new UpgradeService(detector);
            verify();
            finish(null);
        } catch (Throwable failure) { finish(failure); }
    }

    private void verify() {
        for (int tier = 0; tier < coils.length; tier++) {
            DetectionResult up = detector.detect(new ItemStack(coils[tier]));
            DetectionResult down = detector.detect(new ItemStack(coils[tier]), UpgradeDirection.DOWNGRADE);
            require(up.getSource() != null && up.getSource().getTier() == tier + 1, "Native coil T" + (tier + 1) + " recognized");
            require(detector.detect(new ItemStack(coils[tier], 1, 1)).getSource() == null, "Unregistered coil metadata excluded for T" + (tier + 1));
            if (tier == 0) require(down.getStatus() == DetectionResult.Status.NO_LOWER_REGISTERED, "T1 downgrade boundary");
            else require(detector.getTargetItem(down.getCandidates().get(0)).isItemEqual(new ItemStack(coils[tier - 1])), "Native previous grade T" + tier);
            if (tier == 3) require(up.getStatus() == DetectionResult.Status.NO_HIGHER_REGISTERED, "T4 upgrade boundary");
            else require(detector.getTargetItem(up.getCandidates().get(0)).isItemEqual(new ItemStack(coils[tier + 1])), "Native next grade T" + (tier + 2));
        }
        for (int tier = 0; tier < 3; tier++) {
            setup(tier, true);
            execute(tier + 1, UpgradeDirection.UPGRADE);
            require(coilInventoryCount() == 0, "Creative upgrade does not consume or recycle inventory");
            setup(tier + 1, true);
            execute(tier, UpgradeDirection.DOWNGRADE);
            require(coilInventoryCount() == 0, "Creative downgrade does not consume or recycle inventory");
        }
        setup(0, false);
        stock(1, 3);
        execute(1, UpgradeDirection.UPGRADE);
        require(count(1) == 0 && count(0) == 3, "Survival upgrade consumes three T2 and recycles three T1");

        setup(1, false);
        stock(3, 3);
        execute(3, UpgradeDirection.UPGRADE);
        require(count(3) == 0 && count(1) == 3, "Survival upgrade skips missing T3 stock and pays full group with T4");

        setup(3, false);
        stock(1, 2);
        stock(0, 3);
        execute(0, UpgradeDirection.DOWNGRADE);
        require(count(0) == 0 && count(1) == 2 && count(3) == 3, "Survival downgrade preserves insufficient T2 stock and pays full group with T1");

        setup(0, false);
        stock(1, 2);
        stock(2, 1);
        UpgradePreview insufficient = preview(UpgradeDirection.UPGRADE);
        require(insufficient.available < 3 && service.confirm(player, insufficient) == UpgradeFailure.MATERIALS, "Different insufficient grades cannot jointly pay a group");
        require(groupIs(0) && count(1) == 2 && count(2) == 1 && count(0) == 0, "Insufficient materials leave world and inventory unchanged");

        setup(0, false);
        stock(1, 3);
        UpgradePreview rollback = preview(UpgradeDirection.UPGRADE);
        cancel = true;
        try { require(service.confirm(player, rollback) == UpgradeFailure.PERMISSION, "Canceled placement rejects the upgrade transaction"); }
        finally { cancel = false; }
        require(groupIs(0) && count(1) == 3 && count(0) == 0, "Canceled placement restores all original coils and refunds exact payment");
    }

    private void setup(int tier, boolean creative) {
        cancel = false;
        for (int x = origin.x - 1; x <= origin.x + 6; x++) for (int z = origin.z - 1; z <= origin.z + 3; z++) world.setBlock(x, origin.y, z, Blocks.air, 0, 3);
        for (int i = 0; i < 3; i++) world.setBlock(origin.x + i, origin.y, origin.z, coils[tier], 0, 3);
        world.setBlock(origin.x + 3, origin.y, origin.z, Blocks.stone, 0, 3);
        world.setBlock(origin.x + 3, origin.y, origin.z + 1, coils[tier], 0, 3);
        world.setBlock(origin.x + 5, origin.y, origin.z, coils[tier], 0, 3);
        for (int slot = 0; slot < player.inventory.mainInventory.length; slot++) player.inventory.setInventorySlotContents(slot, null);
        player.inventory.currentItem = 0;
        ItemStack tool = new ItemStack(FactoryAutomation.commandItem);
        new ToolSettings(ToolSettings.DEFAULT, 1).write(tool);
        player.inventory.setInventorySlotContents(0, tool);
        player.capabilities.isCreativeMode = creative;
    }

    private UpgradePreview preview(UpgradeDirection direction) {
        UpgradePreview plan = service.preview(player, origin, true, direction);
        require(plan.failure == UpgradeFailure.READY && plan.positions.size() == 3, "Preview selects exactly three connected identical coils: " + plan.failure);
        return plan;
    }

    private void execute(int targetTier, UpgradeDirection direction) {
        Block disconnected = world.getBlock(origin.x + 5, origin.y, origin.z);
        UpgradePreview plan = preview(direction);
        require(plan.target.isItemEqual(new ItemStack(coils[targetTier])), "Preview resolves expected native target T" + (targetTier + 1));
        UpgradeFailure result = service.confirm(player, plan);
        require(result == UpgradeFailure.SUCCESS && groupIs(targetTier), "Actual connected " + direction + " reaches T" + (targetTier + 1) + ": " + result);
        require(world.getBlock(origin.x + 3, origin.y, origin.z) == Blocks.stone
            && world.getBlock(origin.x + 3, origin.y, origin.z + 1) == disconnected
            && world.getBlock(origin.x + 5, origin.y, origin.z) == disconnected, "Diagonal, disconnected and foreign blocks remain unchanged");
    }

    private boolean groupIs(int tier) {
        for (int i = 0; i < 3; i++) if (world.getBlock(origin.x + i, origin.y, origin.z) != coils[tier]
            || world.getBlockMetadata(origin.x + i, origin.y, origin.z) != 0 || world.getTileEntity(origin.x + i, origin.y, origin.z) != null) return false;
        return true;
    }

    private void stock(int tier, int amount) { player.inventory.setInventorySlotContents(tier + 1, new ItemStack(coils[tier], amount, 0)); }
    private int count(int tier) {
        int total = 0;
        for (ItemStack stack : player.inventory.mainInventory) if (stack != null && stack.isItemEqual(new ItemStack(coils[tier]))) total += stack.stackSize;
        return total;
    }
    private int coilInventoryCount() { int total = 0; for (int tier = 0; tier < coils.length; tier++) total += count(tier); return total; }
    private void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); checks++; report.add("PASS: " + message); }
    private synchronized void finish(Throwable failure) {
        if (finished) return;
        if (failure != null) { failure.printStackTrace(); report.add("FAIL: " + failure); }
        report.add("Checks=" + checks + "; GTNH 2.9.0-RC-1; real registered coils, player inventory, UpgradeService and placement events in a disposable world.");
        try { Files.createDirectories(output); Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8); }
        catch (Exception writeFailure) { writeFailure.printStackTrace(); }
        finished = true;
    }
}
