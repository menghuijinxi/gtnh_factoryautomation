package dev.gtnh.factoryautomation.proxy;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.client.TargetPreviewOverlay;
import dev.gtnh.factoryautomation.gui.ContainerSettings;
import dev.gtnh.factoryautomation.gui.ContainerUpgrade;
import dev.gtnh.factoryautomation.gui.GuiSettings;
import dev.gtnh.factoryautomation.gui.GuiUpgrade;
import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.network.PreviewResponse;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.GregTechUpgradeDetector;

@SideOnly(Side.CLIENT)
public final class ClientProxy extends CommonProxy {

    @Override
    public Object createMonitorScreen() {
        return new dev.gtnh.factoryautomation.monitor.GuiMonitor();
    }

    private TargetPreviewOverlay preview;
    private dev.gtnh.factoryautomation.client.ToolBagClient toolBags;
    private boolean initializationFailed;
    private boolean mainMenuRenderStarted;
    private final AtomicReference<PreviewResponse> pendingResponse = new AtomicReference<>();
    private final AtomicReference<dev.gtnh.factoryautomation.network.WirelessSnapshot> pendingWireless = new AtomicReference<>();
    private final AtomicReference<net.minecraft.nbt.NBTTagCompound> pendingBlueprint = new AtomicReference<>();
    private final AtomicReference<net.minecraft.nbt.NBTTagCompound> pendingStorageDiagnostic = new AtomicReference<>();
    private dev.gtnh.factoryautomation.client.BlueprintClient blueprints;
    private final AtomicReference<dev.gtnh.factoryautomation.network.WebAccountNetwork.Packet> pendingWebAccount = new AtomicReference<>();

    @Override
    public void receiveWebAccount(dev.gtnh.factoryautomation.network.WebAccountNetwork.Packet packet) {
        pendingWebAccount.set(packet);
    }

    @Override
    public void receiveWebPresentation(dev.gtnh.factoryautomation.network.WebPresentationNetwork.Packet packet) {
        dev.gtnh.factoryautomation.client.WebPresentationClient.receive(packet);
    }

    @Override
    public void receiveBlueprint(net.minecraft.nbt.NBTTagCompound tag) {
        pendingBlueprint.set(tag);
    }

    @Override
    public Object createStorageDiagnosticScreen(BlockPos origin) {
        return new dev.gtnh.factoryautomation.gui.GuiStorageDiagnostic(origin);
    }

    @Override
    public void receiveStorageDiagnostic(net.minecraft.nbt.NBTTagCompound tag) {
        pendingStorageDiagnostic.set(tag);
    }

    @Override
    public Object createBlueprintScreen(boolean settings, BlockPos origin) {
        return new dev.gtnh.factoryautomation.gui.GuiBlueprint(
            new dev.gtnh.factoryautomation.gui.ContainerBlueprint(settings, null, origin));
    }

    @Override
    public void receiveWireless(dev.gtnh.factoryautomation.network.WirelessSnapshot response) {
        pendingWireless.set(response);
    }

    @Override
    public Object createWirelessScreen() {
        return new dev.gtnh.factoryautomation.gui.GuiWireless();
    }

    @Override
    public void receivePreview(PreviewResponse response) {
        pendingResponse.set(response);
    }

    @Override
    public void init() {
        MinecraftForge.EVENT_BUS.register(new dev.gtnh.factoryautomation.client.TerminalClient());
        if (cpw.mods.fml.common.Loader.isModLoaded("serverutilities"))
            MinecraftForge.EVENT_BUS.register(new dev.gtnh.factoryautomation.client.WebAccountSidebar());
        dev.gtnh.factoryautomation.client.WebAccountKey.init();
        dev.gtnh.factoryautomation.client.WebPresentationClient.init();
        dev.gtnh.factoryautomation.client.WirelessDriveRenderer.register();
        dev.gtnh.factoryautomation.client.WirelessBusRenderer.register();
        toolBags = new dev.gtnh.factoryautomation.client.ToolBagClient();
        blueprints = new dev.gtnh.factoryautomation.client.BlueprintClient();
        FMLCommonHandler.instance()
            .bus()
            .register(blueprints);
        MinecraftForge.EVENT_BUS.register(blueprints);
        FMLCommonHandler.instance()
            .bus()
            .register(toolBags);
        MinecraftForge.EVENT_BUS.register(toolBags);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    @Override
    public void receiveToolBag(dev.gtnh.factoryautomation.network.ToolBagSnapshot snapshot) {
        if (toolBags != null) toolBags.receive(snapshot);
    }

    @Override
    public String toolBagKey() {
        return toolBags == null ? "R" : toolBags.keyName();
    }

    @Override
    public Object createToolBagScreen(net.minecraft.entity.player.EntityPlayer player, int slot) {
        return new dev.gtnh.factoryautomation.gui.GuiToolBag(
            new dev.gtnh.factoryautomation.gui.ContainerToolBag(player, slot));
    }

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent event) {
        if (mainMenuRenderStarted || event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null || mc.currentScreen == null) return;
        if (!(mc.currentScreen instanceof GuiMainMenu) && !mc.currentScreen.getClass()
            .getName()
            .equals("lumien.custommainmenu.gui.GuiCustom")) return;
        // The loading renderer can leave an explicit shader active in Angelica's state cache.
        // Restore normal rendering only at the first main-menu frame, after the splash has finished.
        // Going through Minecraft's helper also updates the rendering mods' cached program state.
        OpenGlHelper.func_153161_d(0);
        mainMenuRenderStarted = true;
        FactoryAutomation.LOG.info("Restored default shader program before first main-menu render");
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        net.minecraft.nbt.NBTTagCompound diagnostic = pendingStorageDiagnostic.getAndSet(null);
        if (diagnostic != null && Minecraft
            .getMinecraft().currentScreen instanceof dev.gtnh.factoryautomation.gui.GuiStorageDiagnostic gui)
            gui.receive(diagnostic);
        dev.gtnh.factoryautomation.network.WebAccountNetwork.Packet account = pendingWebAccount.getAndSet(null);
        if (account != null
            && Minecraft.getMinecraft().currentScreen instanceof dev.gtnh.factoryautomation.gui.GuiWebAccount gui)
            gui.receive(account);
        net.minecraft.nbt.NBTTagCompound blueprint = pendingBlueprint.getAndSet(null);
        if (blueprint != null) {
            if (Minecraft.getMinecraft().currentScreen instanceof dev.gtnh.factoryautomation.gui.GuiBlueprint gui)
                gui.receive(blueprint);
            if (blueprint.getInteger("window") == -1 && blueprints != null) blueprints.receive(blueprint);
        }
        dev.gtnh.factoryautomation.network.WirelessSnapshot wireless = pendingWireless.getAndSet(null);
        if (wireless != null
            && Minecraft.getMinecraft().currentScreen instanceof dev.gtnh.factoryautomation.gui.GuiWireless gui) {
            gui.receive(wireless);
        }
        PreviewResponse response = pendingResponse.getAndSet(null);
        if (preview == null) {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.theWorld == null || mc.thePlayer == null) {
                initializationFailed = false;
                return;
            }
            ItemStack held = mc.thePlayer.getHeldItem();
            if (initializationFailed || mc.currentScreen != null
                || held == null
                || held.getItem() != FactoryAutomation.commandItem
                || !ToolSettings.read(held)
                    .preview())
                return;
            // Loading/main-menu phases must not initialize a renderer or scan GT prototypes.
            // Construct the entire preview only on the client game thread when it is first needed.
            try {
                TargetPreviewOverlay next = new TargetPreviewOverlay();
                next.setDetector(GregTechUpgradeDetector.create());
                MinecraftForge.EVENT_BUS.register(next);
                preview = next;
                FactoryAutomation.LOG.info("Client target HUD preview initialized after entering a world");
            } catch (RuntimeException e) {
                initializationFailed = true;
                FactoryAutomation.LOG.error("Could not initialize client target preview", e);
                return;
            }
        }
        preview.tick(event);
        if (response != null) preview.receive(response);
    }

    @Override
    public Object createBlueprintCraftingScreen(net.minecraft.entity.player.EntityPlayer player) {
        return dev.gtnh.factoryautomation.blueprint.BlueprintTool.isTool(player.getHeldItem())
            ? new appeng.client.gui.implementations.GuiCraftConfirm(
                player.inventory,
                new dev.gtnh.factoryautomation.blueprint.BlueprintCrafting.Host(player))
            : null;
    }

    @Override
    public Object createSettingsScreen() {
        return new GuiSettings(new ContainerSettings());
    }

    @Override
    public Object createWebInterfaceScreen(net.minecraft.tileentity.TileEntity tile) {
        return tile instanceof dev.gtnh.factoryautomation.ae.web.TileWebInterface
            ? new dev.gtnh.factoryautomation.ae.web.GuiWebInterface(
                (dev.gtnh.factoryautomation.ae.web.TileWebInterface) tile)
            : null;
    }

    @Override
    public Object createCategoryCardScreen() {
        return new dev.gtnh.factoryautomation.gui.GuiCategoryCard(
            new dev.gtnh.factoryautomation.gui.ContainerCategoryCard());
    }

    @Override
    public Object createUpgradeScreen(BlockPos origin) {
        return new GuiUpgrade(new ContainerUpgrade(origin));
    }
}
