package dev.gtnh.toolbagprobe;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Teleporter;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;

import org.lwjgl.input.Keyboard;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.client.ToolBagClient;
import dev.gtnh.factoryautomation.client.ToolBagRadialScreen;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;
import dev.gtnh.factoryautomation.toolbag.ToolBagSession;

/** Disposable full-game reproduction: native dimension/respawn packets, real R-key gate and network selection. */
@Mod(modid = "toolbagdimensionprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class ToolBagDimensionGameProbe {

    private final Path output = Paths.get(System.getProperty("toolbag.probe.output"));
    private final boolean expectedBroken = Boolean.getBoolean("toolbag.probe.expectBroken");
    private final List<String> report = new ArrayList<>();
    private boolean ready, launched;
    private volatile boolean finished;
    private volatile int action, completed;
    private int selection, actionDimension;
    private boolean eraseSnapshot;
    private int dimension, ticks, phase, since, checks;
    private EntityPlayerMP player, original;
    private Object lastClient;

    @Mod.EventHandler public void constructed(FMLConstructionEvent event) throws Exception {
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical = Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded = Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)), "Test MCLib versions match");
        Class.forName("net.sf.cglib.proxy.NoOp");
        @SuppressWarnings("unchecked") List<String> packages = (List<String>) field(helper, "existingLibPackages").get(null);
        packages.remove("makamys.mclib"); packages.add(0, "makamys.mclib");
    }

    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        dimension = DimensionManager.getNextFreeDimId();
        DimensionManager.registerDimension(dimension, 0);
        ready = true; FMLCommonHandler.instance().bus().register(this);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void client(TickEvent.ClientTickEvent event) {
        if (!ready || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.pauseOnLostFocus = false;
        try {
            if (finished) { mc.shutdown(); return; }
            if (!launched) {
                launched = true;
                WorldSettings settings = new WorldSettings(23102026L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
                settings.func_82750_a("2;7;1;");
                mc.launchIntegratedServer("ToolBagDimensionProbe-" + System.currentTimeMillis(), "Disposable tool bag dimension test", settings);
                return;
            }
            if (mc.theWorld == null || mc.thePlayer == null) return;
            if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) mc.displayGuiScreen(null);
            if (action == completed || mc.thePlayer.dimension != actionDimension || mc.currentScreen != null) return;
            ItemStack held = mc.thePlayer.getHeldItem();
            if (!ToolBagContents.isBag(held) && !ToolBagSession.isEquipped(held)) return;
            // Integrated server/client Entity.equals share entity IDs in the static WeakHashMap. Isolate this
            // client's cache lookup while testing, as it would be in a separate multiplayer client process.
            int clientId = mc.thePlayer.getEntityId();
            mc.thePlayer.setEntityId(clientId + 100_000_000);
            try {
            if (lastClient != null && lastClient != mc.thePlayer) require(true, "Native travel/respawn replaced the client player");
            lastClient = mc.thePlayer;
            ToolBagClient controls = (ToolBagClient) field(FactoryAutomation.proxy.getClass(), "toolBags").get(FactoryAutomation.proxy);
            Class<?> keyboard = Class.forName("org.lwjglx.input.Keyboard");
            Field keyboardState = field(keyboard, "sdlKeyPressedArray");
            ByteBuffer nativeKeys = (ByteBuffer) keyboardState.get(null);
            ByteBuffer keys = ByteBuffer.allocate(nativeKeys.limit());
            for (int i = 0; i < nativeKeys.limit(); i++) keys.put(i, nativeKeys.get(i));
            int keyIndex = ((Integer) Class.forName("org.lwjglx.input.KeyCodes")
                .getMethod("lwjglToSdlScancode", int.class).invoke(null, Keyboard.KEY_R)).intValue();
            keyboardState.set(null, keys);
            try {
                keys.put(keyIndex, (byte) 0); controls.tick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));
                // Drain preceding network snapshots before explicitly testing loss of local custody. Integrated
                // networking can otherwise deliver the preceding selection's reply after the native respawn.
                if (eraseSnapshot || expectedBroken && action > 1) {
                    require(ToolBagSession.isEquipped(held), "Recovery test still holds the real marked item");
                    ToolBagRuntime.applySnapshot(mc.thePlayer, null);
                }
                boolean hasSession = ToolBagRuntime.hasHeldBag(mc.thePlayer);
                keys.put(keyIndex, (byte) 1); controls.tick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));
                boolean opened = mc.currentScreen instanceof ToolBagRadialScreen;
                if (expectedBroken && action > 1) {
                    require(!hasSession && !opened, "Reproduced with missing client snapshot after native travel: the marked item remains but R is blocked");
                    finish(null); return;
                }
                require(opened, "R opens the wheel after lifecycle/recovery action=" + action + " clientSession=" + hasSession);
                ToolBagRadialScreen wheel = (ToolBagRadialScreen) mc.currentScreen;
                // Exercise the public release/ticket path without depending on OS focus or mouse position.
                controls.release(wheel.request(), selection);
                field(ToolBagRadialScreen.class, "finished").setBoolean(wheel, true);
                mc.displayGuiScreen(null);
                keys.put(keyIndex, (byte) 0); controls.tick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));
                completed = action;
            } finally { keyboardState.set(null, nativeKeys); }
            } finally { mc.thePlayer.setEntityId(clientId); }
        } catch (Throwable failure) { finish(failure); }
    }

    @SubscribeEvent public void server(TickEvent.ServerTickEvent event) {
        if (!ready || finished || event.phase != TickEvent.Phase.END) return;
        try {
            MinecraftServer server = MinecraftServer.getServer();
            if (server.getConfigurationManager().playerEntityList.isEmpty()) return;
            player = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
            if (++ticks > 2200 || phase > 0 && ticks - since > 300) throw new AssertionError("Timeout phase=" + phase + " action=" + action + " completed=" + completed);
            if (phase == 0) {
                player.capabilities.isCreativeMode = true; player.capabilities.allowFlying = true; player.capabilities.isFlying = true;
                player.sendPlayerAbilities(); player.setPositionAndUpdate(0, 100, 0);
                ItemStack bag = new ItemStack(FactoryAutomation.toolBag);
                ItemStack tool = new ItemStack(Items.iron_pickaxe, 1, 11);
                tool.setTagCompound(new NBTTagCompound()); tool.getTagCompound().setInteger("charge", 43210);
                ToolBagContents contents = new ToolBagContents();
                contents.set(0, new ItemStack(Blocks.cobblestone, 17)); contents.set(1, tool); contents.write(bag);
                player.inventory.currentItem = 0; player.inventory.setInventorySlotContents(0, bag);
                player.inventoryContainer.detectAndSendChanges(); ask(0, false); next();
            } else if (phase == 1 && selected(0)) {
                require(player.getHeldItem().stackSize == 17, "Initial real network selection equips the stored stack");
                player.getHeldItem().stackSize -= 2; player.inventoryContainer.detectAndSendChanges();
                travel(dimension); next();
            } else if (phase == 2 && ticks - since > 20) { ask(1, false); next();
            } else if (phase == 3 && selected(1)) {
                verifyContents(); player.getHeldItem().setItemDamage(14); travel(0); next();
            } else if (phase == 4 && ticks - since > 20) { ask(0, false); next();
            } else if (phase == 5 && selected(0)) {
                require(player.getHeldItem().stackSize == 15, "Return travel preserves consumed quantity");
                original = player;
                EntityPlayerMP replacement = server.getConfigurationManager().respawnPlayer(player, 0, true);
                replacement.playerNetServerHandler.playerEntity = replacement;
                replacement.capabilities.isFlying = true; replacement.sendPlayerAbilities();
                replacement.setPositionAndUpdate(0, 100, 0); next();
            } else if (phase == 6 && ticks - since > 20) {
                require(player != original, "Native respawn replaces the server player and copies persisted custody");
                ask(1, false); next();
            } else if (phase == 7 && selected(1)) {
                verifyContents(); require(player.getHeldItem().getItemDamage() == 14, "Tool wear survives native respawn");
                ask(0, true); next();
            } else if (phase == 8 && selected(0)) { ask(-1, false); next();
            } else if (phase == 9 && completed == action && ToolBagRuntime.session(player) == null && ToolBagContents.isBag(player.getHeldItem())) {
                ToolBagContents contents = ToolBagContents.read(player.getHeldItem());
                require(contents.get(0).stackSize == 15 && contents.get(1).getItemDamage() == 14, "Returning the bag preserves exact remaining stack and tool wear");
                require(contents.get(1).getTagCompound().getInteger("charge") == 43210, "Tool NBT survives cross-dimension selection and recovery");
                require(contents.occupied() == 2 && !ToolBagSession.isEquipped(contents.get(1)), "No duplicate selected item or orphan marker remains");
                travel(dimension); next();
            } else if (phase == 10 && ticks - since > 20) { ask(0, false); next();
            } else if (phase == 11 && selected(0)) {
                require(player.getHeldItem().stackSize == 15, "Travel while holding the bag also permits subsequent R selection");
                finish(null);
            }
        } catch (Throwable failure) { finish(failure); }
    }

    private void verifyContents() {
        require(ToolBagContents.read(ToolBagRuntime.session(player).bag).get(0).stackSize == 15, "Switching returns only the unconsumed amount to storage");
        require(player.getHeldItem().getTagCompound().getInteger("charge") == 43210, "Selected tool retains custom NBT");
    }

    private boolean selected(int slot) {
        ToolBagSession session = ToolBagRuntime.session(player);
        return completed == action && session != null && session.selectedSlot == slot;
    }

    private void ask(int slot, boolean erase) {
        selection = slot; eraseSnapshot = erase; actionDimension = player.dimension; action++;
    }

    private void travel(int target) {
        WorldServer world = MinecraftServer.getServer().worldServerForDimension(target);
        world.theChunkProviderServer.loadChunk(0, 0);
        MinecraftServer.getServer().getConfigurationManager().transferPlayerToDimension(player, target, new Teleporter(world) {
            @Override public void placeInPortal(Entity entity, double x, double y, double z, float yaw) {
                entity.setLocationAndAngles(0, 100, 0, 0, 0);
                entity.motionX = entity.motionY = entity.motionZ = 0;
            }
        });
        player.setPositionAndUpdate(0, 100, 0);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }

    private void next() { phase++; since = ticks; }
    private synchronized void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message); checks++; report.add("PASS: " + message);
    }

    private synchronized void finish(Throwable failure) {
        if (finished) return;
        if (failure != null) { failure.printStackTrace(); report.add("FAIL: " + failure); }
        report.add("Checks=" + checks + "; expectedBroken=" + expectedBroken);
        try { Files.createDirectories(output); Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8); }
        catch (Exception writeFailure) { writeFailure.printStackTrace(); }
        finished = true;
    }
}
