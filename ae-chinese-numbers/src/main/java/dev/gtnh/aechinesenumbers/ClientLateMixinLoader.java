package dev.gtnh.aechinesenumbers;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

import cpw.mods.fml.common.FMLCommonHandler;

@LateMixin
public final class ClientLateMixinLoader implements ILateMixinLoader {

    @Override
    public String getMixinConfig() {
        return "mixins.aechinesenumbers.late.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        List<String> mixins = new ArrayList<>();
        // The integrated server shares the transformed classes, but the dedicated server loads no mixins.
        if (FMLCommonHandler.instance()
            .getSide()
            .isClient() && loadedMods.contains("appliedenergistics2")) {
            mixins.add("MixinReadableNumberConverter");
            mixins.add("MixinStackSizeRenderer");
            mixins.add("MixinCraftingTree");
            if (loadedMods.contains("ae2fc")) mixins.add("MixinLevelTerminal");
        }
        return mixins;
    }
}
