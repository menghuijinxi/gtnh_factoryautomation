package dev.gtnh.factoryautomation.ae;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

import cpw.mods.fml.common.FMLCommonHandler;

/** String-only late loader: do not initialize AE or client classes during launch / ASM discovery. */
@LateMixin
public final class CategoryLateMixinLoader implements ILateMixinLoader {

    @Override
    public String getMixinConfig() {
        return "mixins.factoryautomation.late.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        if (!loadedMods.contains("appliedenergistics2")) return Collections.emptyList();
        return FMLCommonHandler.instance()
            .getSide()
            .isClient()
                ? Arrays
                    .asList("MixinPartExportBus", "MixinUpgradeInventory", "MixinGuiUpgradeable", "MixinWirelessProxy")
                : Arrays.asList("MixinPartExportBus", "MixinUpgradeInventory", "MixinWirelessProxy");
    }
}
