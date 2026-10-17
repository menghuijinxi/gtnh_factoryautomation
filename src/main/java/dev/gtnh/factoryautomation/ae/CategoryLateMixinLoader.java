package dev.gtnh.factoryautomation.ae;

import java.util.ArrayList;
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
        List<String> mixins = new ArrayList<>();
        if (loadedMods.contains("blockrenderer6343") && FMLCommonHandler.instance()
            .getSide()
            .isClient()) mixins.add("MixinBlueprintNei");
        if (loadedMods.contains("gregtech")) {
            mixins.add("MixinBlueprintStructureCapture");
            mixins.add("AccessorAssemblyPatternBuffer");
            mixins.add("AccessorAssemblyPatternSlot");
            mixins.add("AccessorAssemblyMultiblock");
            mixins.add("MixinAssemblyInputOwnership");
            mixins.add("AccessorAssemblyLine");
            mixins.add("MixinAssemblyLineDispatch");
            mixins.add("MixinStandardAssemblyLineDispatch");
            mixins.add("MixinAssemblyLineSlice");
        }
        if (loadedMods.contains("appliedenergistics2")) {
            mixins.add("MixinBlueprintCraftingMedium");
            mixins.add("MixinBlueprintFakeCrafting");
            mixins.add("MixinPartExportBus");
            mixins.add("MixinPartImportBus");
            mixins.add("MixinPartStorageBus");
            mixins.add("MixinTransferStorage");
            mixins.add("MixinTransferExport");
            mixins.add("MixinTransferImport");
            if (loadedMods.contains("ae2fc")) mixins.add("MixinTransferFluidImport");
            mixins.add("MixinCellInventoryHandler");
            mixins.add("MixinItemViewCell");
            mixins.add("MixinWirelessProxy");
            mixins.add("MixinWirelessPartSecurity");
            mixins.add("MixinWirelessPartPlacement");
            if (FMLCommonHandler.instance()
                .getSide()
                .isClient()) {
                mixins.add("MixinGuiUpgradeable");
                mixins.add("MixinGuiCellWorkbench");
                mixins.add("MixinWirelessAEGui");
                mixins.add("AccessorBlockPosHighlighter");
            }
            if (loadedMods.contains("structurecompat")) {
                mixins.add("MixinMEInventoryStackExtractor");
                mixins.add("MixinFilteredMEInventory");
            }
        }
        return mixins;
    }
}
