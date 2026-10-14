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
        if (!FMLCommonHandler.instance()
            .getSide()
            .isClient()) return mixins;
        if (loadedMods.contains("gtnhlib")) mixins.add("MixinLibraryNumbers");
        if (loadedMods.contains("gregtech")) mixins.add("MixinGregTechNumbers");
        if (loadedMods.contains("chromatictooltips")) mixins.add("MixinChromaticTooltipLines");
        if (loadedMods.contains("modularui2")) {
            mixins.add("MixinModularItemAmounts");
            mixins.add("MixinModularFluidOverlay");
            mixins.add("MixinModularFluidTooltip");
            mixins.add("MixinModularNumbers");
            mixins.add("MixinModularRichTooltip");
            mixins.add("MixinModularTooltipContent");
        }
        if (loadedMods.contains("modularui")) {
            mixins.add("MixinLegacyModularNumbers");
            mixins.add("MixinLegacyModularTooltip");
        }
        if (loadedMods.contains("appliedenergistics2")) {
            mixins.add("MixinReadableNumberConverter");
            mixins.add("MixinStackSizeRenderer");
            mixins.add("MixinCraftingTree");
            mixins.add("MixinAeFullNumberGrouping");
            if (loadedMods.contains("NotEnoughItems")) mixins.add("MixinAeNeiNumberGrouping");
            if (loadedMods.contains("Waila")) mixins.add("MixinAeWailaNumberGrouping");
            if (loadedMods.contains("ae2fc")) {
                mixins.add("MixinLevelTerminal");
                mixins.add("MixinAe2FcFullNumberGrouping");
                mixins.add("MixinAe2FcCommaNumberGrouping");
                if (loadedMods.contains("NotEnoughItems")) mixins.add("MixinAe2FcNeiNumberGrouping");
                if (loadedMods.contains("Waila")) mixins.add("MixinAe2FcWailaNumberGrouping");
            }
        }
        return mixins;
    }
}
