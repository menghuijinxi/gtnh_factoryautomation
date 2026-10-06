package dev.gtnh.factoryautomation.proxy;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.client.Minecraft;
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

    private TargetPreviewOverlay preview;
    private boolean initializationFailed;
    private final AtomicReference<PreviewResponse> pendingResponse = new AtomicReference<>();

    @Override
    public void receivePreview(PreviewResponse response) {
        pendingResponse.set(response);
    }

    @Override
    public void init() {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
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
    public Object createSettingsScreen() {
        return new GuiSettings(new ContainerSettings());
    }

    @Override
    public Object createUpgradeScreen(BlockPos origin) {
        return new GuiUpgrade(new ContainerUpgrade(origin));
    }
}
