package dev.gtnh.factoryautomation.upgrade;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import com.gtnewhorizon.structurelib.structure.IItemSource;

/** Chooses the nearest registered grade that can pay for the entire group using the configured material sources. */
public final class UpgradeTargetSelection {

    public final DetectionResult detection;
    public final UpgradeMaterials materials;

    private UpgradeTargetSelection(DetectionResult detection, UpgradeMaterials materials) {
        this.detection = detection;
        this.materials = materials;
    }

    /** If none is sufficient, show the nearest partially stocked grade, or the nearest target if all are empty. */
    public static UpgradeTargetSelection preview(List<DetectionResult> grades,
        Function<DetectionResult, List<ItemStack>> targetItems, int required, boolean creative,
        Supplier<IItemSource> materialSource) {
        if (required < 0) throw new IllegalArgumentException("Negative material requirement");
        UpgradeTargetSelection fallback = null;
        IItemSource source = null;
        for (DetectionResult grade : grades) {
            // Stock does not establish equivalence between unreviewed same-tier variants.
            if (!grade.hasUsableTargets()) continue;
            List<ItemStack> options = targetItems.apply(grade);
            if (options.isEmpty()) continue;
            if (!creative && required > 0 && source == null) source = materialSource.get();
            IItemSource currentSource = source;
            UpgradeMaterials materials = UpgradeMaterials.preview(options, required, creative, () -> currentSource);
            UpgradeTargetSelection selection = new UpgradeTargetSelection(grade, materials);
            if (creative || materials.available == required) return selection;
            if (fallback == null || fallback.materials.available == 0 && materials.available > 0) fallback = selection;
        }
        return fallback;
    }
}
