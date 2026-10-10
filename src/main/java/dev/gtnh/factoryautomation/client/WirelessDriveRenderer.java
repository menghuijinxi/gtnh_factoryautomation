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

/** Retains AE's cell-slot geometry and status lights instead of drawing only its cutout front texture. */
@SideOnly(Side.CLIENT)
public final class WirelessDriveRenderer implements ISimpleBlockRenderingHandler, IItemRenderer {

    public static final int RENDER_ID = RenderingRegistry.getNextAvailableRenderId();

    public static void register() {
        WirelessDriveRenderer renderer = new WirelessDriveRenderer();
        RenderingRegistry.registerBlockHandler(renderer);
        MinecraftForgeClient.registerItemRenderer(
            WirelessAEType.DRIVE.stack()
                .getItem(),
            renderer);
    }

    @Override
    public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int modelId,
        RenderBlocks renderer) {
        Block original = WirelessAEType.DRIVE.originalBlock();
        // Keep the real world/TileDrive subclass; only the renderer's block argument is the native BlockDrive.
        return RenderingRegistry.instance()
            .renderWorldBlock(renderer, world, x, y, z, original, original.getRenderType());
    }

    @Override
    public void renderInventoryBlock(Block block, int metadata, int modelId, RenderBlocks renderer) {
        Block original = WirelessAEType.DRIVE.originalBlock();
        RenderingRegistry.instance()
            .renderInventoryBlock(renderer, original, 0, original.getRenderType());
    }

    @Override
    public boolean shouldRender3DInInventory(int modelId) {
        return true;
    }

    @Override
    public int getRenderId() {
        return RENDER_ID;
    }

    @Override
    public boolean handleRenderType(ItemStack item, ItemRenderType type) {
        return nativeRenderer(type) != null;
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack item, ItemRendererHelper helper) {
        IItemRenderer renderer = nativeRenderer(type);
        return renderer != null && renderer.shouldUseRenderHelper(type, WirelessAEType.DRIVE.original(), helper);
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack item, Object... data) {
        IItemRenderer renderer = nativeRenderer(type);
        if (renderer != null) renderer.renderItem(type, WirelessAEType.DRIVE.original(), data);
    }

    private static IItemRenderer nativeRenderer(ItemRenderType type) {
        return MinecraftForgeClient.getItemRenderer(WirelessAEType.DRIVE.original(), type);
    }
}
