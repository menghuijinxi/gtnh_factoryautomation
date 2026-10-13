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
    CHEST("wireless_chest", "", WirelessNativeTiles.Chest.class),
    FLUID_STORAGE_BUS("wireless_fluid_storage_bus", "ae2fc:fluid_storage_bus", TileWirelessBus.class),
    FLUID_EXPORT_BUS("wireless_fluid_export_bus", "ae2fc:fluid_export_face", TileWirelessBus.class),
    IO_PORT("wireless_io_port", "", WirelessNativeTiles.IOPort.class),
    ENERGY_RECEIVER("wireless_energy_receiver", "", TileWirelessEnergyReceiver.class),
    INTERFACE_PART("wireless_interface_part", "ItemPart.Interface", TileWirelessBus.class),
    DUAL_INTERFACE_PART("wireless_dual_interface_part", "ae2fc:part_fluid_interface", TileWirelessBus.class),
    FLUID_IMPORT_BUS("wireless_fluid_import_bus", "ae2fc:fluid_import_face", TileWirelessBus.class);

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
        if (this == DUAL_INTERFACE_PART)
            return Loader.isModLoaded("ae2fc") && GameRegistry.findItem("ae2fc", "part_fluid_interface") != null;
        if (this == FLUID_EXPORT_BUS)
            return Loader.isModLoaded("ae2fc") && GameRegistry.findItem("ae2fc", "part_fluid_export") != null;
        if (this == FLUID_IMPORT_BUS)
            return Loader.isModLoaded("ae2fc") && GameRegistry.findItem("ae2fc", "part_fluid_import") != null;
        return this != DUAL_INTERFACE && this != FLUID_STORAGE_BUS || Loader.isModLoaded("ae2fc");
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
        if (this == DUAL_INTERFACE_PART) return new ItemStack(GameRegistry.findItem("ae2fc", "part_fluid_interface"));
        if (this == FLUID_STORAGE_BUS) return new ItemStack(GameRegistry.findItem("ae2fc", "part_fluid_storage_bus"));
        if (this == FLUID_EXPORT_BUS) return new ItemStack(GameRegistry.findItem("ae2fc", "part_fluid_export"));
        if (this == FLUID_IMPORT_BUS) return new ItemStack(GameRegistry.findItem("ae2fc", "part_fluid_import"));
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
            case INTERFACE_PART -> AEApi.instance()
                .definitions()
                .parts()
                .iface();
            case DRIVE -> AEApi.instance()
                .definitions()
                .blocks()
                .drive();
            case CHEST -> AEApi.instance()
                .definitions()
                .blocks()
                .chest();
            case IO_PORT -> AEApi.instance()
                .definitions()
                .blocks()
                .iOPort();
            case ENERGY_RECEIVER -> AEApi.instance()
                .definitions()
                .blocks()
                .energyAcceptor();
            default -> throw new IllegalStateException();
        };
        return definition.maybeStack(1)
            .orNull();
    }
}
