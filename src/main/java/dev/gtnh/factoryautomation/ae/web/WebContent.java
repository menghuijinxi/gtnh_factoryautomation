package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import dev.gtnh.factoryautomation.FactoryAutomation;

/** Client-safe block registration. The optional server platform is loaded through this narrow bridge. */
public final class WebContent {

    public static BlockWebInterface block;

    private WebContent() {}

    public static void preInit() {
        block = new BlockWebInterface();
        GameRegistry.registerBlock(block, "ae_web_interface");
        GameRegistry.registerTileEntity(TileWebInterface.class, "factoryautomation:ae_web_interface");
    }

    public static void init() {
        ItemStack iface = AEApi.instance()
            .definitions()
            .blocks()
            .iface()
            .maybeStack(1)
            .orNull();
        ItemStack terminal = AEApi.instance()
            .definitions()
            .parts()
            .terminal()
            .maybeStack(1)
            .orNull();
        if (iface != null && terminal != null)
            GameRegistry.addShapelessRecipe(new ItemStack(block), iface, terminal, net.minecraft.init.Items.comparator);
    }

    public static Object call(String operation, TileWebInterface tile, Object argument) {
        if (!Loader.isModLoaded("singleporthttpprobe")) return null;
        try {
            return Class.forName("dev.gtnh.factoryautomation.ae.web.AeWebServer")
                .getMethod("bridge", String.class, TileWebInterface.class, Object.class)
                .invoke(null, operation, tile, argument);
        } catch (ReflectiveOperationException error) {
            FactoryAutomation.LOG.error("AE web bridge {} failed", operation, error);
            return null;
        }
    }

    public static boolean configure(TileWebInterface tile, net.minecraft.entity.player.EntityPlayer player) {
        if (tile == null || tile.getWorldObj() == null || tile.getWorldObj().isRemote || tile.isInvalid()) return false;
        try {
            return tile.getProxy()
                .getSecurity()
                .hasPermission(player, appeng.api.config.SecurityPermissions.BUILD);
        } catch (appeng.me.GridAccessException unavailable) {
            return false;
        }
    }
}
