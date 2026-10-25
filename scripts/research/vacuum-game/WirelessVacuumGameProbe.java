package dev.gtnh.vacuumprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import dev.gtnh.factoryautomation.vacuum.WirelessVacuumInput;
import dev.gtnh.factoryautomation.vacuum.WirelessVacuumOutput;
import dev.gtnh.factoryautomation.vacuum.WirelessVacuumEndpoint;
import dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding;
import dev.gtnh.factoryautomation.vacuum.VacuumNetworkData;
import dev.gtnh.factoryautomation.vacuum.VacuumMemoryCards;
import dev.gtnh.factoryautomation.gui.ContainerWireless;
import dev.gtnh.factoryautomation.gui.GuiWireless;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.ae.wireless.WirelessNetworkData;
import dev.gtnh.factoryautomation.ae.wireless.WirelessMemoryCards;
import dev.gtnh.factoryautomation.ae.wireless.WirelessCardData;
import dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime;
import gregtech.common.tileentities.machines.multi.nanochip.factory.VacuumFactoryGrid;
import dev.gtnh.factoryautomation.ae.wireless.WirelessInputBus;
import dev.gtnh.factoryautomation.ae.wireless.WirelessContent;
import dev.gtnh.factoryautomation.ae.wireless.TileNetworkAccessPoint;
import appeng.api.AEApi;
import appeng.api.definitions.IBlockDefinition;
import appeng.api.config.Actionable;
import appeng.api.networking.security.MachineSource;
import appeng.tile.storage.TileDrive;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.multi.nanochip.MTENanochipAssemblyComplex;
import gregtech.common.tileentities.machines.multi.nanochip.MTENanochipAssemblyModuleBase;
import gregtech.common.tileentities.machines.multi.nanochip.hatches.MTEHatchVacuumConveyor;
import gregtech.common.tileentities.machines.multi.nanochip.util.CircuitComponent;
import gregtech.common.tileentities.machines.multi.nanochip.util.CircuitComponentPacket;

/** Full-modpack validation of the release jar; creates a fresh disposable world. */
@Mod(modid = "wirelessvacuumprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class WirelessVacuumGameProbe {

    private final Path output = Paths.get(System.getProperty("vacuum.probe.output"));
    private final List<String> report = new ArrayList<>();
    private boolean launched, built;
    private volatile boolean finished;
    private int checks, ticks;
    private WorldServer world;
    private EntityPlayerMP player;
    private TileNetworkAccessPoint access;
    private MTEHatchInputBusME[] aeSources;
    private MTENanochipAssemblyComplex aeController;
    private MTEHatchVacuumConveyor[] aeOutputs;
    private boolean bound;
    private UUID primaryChannel;
    private BaseMetaTileEntity guiTile;
    private volatile boolean aeDone;
    private volatile boolean guiDone;
    private volatile Throwable guiFailure;
    private int guiPhase, guiTicks;
    private String guiCreated = "";
    private UUID redChannel;
    private volatile int repaintRequest = -2;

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
        FMLCommonHandler.instance().bus().register(this);
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.gameSettings.pauseOnLostFocus = false;
        if (finished) { mc.shutdown(); return; }
        if (!launched) {
            launched = true;
            WorldSettings settings = new WorldSettings(20261024L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
            settings.func_82750_a("2;7;1;");
            mc.launchIntegratedServer("WirelessVacuumProbe-" + System.currentTimeMillis(), "Disposable wireless vacuum test", settings);
        } else if (mc.thePlayer != null && mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            mc.displayGuiScreen(null);
        }
        if (aeDone && !guiDone && guiFailure == null) {
            try { verifyGui(mc); } catch (Throwable failure) { guiFailure = failure; }
        }
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) return;
        world = DimensionManager.getWorld(0);
        if (world == null || world.playerEntities.isEmpty() || ++ticks < 60) return;
        player = (EntityPlayerMP) world.playerEntities.get(0);
        try {
            if (aeDone && repaintRequest != -2) {
                int color = repaintRequest; repaintRequest = -2;
                bind(guiTile, null);
                spray(guiTile, color);
            }
            if (!built) { built = true; verify(); setupAePackaging(); }
            else if (!aeDone && aePackaging()) {
                player.playerNetServerHandler.setPlayerLocation(guiTile.xCoord + .5, 65, .5, 0, 0);
                player.openGui(dev.gtnh.factoryautomation.FactoryAutomation.instance, 3, world, guiTile.xCoord, 64, 0);
                aeDone = true;
            } else if (guiFailure != null) throw new AssertionError("GUI validation", guiFailure);
            else if (guiDone) finish(null);
            else if (aeDone && ticks > 1800) throw new AssertionError("GUI validation deadline exceeded");
        } catch (Throwable failure) { finish(failure); }
    }

    private void verify() throws Exception {
        int inputId = id(WirelessVacuumInput.class), outputId = id(WirelessVacuumOutput.class);
        require(inputId > 0 && outputId > 0, "Both wireless hatch prototypes registered in the release jar");
        require(!StatCollector.translateToLocal("gt.blockmachines.factoryautomation.wireless_vacuum_input.name")
            .equals("gt.blockmachines.factoryautomation.wireless_vacuum_input.name"), "Wireless hatch localization is packaged");
        recipe(inputId, ItemList.Hatch_VacuumConveyor_Input.get(1));
        recipe(outputId, ItemList.Hatch_VacuumConveyor_Output.get(1));
        packaging(inputId, outputId);
        primaryChannel = VacuumNetworkData.get().directory().create(player.getUniqueID()).id;

        BaseMetaTileEntity controllerTile = gt(0, id(MTENanochipAssemblyComplex.class));
        MTENanochipAssemblyComplex controller = (MTENanochipAssemblyComplex) controllerTile.getMetaTileEntity();
        BaseMetaTileEntity inputTile = gt(64, inputId), outputTile = gt(128, outputId);
        WirelessVacuumInput input = (WirelessVacuumInput) inputTile.getMetaTileEntity();
        WirelessVacuumOutput sender = (WirelessVacuumOutput) outputTile.getMetaTileEntity();
        input.onFirstTick(inputTile);
        sender.onFirstTick(outputTile);
        require(controller.addConveyorToMachineList(inputTile, 0), "Native complex accepts wireless input");
        require(controller.addConveyorToMachineList(outputTile, 0), "Native complex accepts wireless output");
        require(input.getNetwork() != sender.getNetwork(), "Unpainted ports stay disconnected");
        spray(inputTile, 4);
        spray(outputTile, 4);
        require(input.getNetwork() != sender.getNetwork(), "Same paint stays disconnected without a selected channel");
        bind(inputTile, primaryChannel);
        bind(outputTile, primaryChannel);
        require(input.getNetwork() == sender.getNetwork(), "Actual GT spray cans connect ports 64 blocks apart without pipes");

        CircuitComponent component = CircuitComponent.WireNiobiumTitanium;
        final int[] notifications = { 0 };
        input.addWatcher(reason -> notifications[0]++);
        sender.contents = new CircuitComponentPacket(component, 5_000_000_000L, "wireless named batch");
        sender.unifyPacket(new CircuitComponentPacket(component, 321, null));
        input.onPostTick(inputTile, 16);
        require(sender.contents != null && input.contents == null, "Transfer waits for the native 20-tick phase");
        input.onPostTick(inputTile, 17);
        require(sender.contents == null && input.contents.getNamedAmount(component, "wireless named batch") == 5_000_000_000L
            && input.contents.getAmount(component) == 5_000_000_321L, "Native transfer preserves named and unnamed components above int range");
        input.onPostTick(inputTile, 37);
        require(input.contents.getAmount(component) == 5_000_000_321L, "Repeated input ticks do not duplicate components");
        require(notifications[0] == 1, "Arriving components notify native recipe watchers once");

        BaseMetaTileEntity moduleTile = gt(192, id(MTENanochipAssemblyModuleBase.class));
        MTENanochipAssemblyModuleBase<?> module = (MTENanochipAssemblyModuleBase<?>) moduleTile.getMetaTileEntity();
        module.setBaseMulti(controller);
        require(module.addConveyorToMachineList(inputTile, 0), "Native module accepts wireless input and attaches its recipe watcher");
        require(module.addConveyorToMachineList(outputTile, 0), "Native module accepts wireless output");

        BaseMetaTileEntity extraTile = gt(256, outputId);
        WirelessVacuumOutput extra = (WirelessVacuumOutput) extraTile.getMetaTileEntity();
        extra.onFirstTick(extraTile);
        bind(extraTile, primaryChannel);
        extra.setMainController(controller);
        spray(extraTile, 4);
        sender.contents = new CircuitComponentPacket(component, 99, "pending");
        input.onPostTick(inputTile, 57);
        require(sender.contents != null && sender.contents.getAmount(component) == 99, "Duplicate colored outputs pause extraction");
        spray(extraTile, 5);
        input.onPostTick(inputTile, 77);
        require(sender.contents == null && input.contents.getNamedAmount(component, "pending") == 99, "Repainting the extra output resumes transfer immediately");
        spray(outputTile, 5);
        sender.contents = new CircuitComponentPacket(component, 71, "saved batch");
        input.onPostTick(inputTile, 97);
        require(sender.contents != null, "Mismatched spray colors retain the sender buffer");
        spray(outputTile, 4);

        NBTTagCompound saved = new NBTTagCompound();
        outputTile.writeToNBT(saved);
        world.setBlockToAir(128, 64, 0);
        require(!input.getNetwork().getElements().contains(sender), "Removing a port deletes its virtual edges");
        BaseMetaTileEntity restoredTile = gt(128, outputId);
        restoredTile.readFromNBT(saved);
        WirelessVacuumOutput restored = (WirelessVacuumOutput) restoredTile.getMetaTileEntity();
        restored.onFirstTick(restoredTile);
        restored.setMainController(controller);
        require(restoredTile.getColorization() == 4 && restored.contents.getNamedAmount(component, "saved batch") == 71,
            "Real hatch NBT restores spray color and named buffered components");
        require(primaryChannel.equals(restored.vacuumBinding().channel()), "Real hatch NBT restores independent vacuum channel");
        restored.onUnload();
        input.onPostTick(inputTile, 117);
        require(restored.contents != null && restored.contents.getAmount(component) == 71, "Unloaded ports cannot send buffered components");
        restored.onFirstTick(restoredTile);
        input.onPostTick(inputTile, 137);
        require(restored.contents == null && input.contents.getNamedAmount(component, "saved batch") == 71, "Reloaded ports reconnect and deliver the saved packet once");

        BaseMetaTileEntity otherControllerTile = gt(320, id(MTENanochipAssemblyComplex.class));
        restored.setMainController((MTENanochipAssemblyComplex) otherControllerTile.getMetaTileEntity());
        require(input.getNetwork() != restored.getNetwork(), "Different nanochip factories stay isolated with the same spray color");
        restored.setMainController(controller);
        ItemStack remover = ItemList.Spray_Color_Remover.get(1);
        player.inventory.setInventorySlotContents(player.inventory.currentItem, remover);
        require(remover.getItem().onItemUseFirst(remover, player, world, 128, 64, 0, ForgeDirection.UP.ordinal(), .5f, .5f, .5f),
            "Native spray solvent removes paint");
        require(restoredTile.getColorization() == -1 && input.getNetwork() != restored.getNetwork(), "Removing paint disconnects the wireless pair");
        world.setBlockToAir(256, 64, 0);
        for (int color = 0; color < 16; color++) {
            if (inputTile.getColorization() != color) spray(inputTile, color);
            spray(restoredTile, color);
            require(input.getNetwork() == restored.getNetwork(), "Wireless pair works with spray color " + color);
            if (color < 15) {
                spray(restoredTile, color + 1);
                require(input.getNetwork() != restored.getNetwork(), "Different paint colors stay isolated: " + color);
                spray(restoredTile, color);
            }
        }
        BaseMetaTileEntity secondInputTile = gt(384, inputId);
        WirelessVacuumInput secondInput = (WirelessVacuumInput) secondInputTile.getMetaTileEntity();
        secondInput.onFirstTick(secondInputTile);
        bind(secondInputTile, primaryChannel);
        secondInput.setMainController(controller);
        spray(secondInputTile, 15);
        restored.contents = new CircuitComponentPacket(component, 23, "single delivery");
        input.onPostTick(inputTile, 157);
        secondInput.onPostTick(secondInputTile, 157);
        require(restored.contents == null && secondInput.contents == null
            && input.contents.getNamedAmount(component, "single delivery") == 23, "Multiple inputs deliver one packet to one input without duplication");
        world.setBlockToAir(0, 64, 0);
        restored.contents = new CircuitComponentPacket(component, 17, "controller unloaded");
        input.onPostTick(inputTile, 177);
        require(restored.contents != null, "Invalidated factory controller stops wireless delivery");
        verifyChannels(inputId, outputId);
    }

    private void packaging(int inputId, int outputId) throws Exception {
        Method process = MTENanochipAssemblyComplex.class.getDeclaredMethod("processRealItemInputs");
        process.setAccessible(true);
        int x = 512;
        int[] sources = { ItemList.Hatch_Input_Bus_LV.get(1).getItemDamage(),
            ItemList.Hatch_Input_Bus_ME.get(1).getItemDamage(), id(WirelessInputBus.class) };
        for (int sourceId : sources) for (boolean wireless : new boolean[] { false, true }) {
            BaseMetaTileEntity controllerTile = gt(x, id(MTENanochipAssemblyComplex.class));
            MTENanochipAssemblyComplex controller = (MTENanochipAssemblyComplex) controllerTile.getMetaTileEntity();
            BaseMetaTileEntity busTile = gt(x + 16, sourceId);
            MTEHatchInputBus bus = (MTEHatchInputBus) busTile.getMetaTileEntity();
            BaseMetaTileEntity outputTile = gt(x + 32, wireless ? outputId : ItemList.Hatch_VacuumConveyor_Output.get(1).getItemDamage());
            MTEHatchVacuumConveyor output = (MTEHatchVacuumConveyor) outputTile.getMetaTileEntity();
            output.onFirstTick(outputTile);
            spray(busTile, 4);
            require(controller.addInputBusToMachineList(busTile, 0), "Native complex accepts packaging source " + bus.getClass().getSimpleName());
            require(controller.addConveyorToMachineList(outputTile, 0), "Native complex accepts packaging destination " + output.getClass().getSimpleName());
            spray(outputTile, 4);
            int slot = bus instanceof MTEHatchInputBusME ? ((MTEHatchInputBusME) bus).getManualSlot() : 0;
            ItemStack stock = CircuitComponent.WireNiobiumTitanium.realComponent.get();
            stock.stackSize = 47;
            bus.mInventory[slot] = stock;
            process.invoke(controller);
            require(output.contents != null && output.contents.getAmount(CircuitComponent.WireNiobiumTitanium) == 47,
                "Real item packaging: " + bus.getClass().getSimpleName() + " -> " + output.getClass().getSimpleName());
            require(bus.mInventory[slot] == null || bus.mInventory[slot].stackSize == 0, "Packaging consumes the source stack exactly once");
            output.contents = null;
            spray(busTile, 5);
            spray(outputTile, 5);
            stock = CircuitComponent.WireNiobiumTitanium.realComponent.get();
            stock.stackSize = 29;
            bus.mInventory[slot] = stock;
            process.invoke(controller);
            require(output.contents != null && output.contents.getAmount(CircuitComponent.WireNiobiumTitanium) == 29,
                "Repaint packaging: " + bus.getClass().getSimpleName() + " -> " + output.getClass().getSimpleName());
            require(bus.mInventory[slot] == null || bus.mInventory[slot].stackSize == 0, "Repaint packaging consumes the source stack exactly once");
            output.contents = null;
            spray(outputTile, 6);
            stock = CircuitComponent.WireNiobiumTitanium.realComponent.get(); stock.stackSize = 13;
            bus.mInventory[slot] = stock;
            process.invoke(controller);
            require(output.contents == null && bus.mInventory[slot].stackSize == 13, "Mismatched output paint retains unconsumed real items");
            spray(outputTile, 5);
            process.invoke(controller);
            require(output.contents != null && output.contents.getAmount(CircuitComponent.WireNiobiumTitanium) == 13,
                "Restoring the paint routes the retained items once");
            x += 64;
        }
    }

    private void bind(BaseMetaTileEntity tile, UUID channel) {
        require(((WirelessVacuumEndpoint) tile.getMetaTileEntity()).vacuumBinding().bind(channel, player), "Vacuum endpoint selects independent channel");
    }

    private WirelessSnapshot request(ContainerWireless container, int action, String channel, int number, String name) {
        return container.handle(new WirelessRequest(container.windowId, action, 0, "", channel, number, name));
    }

    private void verifyChannels(int inputId, int outputId) throws Exception {
        VacuumNetworkData data = VacuumNetworkData.get();
        BaseMetaTileEntity controlTile = gt(1536, id(MTENanochipAssemblyComplex.class));
        MTENanochipAssemblyComplex controller = (MTENanochipAssemblyComplex) controlTile.getMetaTileEntity();
        guiTile = gt(1552, inputId);
        BaseMetaTileEntity outputTile = gt(1568, outputId);
        WirelessVacuumInput input = (WirelessVacuumInput) guiTile.getMetaTileEntity();
        WirelessVacuumOutput output = (WirelessVacuumOutput) outputTile.getMetaTileEntity();
        input.onFirstTick(guiTile); output.onFirstTick(outputTile);
        input.setMainController(controller); output.setMainController(controller);
        spray(guiTile, 4); spray(outputTile, 4);
        player.setPosition(1552.5, 65, .5);
        ContainerWireless selector = new ContainerWireless(player, guiTile); selector.windowId = 123;
        WirelessSnapshot created = request(selector, WirelessRequest.CREATE, "", 0, "");
        UUID first = NetworkDirectory.parseId(created.network);
        require(created.vacuum && !created.accessPoint && first != null, "Any port creates and selects a vacuum channel without an access point");
        require(request(selector, WirelessRequest.RENAME, "", 42, "芯片蓝线").error.isEmpty(), "Port edits independent channel number and Chinese name");
        BaseMetaTileEntity redTile = gt(1584, outputId);
        ((WirelessVacuumEndpoint) redTile.getMetaTileEntity()).vacuumBinding();
        spray(redTile, 5);
        player.setPosition(1584.5, 65, .5);
        ContainerWireless redSelector = new ContainerWireless(player, redTile); redSelector.windowId = 125;
        redChannel = NetworkDirectory.parseId(request(redSelector, WirelessRequest.CREATE, "", 0, "").network);
        require(request(redSelector, WirelessRequest.RENAME, "", 43, "红色专用").error.isEmpty(), "Red vacuum port creates its own visible channel");
        player.setPosition(1552.5, 65, .5);
        WirelessSnapshot blueCatalog = request(selector, WirelessRequest.CATALOG, "", 0, "");
        require(blueCatalog.vacuumColor == 4 && blueCatalog.rows.stream().anyMatch(row -> row.network.equals(first.toString()))
            && blueCatalog.rows.stream().noneMatch(row -> row.network.equals(redChannel.toString())), "Blue vacuum selector includes same-color channels and hides red channels");
        WirelessSnapshot redSearch = selector.handle(new WirelessRequest(selector.windowId, WirelessRequest.LIST, 0, "红色专用", "", 0, ""));
        require(redSearch.rows.isEmpty() && redSearch.total == 0, "Search cannot expose another paint color's channel");
        require(!request(selector, WirelessRequest.BIND, redChannel.toString(), 0, "").error.isEmpty()
            && first.equals(input.vacuumBinding().network()), "Stale cross-color selection cannot change the vacuum port binding");
        require(!request(selector, WirelessRequest.DELETE, redChannel.toString(), 0, "").error.isEmpty()
            && data.directory().get(redChannel) != null, "Hidden cross-color channel cannot be deleted through a stale row");
        request(selector, WirelessRequest.UNBIND, "", 0, "");
        spray(guiTile, 5);
        WirelessSnapshot repainted = selector.handle(new WirelessRequest(selector.windowId, WirelessRequest.CATALOG, 1, "", "", 0, ""));
        require(repainted.vacuumColor == 5 && repainted.page == 0
            && repainted.rows.stream().anyMatch(row -> row.network.equals(redChannel.toString()))
            && repainted.rows.stream().noneMatch(row -> row.network.equals(first.toString())), "Repaint rebuilds the server catalog from page zero in the new color");
        spray(guiTile, 4);
        request(selector, WirelessRequest.BIND, first.toString(), 0, "");
        NetworkDirectory.Entry ae = WirelessNetworkData.get().directory().create(player.getUniqueID());
        require(WirelessNetworkData.get().directory().rename(ae.id, 42, "AE source"), "AE may independently reuse the same display number");
        require(!input.vacuumBinding().bind(ae.id, player), "AE identity cannot bind a vacuum port");
        bind(outputTile, first);
        require(input.getNetwork() == output.getNetwork(), "Matching channel and paint connects within the same factory");
        var position = new dev.gtnh.factoryautomation.upgrade.BlockPos(1552, 64, 0);
        var blueprint = dev.gtnh.factoryautomation.blueprint.BlueprintState.capture(world, position, position, player);
        require(blueprint.settings.hasKey(WirelessVacuumBinding.TAG), "Blueprint captures vacuum identity in its independent namespace");
        dev.gtnh.factoryautomation.blueprint.BlueprintState.verifyBinding(blueprint.settings, player);
        bind(guiTile, null);
        dev.gtnh.factoryautomation.blueprint.BlueprintState.apply(guiTile, blueprint.settings, player, 0);
        input = (WirelessVacuumInput) guiTile.getMetaTileEntity(); input.onFirstTick(guiTile); input.setMainController(controller);
        require(first.equals(input.vacuumBinding().channel()), "Blueprint reapplies vacuum channel without AE identity lookup");
        require(!selector.canInteractWith(player), "Replacing the underlying hatch invalidates an open selector");
        selector = new ContainerWireless(player, guiTile); selector.windowId = 124;
        require(selector.handle(new WirelessRequest(123, WirelessRequest.CREATE, 0, "", "", 0, "")) == null,
            "Stale window cannot mutate the directory");
        ItemStack card = AEApi.instance().definitions().items().memoryCard().maybeStack(1).get();
        player.inventory.setInventorySlotContents(player.inventory.currentItem, card);
        player.setSneaking(true); VacuumMemoryCards.interact(player, input.vacuumBinding()); player.setSneaking(false);
        require(first.equals(VacuumMemoryCards.readNetwork(card)), "Native memory card copies vacuum identity");
        bind(guiTile, null); VacuumMemoryCards.interact(player, input.vacuumBinding());
        require(first.equals(input.vacuumBinding().channel()), "Native memory card pastes vacuum identity");
        BaseMetaTileEntity placed = gt(1600, inputId);
        player.setPosition(1600.5, 65, .5);
        var placedEvent = new net.minecraftforge.event.world.BlockEvent.PlaceEvent(
            net.minecraftforge.common.util.BlockSnapshot.getBlockSnapshot(world, 1600, 64, 0), net.minecraft.init.Blocks.air, player);
        dev.gtnh.factoryautomation.ae.wireless.WirelessPlacementBinding.placed(placedEvent);
        dev.gtnh.factoryautomation.ae.wireless.WirelessPlacementBinding.tick();
        require(first.equals(WirelessVacuumBinding.of(placed).channel()), "Placement uses the first carried vacuum memory card");
        BaseMetaTileEntity canceled = gt(1616, inputId);
        var canceledEvent = new net.minecraftforge.event.world.BlockEvent.PlaceEvent(
            net.minecraftforge.common.util.BlockSnapshot.getBlockSnapshot(world, 1616, 64, 0), net.minecraft.init.Blocks.air, player);
        dev.gtnh.factoryautomation.ae.wireless.WirelessPlacementBinding.placed(canceledEvent);
        canceledEvent.setCanceled(true);
        dev.gtnh.factoryautomation.ae.wireless.WirelessPlacementBinding.tick();
        require(WirelessVacuumBinding.of(canceled).network() == null, "Canceled placement cannot bind a vacuum port");
        player.setPosition(1552.5, 65, .5);
        var nativeCard = (appeng.api.implementations.items.IMemoryCard) card.getItem();
        nativeCard.setMemoryCardContents(card, WirelessCardData.SETTINGS,
            WirelessCardData.save(WirelessNetworkData.get().worldId(), WirelessNetworkData.get().directory().get(ae.id)));
        require(VacuumMemoryCards.readNetwork(card) == null, "AE memory card is rejected by vacuum namespace");
        UUID second = NetworkDirectory.parseId(request(selector, WirelessRequest.CREATE, "", 0, "").network);
        output.contents = new CircuitComponentPacket(CircuitComponent.WireNiobiumTitanium, 17, "channel switch");
        input.onPostTick(guiTile, 17);
        require(input.getNetwork() != output.getNetwork() && output.contents.getAmount(CircuitComponent.WireNiobiumTitanium) == 17,
            "Same paint on different channels retains the source packet");
        bind(outputTile, second); input.onPostTick(guiTile, 37);
        require(output.contents == null && input.contents.getNamedAmount(CircuitComponent.WireNiobiumTitanium, "channel switch") == 17,
            "Switching channel delivers the retained packet once");
        output.contents = new CircuitComponentPacket(CircuitComponent.WireNiobiumTitanium, 23, "deleted channel");
        int oldNumber = data.directory().get(second).number;
        NBTTagCompound saved = new NBTTagCompound(); outputTile.writeToNBT(saved);
        output.onUnload();
        require(request(selector, WirelessRequest.DELETE, second.toString(), 0, "").error.isEmpty(), "Any port deletes an active channel without an access point");
        require("missing".equals(input.vacuumBinding().status()), "Deleted identity remains explicitly missing");
        UUID replacement = NetworkDirectory.parseId(request(selector, WirelessRequest.CREATE, "", 0, "").network);
        require(request(selector, WirelessRequest.RENAME, "", oldNumber, "重用编号").error.isEmpty(), "Deleted display number can be reused");
        world.setBlockToAir(1568, 64, 0);
        outputTile = gt(1568, outputId); outputTile.readFromNBT(saved);
        output = (WirelessVacuumOutput) outputTile.getMetaTileEntity(); output.onFirstTick(outputTile); output.setMainController(controller);
        input.onPostTick(guiTile, 57);
        require("missing".equals(output.vacuumBinding().status()) && output.contents.getAmount(CircuitComponent.WireNiobiumTitanium) == 23
            && input.getNetwork() != output.getNetwork(), "Unloaded saved port cannot join a reused display number after deletion");
        NBTTagCompound item = (NBTTagCompound) saved.copy(); output.setItemNBT(item);
        require(!item.hasKey(WirelessVacuumBinding.TAG), "Dismantled port item clears vacuum binding");
        BaseMetaTileEntity nativeTile = gt(1553, ItemList.Hatch_VacuumConveyor_Output.get(1).getItemDamage());
        nativeTile.setFrontFacing(ForgeDirection.WEST); spray(nativeTile, 4);
        MTEHatchVacuumConveyor nativePort = (MTEHatchVacuumConveyor) nativeTile.getMetaTileEntity(); nativePort.onFirstTick(nativeTile);
        VacuumFactoryGrid.INSTANCE.updateElement(nativePort); VacuumFactoryGrid.INSTANCE.updateElement(input);
        require(nativePort.getNetwork() != input.getNetwork(), "Adjacent native port cannot bypass wireless channel isolation");
        require(world.setBlock(1551, 64, 0, GregTechAPI.sBlockMachines, 4, 3), "Place native GT pipe base");
        var pipeTile = (gregtech.api.metatileentity.BaseMetaPipeEntity) world.getTileEntity(1551, 64, 0);
        pipeTile.setInitialValuesAsNBT(null, (short) id(gregtech.common.tileentities.machines.multi.nanochip.MTEVacuumConveyorPipe.class));
        spray(pipeTile, 4);
        var pipe = (gregtech.common.tileentities.machines.multi.nanochip.MTEVacuumConveyorPipe) pipeTile.getMetaTileEntity(); pipe.onFirstTick(pipeTile);
        VacuumFactoryGrid.INSTANCE.updateElement(pipe);
        require(pipe.getNetwork() != input.getNetwork(), "Native pipe cannot bridge independent wireless channels");
        bind(outputTile, replacement);
        require(input.getNetwork() == output.getNetwork(), "Explicit selection reconnects a retained packet to the intended replacement channel");
        require(request(selector, WirelessRequest.DELETE, replacement.toString(), 0, "").error.isEmpty()
            && input.getNetwork() != output.getNetwork(), "Deleting a channel immediately removes virtual edges from both loaded ports");
        request(selector, WirelessRequest.BIND, first.toString(), 0, "");
        for (int i = 0; i < 8; i++) data.registerColor(data.directory().create(player.getUniqueID()).id, 4);
        WirelessSnapshot catalog = request(selector, WirelessRequest.CATALOG, "", 0, "");
        require(catalog.rows.size() > WirelessSnapshot.PAGE_SIZE && catalog.rows.stream().noneMatch(row -> row.network.equals(ae.id.toString())),
            "Vacuum catalog spans multiple GUI pages and excludes AE channels");
        NBTTagCompound directorySaved = new NBTTagCompound(); data.writeToNBT(directorySaved); data.readFromNBT(directorySaved);
        require(first.equals(input.vacuumBinding().channel()) && "芯片蓝线".equals(data.directory().get(first).name)
            && data.visible(first, 4) && !data.visible(first, 5) && data.visible(redChannel, 5) && !data.visible(redChannel, 4),
            "World directory round trip preserves selected identities and edited names");
        player.setPosition(1536, 65, .5);
        require(request(selector, WirelessRequest.CREATE, "", 0, "") == null, "Remote player cannot edit a port's channels");
        player.setPosition(1552.5, 65, .5);
    }

    private void verifyGui(Minecraft mc) throws Exception {
        if (++guiTicks > 900) throw new AssertionError("Client GUI deadline exceeded");
        if (guiPhase == 5) {
            if (mc.currentScreen != null && !(mc.currentScreen instanceof GuiWireless)) {
                if (guiTicks < 20) return;
                require(mc.currentScreen instanceof com.cleanroommc.modularui.screen.GuiContainerWrapper,
                    "Selector return opens native component UI: " + mc.currentScreen.getClass().getName());
                screenshot(mc, "vacuum-native-ui.png");
                guiDone = true;
            }
            return;
        }
        if (!(mc.currentScreen instanceof GuiWireless)) return;
        GuiWireless gui = (GuiWireless) mc.currentScreen;
        Field field = GuiWireless.class.getDeclaredField("snapshot"); field.setAccessible(true);
        WirelessSnapshot snapshot = (WirelessSnapshot) field.get(gui);
        if (snapshot == null || !snapshot.vacuum || guiTicks < 30) return;
        if (guiPhase == 0) {
            require(!snapshot.accessPoint && snapshot.total > 6 && snapshot.rows.size() <= 6, "Real selector receives vacuum catalog through network and paginates six rows");
            repaintRequest = 5; guiPhase = 10; guiTicks = 0;
        } else if (guiPhase == 10 && snapshot.vacuumColor == 5) {
            if (snapshot.rows.stream().noneMatch(row -> row.network.equals(redChannel.toString()))) return;
            require(snapshot.rows.stream().noneMatch(row -> row.number == 42), "Open client selector replaces blue rows with the red vacuum channel after repaint");
            screenshot(mc, "vacuum-red-channel-list.png");
            repaintRequest = 4; guiPhase = 11; guiTicks = 0;
        } else if (guiPhase == 11 && snapshot.vacuumColor == 4) {
            if (snapshot.total <= 6) return;
            require(snapshot.rows.stream().noneMatch(row -> row.network.equals(redChannel.toString())), "Painting back restores the blue list without retaining red rows");
            click(gui, "create"); guiPhase = 1; guiTicks = 0;
        } else if (guiPhase == 1 && snapshot.number != 42 && !snapshot.network.isEmpty()) {
            guiCreated = snapshot.network;
            textField(gui, "number").setText("77"); textField(gui, "name").setText("芯片专线");
            click(gui, "save"); guiPhase = 2; guiTicks = 0;
        } else if (guiPhase == 2 && snapshot.number == 77 && snapshot.name.equals("芯片专线")) {
            if (!textField(gui, "search").getText().equals("芯片专线")) {
                require(true, "Client Add and Save buttons create and rename the actual server channel");
                textField(gui, "search").setText("芯片专线"); guiTicks = 0;
            }
            Method filter = GuiWireless.class.getDeclaredMethod("filterRows"); filter.setAccessible(true); filter.invoke(gui);
            if (guiTicks < 20) return;
            if (snapshot.rows.size() != 1 || !snapshot.rows.get(0).network.equals(guiCreated)) return;
            screenshot(mc, "vacuum-channel-selector.png");
            Field deletes = GuiWireless.class.getDeclaredField("deleteRows"); deletes.setAccessible(true);
            net.minecraft.client.gui.GuiButton button = ((net.minecraft.client.gui.GuiButton[]) deletes.get(gui))[0];
            click(gui, button); require(!button.displayString.equals(StatCollector.translateToLocal("factoryautomation.wireless.delete")), "First delete click arms confirmation");
            click(gui, button); guiPhase = 3; guiTicks = 0;
        } else if (guiPhase == 3 && snapshot.status.equals("missing")) {
            require(true, "Confirmed GUI deletion invalidates the server-side selected channel");
            click(gui, "disconnect"); guiPhase = 4; guiTicks = 0;
        } else if (guiPhase == 4 && snapshot.network.isEmpty()) {
            require(true, "GUI disconnect clears the actual binding");
            click(gui, "back"); guiPhase = 5; guiTicks = 0;
        }
    }

    private net.minecraft.client.gui.GuiTextField textField(GuiWireless gui, String name) throws Exception {
        Field field = GuiWireless.class.getDeclaredField(name); field.setAccessible(true);
        return (net.minecraft.client.gui.GuiTextField) field.get(gui);
    }

    private void click(GuiWireless gui, String name) throws Exception {
        Field field = GuiWireless.class.getDeclaredField(name); field.setAccessible(true);
        click(gui, (net.minecraft.client.gui.GuiButton) field.get(gui));
    }

    private void click(GuiWireless gui, net.minecraft.client.gui.GuiButton button) throws Exception {
        require(button.enabled && button.visible, "GUI action available: " + button.displayString);
        Method action;
        try { action = GuiWireless.class.getDeclaredMethod("actionPerformed", net.minecraft.client.gui.GuiButton.class); }
        catch (NoSuchMethodException releaseNames) {
            action = GuiWireless.class.getDeclaredMethod("func_146284_a", net.minecraft.client.gui.GuiButton.class);
        }
        action.setAccessible(true); action.invoke(gui, button);
    }

    private void screenshot(Minecraft mc, String name) throws Exception {
        Files.createDirectories(output);
        net.minecraft.util.ScreenShotHelper.saveScreenshot(output.toFile(), name, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
    }

    private void setupAePackaging() {
        for (int cx = 63; cx <= 75; cx++) world.theChunkProviderServer.loadChunk(cx, 0);
        ae(AEApi.instance().definitions().blocks().creativeEnergyController(), 1024);
        TileDrive drive = (TileDrive) ae(AEApi.instance().definitions().blocks().drive(), 1025);
        drive.setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get());
        require(world.setBlock(1023, 64, 0, WirelessContent.accessPoint, 0, 3), "Place numbered network access point");
        access = (TileNetworkAccessPoint) world.getTileEntity(1023, 64, 0);
        access.placed(player, new ItemStack(WirelessContent.accessPoint));
        aeSources = new MTEHatchInputBusME[3];
        int[] ids = { ItemList.Hatch_Input_Bus_ME.get(1).getItemDamage(), id(WirelessInputBus.class), id(WirelessInputBus.class) + 1 };
        for (int i = 0; i < ids.length; i++) {
            BaseMetaTileEntity tile = gt(i == 0 ? 1026 : 1088 + i * 16, ids[i]);
            tile.setFrontFacing(ForgeDirection.WEST);
            tile.enableWorking();
            aeSources[i] = (MTEHatchInputBusME) tile.getMetaTileEntity();
        }
        aeController = (MTENanochipAssemblyComplex) gt(1152, id(MTENanochipAssemblyComplex.class)).getMetaTileEntity();
        aeOutputs = new MTEHatchVacuumConveyor[] {
            (MTEHatchVacuumConveyor) gt(1168, ItemList.Hatch_VacuumConveyor_Output.get(1).getItemDamage()).getMetaTileEntity(),
            (MTEHatchVacuumConveyor) gt(1184, id(WirelessVacuumOutput.class)).getMetaTileEntity() };
    }

    private TileEntity ae(IBlockDefinition definition, int x) {
        ItemStack stack = definition.maybeStack(1).get();
        require(world.setBlock(x, 64, 0, Block.getBlockFromItem(stack.getItem()), stack.getItemDamage(), 3), "Place actual AE network block " + x);
        return world.getTileEntity(x, 64, 0);
    }

    private boolean aePackaging() throws Exception {
        if (!bound && access.network() != null && access.isOnline()) {
            for (MTEHatchInputBusME bus : aeSources) if (bus instanceof WirelessInputBus)
                require(((WirelessInputBus) bus).wirelessBinding().bind(access.network(), player), "Bind wireless ME packaging source");
            bound = true;
        }
        boolean online = bound;
        for (MTEHatchInputBusME bus : aeSources) online &= bus.getProxy().isActive();
        if (!online) {
            if (ticks % 100 == 0) System.out.println("VACUUM AE readiness: tick=" + ticks + " access=" + access.status());
            if (ticks > 1200) throw new AssertionError("AE packaging fixture did not become active");
            return false;
        }
        Method process = MTENanochipAssemblyComplex.class.getDeclaredMethod("processRealItemInputs");
        process.setAccessible(true);
        for (MTEHatchInputBusME bus : aeSources) for (MTEHatchVacuumConveyor output : aeOutputs) {
            aeController.mInputBusses.clear();
            require(aeController.addInputBusToMachineList(bus.getBaseMetaTileEntity(), 0), "Actual AE-backed bus registered for packaging");
            BaseMetaTileEntity busTile = (BaseMetaTileEntity) bus.getBaseMetaTileEntity();
            BaseMetaTileEntity outputTile = (BaseMetaTileEntity) output.getBaseMetaTileEntity();
            if (busTile.getColorization() != 4) spray(busTile, 4);
            if (outputTile.getColorization() != 4) spray(outputTile, 4);
            // Isolate one native destination per run, exactly as a successful structure scan does.
            Field mapField = MTENanochipAssemblyComplex.class.getDeclaredField("vacuumConveyors");
            mapField.setAccessible(true);
            ((gregtech.common.tileentities.machines.multi.nanochip.util.VacuumConveyorHatchMap<?>) mapField.get(aeController)).clear();
            require(aeController.addConveyorToMachineList(outputTile, 0), "AE-backed packaging destination registered");
            ItemStack stock = CircuitComponent.WireNiobiumTitanium.realComponent.get(); stock.stackSize = 61;
            MachineSource action = new MachineSource((appeng.api.networking.security.IActionHost) busTile);
            require(Platform.poweredInsert(bus.getProxy().getEnergy(), bus.getProxy().getStorage().getItemInventory(), AEItemStack.create(stock), action) == null,
                "Actual AE cell receives packaging stock");
            bus.setSlotConfig(0, stock);
            output.contents = null;
            process.invoke(aeController);
            aeController.endRecipeProcessing();
            require(output.contents != null && output.contents.getAmount(CircuitComponent.WireNiobiumTitanium) == 61,
                "AE cell packaging: " + bus.getClass().getSimpleName() + " -> " + output.getClass().getSimpleName());
            require(bus.getProxy().getStorage().getItemInventory().extractItems(AEItemStack.create(stock), Actionable.SIMULATE, action) == null,
                "Actual AE stock consumed exactly once");
            output.contents = null;
            // Existing structures stay registered throughout the next paint change.
            spray(busTile, 5);
            spray(outputTile, 5);
            stock = CircuitComponent.WireNiobiumTitanium.realComponent.get();
            stock.stackSize = 37; stock.setStackDisplayName("named AE packaging");
            require(Platform.poweredInsert(bus.getProxy().getEnergy(), bus.getProxy().getStorage().getItemInventory(), AEItemStack.create(stock), action) == null,
                "AE cell receives named stock after repaint");
            bus.setSlotConfig(0, stock);
            process.invoke(aeController);
            aeController.endRecipeProcessing();
            require(output.contents != null && output.contents.getNamedAmount(CircuitComponent.WireNiobiumTitanium, "named AE packaging") == 37,
                "Repainted AE-backed packaging preserves name and amount: " + bus.getClass().getSimpleName() + " -> " + output.getClass().getSimpleName());
            require(bus.getProxy().getStorage().getItemInventory().extractItems(AEItemStack.create(stock), Actionable.SIMULATE, action) == null,
                "Repainted AE-backed packaging debits actual named stock once");
            output.contents = null;
        }
        return true;
    }

    private void spray(net.minecraft.tileentity.TileEntity tile, int color) {
        ItemStack can = ItemList.valueOf(String.format("Spray_Color_%02d", color)).get(1);
        player.inventory.setInventorySlotContents(player.inventory.currentItem, can);
        require(can.getItem().onItemUseFirst(can, player, world, tile.xCoord, tile.yCoord, tile.zCoord,
            ForgeDirection.UP.ordinal(), .5f, .5f, .5f), "Native spray paint applied: " + color);
        require(((gregtech.api.interfaces.tileentity.IGregTechTileEntity) tile).getColorization() == color, "Native tile stores painted color: " + color);
    }

    private void recipe(int expectedId, ItemStack original) {
        InventoryCrafting crafting = new InventoryCrafting(new Container() {
            @Override public boolean canInteractWith(EntityPlayer viewer) { return true; }
        }, 3, 3);
        crafting.setInventorySlotContents(0, original);
        crafting.setInventorySlotContents(1, new ItemStack(Items.ender_pearl));
        crafting.setInventorySlotContents(2, new ItemStack(Items.redstone));
        ItemStack result = CraftingManager.getInstance().findMatchingRecipe(crafting, world);
        require(result != null && result.getItemDamage() == expectedId, "Crafting recipe produces wireless hatch " + expectedId);
    }

    private int id(Class<?> type) {
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) {
            IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
            if (prototype != null && type.isInstance(prototype)) return id;
        }
        throw new AssertionError("Missing native prototype: " + type.getName());
    }

    private BaseMetaTileEntity gt(int x, int id) {
        // GTNH disables implicit chunk loads. Explicitly prepare only this disposable test fixture's chunks.
        world.theChunkProviderServer.loadChunk(x >> 4, 0);
        require(world.setBlock(x, 64, 0, GregTechAPI.sBlockMachines, 0, 3), "Place native GT block at " + x);
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(x, 64, 0);
        require(tile != null, "Native GT tile exists at " + x);
        tile.setInitialValuesAsNBT(null, (short) id);
        tile.setFrontFacing(ForgeDirection.SOUTH);
        tile.setOwnerUuid(player.getUniqueID());
        tile.disableWorking();
        return tile;
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
        report.add("PASS: " + message);
    }

    private void finish(Throwable failure) {
        if (failure != null) { failure.printStackTrace(); report.add("FAIL: " + failure); }
        report.add("Checks=" + checks + "; pinned GTNH release jar and native spray cans; disposable world.");
        try {
            Files.createDirectories(output);
            Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8);
        } catch (Exception error) { error.printStackTrace(); }
        finished = true;
    }
}
