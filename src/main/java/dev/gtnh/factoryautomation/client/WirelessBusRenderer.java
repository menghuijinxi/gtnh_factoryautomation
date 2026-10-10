package dev.gtnh.factoryautomation.client;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;

import appeng.client.render.BusRenderHelper;
import appeng.client.render.BusRenderer;
import appeng.client.render.RenderBlocksWorkaround;
import cpw.mods.fml.client.registry.ISimpleBlockRenderingHandler;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.ae.wireless.TileWirelessBus;
import dev.gtnh.factoryautomation.ae.wireless.WirelessAEType;

/** Draw the actual hosted AE part in world, and the original part item in inventory and hands. */
@SideOnly(Side.CLIENT)
public final class WirelessBusRenderer implements ISimpleBlockRenderingHandler, IItemRenderer {

    public static final int RENDER_ID = RenderingRegistry.getNextAvailableRenderId();
    private final WirelessAEType device;

    private WirelessBusRenderer(WirelessAEType device) {
        this.device = device;
    }

    public static void register() {
        RenderingRegistry.registerBlockHandler(new WirelessBusRenderer(null));
        for (WirelessAEType type : WirelessAEType.values()) {
            if (type.bus() && type.enabled()) MinecraftForgeClient.registerItemRenderer(
                type.stack()
                    .getItem(),
                new WirelessBusRenderer(type));
        }
    }

    @Override
    public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int modelId,
        RenderBlocks renderer) {
        if (!(world.getTileEntity(x, y, z) instanceof TileWirelessBus bus)) return false;
        RenderBlocksWorkaround nativeRenderer = BusRenderer.INSTANCE.getRenderer();
        boolean previousAllFaces = nativeRenderer.renderAllFaces;
        IIcon previousOverride = nativeRenderer.overrideBlockTexture;
        BusRenderHelper helper = BusRenderHelper.instances.get();
        helper.setPass(Math.max(0, MinecraftForgeClient.getRenderPass()));
        try {
            nativeRenderer.renderAllFaces = true;
            nativeRenderer.overrideBlockTexture = renderer.overrideBlockTexture;
            bus.getCableBus()
                .renderStatic(world, x, y, z);
            return helper.getItemsRendered() > 0;
        } finally {
            nativeRenderer.renderAllFaces = previousAllFaces;
            nativeRenderer.overrideBlockTexture = previousOverride;
        }
    }

    @Override
    public void renderInventoryBlock(Block block, int metadata, int modelId, RenderBlocks renderer) {
        // Inventory rendering is owned by the native part's IItemRenderer.
    }

    @Override
    public boolean shouldRender3DInInventory(int modelId) {
        return true;
    }

    @Override
    public int getRenderId() {
        return RENDER_ID;
    }

    private IItemRenderer nativeRenderer(ItemRenderType type) {
        return MinecraftForgeClient.getItemRenderer(device.original(), type);
    }

    @Override
    public boolean handleRenderType(ItemStack item, ItemRenderType type) {
        return nativeRenderer(type) != null;
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack item, ItemRendererHelper helper) {
        IItemRenderer renderer = nativeRenderer(type);
        return renderer != null && renderer.shouldUseRenderHelper(type, device.original(), helper);
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack item, Object... data) {
        IItemRenderer renderer = nativeRenderer(type);
        if (renderer != null) renderer.renderItem(type, device.original(), data);
    }
}
