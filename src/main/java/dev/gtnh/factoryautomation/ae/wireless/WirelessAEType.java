package dev.gtnh.factoryautomation.ae.wireless;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import appeng.api.definitions.IItemDefinition;
import appeng.tile.AEBaseTile;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;

/** Stable registrations: no changes to AE's existing blocks or item metadata. */
public enum WirelessAEType {

    STORAGE_BUS("wireless_storage_bus", "ItemPart.StorageBus", TileWirelessBus.class),
    IMPORT_BUS("wireless_import_bus", "ItemPart.ImportBus", TileWirelessBus.class),
    EXPORT_BUS("wireless_export_bus", "ItemPart.ExportBus", TileWirelessBus.class),
    INTERFACE("wireless_interface", "", WirelessNativeTiles.Interface.class),
    DUAL_INTERFACE("wireless_dual_interface", "", WirelessNativeTiles.DualInterface.class),
    DRIVE("wireless_drive", "", WirelessNativeTiles.Drive.class),
    CHEST("wireless_chest", "", WirelessNativeTiles.Chest.class);

    public final String registryName;
    public final String busTexture;
    public final Class<? extends AEBaseTile> tileClass;
    private BlockWirelessDevice block;

    WirelessAEType(String registryName, String busTexture, Class<? extends AEBaseTile> tileClass) {
        this.registryName = registryName;
        this.busTexture = busTexture;
        this.tileClass = tileClass;
    }

    public boolean bus() {
        return !busTexture.isEmpty();
    }

    public boolean enabled() {
        return this != DUAL_INTERFACE || Loader.isModLoaded("ae2fc");
    }

    public void register() {
        block = new BlockWirelessDevice(this);
        GameRegistry.registerBlock(block, registryName);
    }

    public ItemStack stack() {
        return new ItemStack(block);
    }

    public Block originalBlock() {
        return Block.getBlockFromItem(original().getItem());
    }

    public ItemStack original() {
        if (this == DUAL_INTERFACE) return new ItemStack(GameRegistry.findBlock("ae2fc", "fluid_interface"));
        IItemDefinition definition = switch (this) {
            case STORAGE_BUS -> AEApi.instance()
                .definitions()
                .parts()
                .storageBus();
            case IMPORT_BUS -> AEApi.instance()
                .definitions()
                .parts()
                .importBus();
            case EXPORT_BUS -> AEApi.instance()
                .definitions()
                .parts()
                .exportBus();
            case INTERFACE -> AEApi.instance()
                .definitions()
                .blocks()
                .iface();
            case DRIVE -> AEApi.instance()
                .definitions()
                .blocks()
                .drive();
            case CHEST -> AEApi.instance()
                .definitions()
                .blocks()
                .chest();
            default -> throw new IllegalStateException();
        };
        return definition.maybeStack(1)
            .orNull();
    }
}
