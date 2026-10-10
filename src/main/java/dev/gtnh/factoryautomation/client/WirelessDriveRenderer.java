package dev.gtnh.factoryautomation.client;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.item.ItemStack;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;

import cpw.mods.fml.client.registry.ISimpleBlockRenderingHandler;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.ae.wireless.WirelessAEType;

/** Retains native drive and IO port geometry, cell slots and status lights. */
@SideOnly(Side.CLIENT)
public final class WirelessDriveRenderer implements ISimpleBlockRenderingHandler, IItemRenderer {

    public static final int RENDER_ID = RenderingRegistry.getNextAvailableRenderId();
    public static final int IO_RENDER_ID = RenderingRegistry.getNextAvailableRenderId();
    private final WirelessAEType device;
    private final int renderId;

    private WirelessDriveRenderer(WirelessAEType device, int renderId) {
        this.device = device;
        this.renderId = renderId;
    }

    public static void register() {
        register(WirelessAEType.DRIVE, RENDER_ID);
        register(WirelessAEType.IO_PORT, IO_RENDER_ID);
    }

    private static void register(WirelessAEType device, int renderId) {
        WirelessDriveRenderer renderer = new WirelessDriveRenderer(device, renderId);
        RenderingRegistry.registerBlockHandler(renderer);
        MinecraftForgeClient.registerItemRenderer(
            device.stack()
                .getItem(),
            renderer);
    }

    @Override
    public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int modelId,
        RenderBlocks renderer) {
        Block original = device.originalBlock();
        // Keep the real world and wireless tile; only the renderer's block argument is the native block.
        return RenderingRegistry.instance()
            .renderWorldBlock(renderer, world, x, y, z, original, original.getRenderType());
    }

    @Override
    public void renderInventoryBlock(Block block, int metadata, int modelId, RenderBlocks renderer) {
        Block original = device.originalBlock();
        RenderingRegistry.instance()
            .renderInventoryBlock(renderer, original, 0, original.getRenderType());
    }

    @Override
    public boolean shouldRender3DInInventory(int modelId) {
        return true;
    }

    @Override
    public int getRenderId() {
        return renderId;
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

    private IItemRenderer nativeRenderer(ItemRenderType type) {
        return MinecraftForgeClient.getItemRenderer(device.original(), type);
    }
}
