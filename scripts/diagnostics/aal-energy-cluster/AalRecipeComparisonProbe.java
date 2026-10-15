import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;

import net.minecraft.item.Item;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Compares pinned recipe input layouts; each trial uses native GT slices and PH decoy methods. */
public class AalRecipeComparisonProbe {
    // Layouts transcribed from GT 5.09.54.183 AssemblyLineRecipes, keeping slot order and counts.
    // Equal kind numbers mean the same concrete item is supplied in those recipe positions.
    // Ore alternatives use one concrete choice throughout a trial. Fluids are outside this probe.
    record Recipe(
            String id,
            String label,
            int[] kinds,
            int[] amounts,
            int ticks,
            long eut,
            int sourceLine) {}

    static final List<Recipe> RECIPES =
            List.of(
                    new Recipe(
                            "energy_cluster",
                            "兰波顿能量球簇",
                            new int[] {0, 1, 1, 1, 1, 2, 3, 4, 4, 5, 6},
                            new int[] {32, 1, 1, 1, 1, 8, 2, 64, 64, 16, 32},
                            2000,
                            200000,
                            798),
                    new Recipe(
                            "energy_module",
                            "能量模块",
                            new int[] {0, 1, 1, 1, 1, 2, 3, 4, 4, 5, 6},
                            new int[] {16, 1, 1, 1, 1, 8, 2, 64, 64, 8, 32},
                            2000,
                            TierEU.RECIPE_ZPM,
                            774),
                    new Recipe(
                            "motor_luv",
                            "LuV 电动马达",
                            new int[] {0, 1, 2, 2, 3},
                            new int[] {1, 2, 64, 64, 2},
                            600,
                            TierEU.RECIPE_IV,
                            63),
                    new Recipe(
                            "motor_zpm",
                            "ZPM 电动马达",
                            new int[] {0, 1, 2, 3, 4, 4, 4, 5},
                            new int[] {2, 4, 4, 16, 64, 64, 64, 2},
                            600,
                            TierEU.RECIPE_LuV,
                            78),
                    new Recipe(
                            "motor_uv",
                            "UV 电动马达",
                            new int[] {0, 1, 2, 3, 4, 4, 4, 4, 4, 4, 5},
                            new int[] {2, 4, 4, 16, 64, 64, 64, 64, 64, 64, 2},
                            600,
                            TierEU.RECIPE_ZPM,
                            95),
                    new Recipe(
                            "emitter_uv",
                            "UV 发射器",
                            new int[] {0, 1, 2, 3, 4, 5, 5, 5, 6},
                            new int[] {1, 1, 8, 4, 4, 64, 64, 64, 7},
                            600,
                            TierEU.RECIPE_ZPM,
                            409),
                    new Recipe(
                            "field_generator_uv",
                            "UV 力场发生器",
                            new int[] {0, 1, 2, 3, 4, 5, 5, 5, 5, 5, 5, 6},
                            new int[] {1, 6, 2, 4, 4, 64, 64, 64, 64, 64, 64, 8},
                            600,
                            TierEU.RECIPE_ZPM,
                            541),
                    new Recipe(
                            "fusion_mk3",
                            "聚变控制器 MK III",
                            new int[] {0, 1, 1, 1, 1, 2, 3, 4, 5},
                            new int[] {1, 1, 1, 1, 1, 1, 2, 64, 32},
                            1000,
                            TierEU.RECIPE_ZPM,
                            750),
                    new Recipe(
                            "pump_uv",
                            "UV 电动泵",
                            new int[] {0, 1, 2, 3, 4, 5, 6},
                            new int[] {1, 2, 2, 8, 16, 2, 2},
                            600,
                            TierEU.RECIPE_ZPM,
                            159),
                    new Recipe(
                            "robot_arm_uv",
                            "UV 机械臂",
                            new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8},
                            new int[] {4, 1, 3, 2, 1, 2, 4, 8, 6},
                            600,
                            TierEU.RECIPE_ZPM,
                            343));

    record Scenario(String id, boolean reverse, int minimum, boolean delayed) {}

    static final List<Scenario> SCENARIOS =
            List.of(
                    new Scenario("normal", false, 1, false),
                    new Scenario("reverse_priorities", true, 1, false),
                    new Scenario("minimum_64", false, 64, false),
                    new Scenario("injected_missing_100_ticks", false, 1, true));

    public static void main(String[] args) throws Exception {
        int trials = args.length > 0 ? Integer.parseInt(args[0]) : 100;
        Path output = Path.of(args.length > 1 ? args[1] : "build/diagnostics/aal-energy-cluster");
        if (trials < 1 || trials > 1000)
            throw new IllegalArgumentException("trials must be 1..1000");
        Files.createDirectories(output);
        AalEnergyClusterProbe.initialize();
        AalEnergyClusterProbe.quiet = true;
        AalEnergyClusterProbe.clusterAssertions = false;
        List<String> raw = new ArrayList<>();
        raw.add(
                "recipe,scenario,trial,seed,machines,orders,slice_ticks,completed,waiting_slices,jammed");
        List<String> summary = new ArrayList<>();
        summary.add(
                "recipe,label,scenario,trials,jammed_trials,jam_percent,min_completed,max_completed,total_incomplete,total_orders,slice_ticks");
        List<String> layouts = new ArrayList<>();
        layouts.add(
                "recipe,label,source_line,input_kinds,input_counts,duration_ticks,recipe_eut,slice_ticks");
        try {
            for (Recipe recipe : RECIPES) {
                apply(recipe);
                int sliceTicks = overclock(recipe);
                int missingKind = firstRepeatedKind(recipe);
                layouts.add(
                        recipe.id
                                + ","
                                + recipe.label
                                + ","
                                + recipe.sourceLine
                                + ",\""
                                + Arrays.toString(recipe.kinds)
                                + "\",\""
                                + Arrays.toString(recipe.amounts)
                                + "\","
                                + recipe.ticks
                                + ","
                                + recipe.eut
                                + ","
                                + sliceTicks);
                for (Scenario scenario : SCENARIOS) {
                    int jammed = 0, totalIncomplete = 0, minCompleted = 64, maxCompleted = 0;
                    for (int trial = 0; trial < trials; trial++) {
                        // Same seeds for every recipe/condition. Each seed randomizes tile
                        // iteration
                        // order once, then startup phase uniformly within four slice durations.
                        long seed = 202610150000L + trial;
                        AalEnergyClusterProbe.scheduleSeed = seed;
                        var result =
                                AalEnergyClusterProbe.run(
                                        32,
                                        64,
                                        scenario.reverse,
                                        scenario.delayed ? 100 : 0,
                                        sliceTicks,
                                        missingKind,
                                        scenario.minimum);
                        boolean jam = result.completed() != 64 || result.waiting() != 0;
                        if (jam) jammed++;
                        if (scenario.id.equals("normal") && jam)
                            throw new AssertionError("normal baseline failed: " + recipe.id);
                        totalIncomplete += 64 - result.completed();
                        minCompleted = Math.min(minCompleted, result.completed());
                        maxCompleted = Math.max(maxCompleted, result.completed());
                        raw.add(
                                recipe.id
                                        + ","
                                        + scenario.id
                                        + ","
                                        + trial
                                        + ","
                                        + seed
                                        + ",32,64,"
                                        + sliceTicks
                                        + ","
                                        + result.completed()
                                        + ","
                                        + result.waiting()
                                        + ","
                                        + jam);
                    }
                    double percent = 100.0 * jammed / trials;
                    summary.add(
                            recipe.id
                                    + ","
                                    + recipe.label
                                    + ","
                                    + scenario.id
                                    + ","
                                    + trials
                                    + ","
                                    + jammed
                                    + ","
                                    + percent
                                    + ","
                                    + minCompleted
                                    + ","
                                    + maxCompleted
                                    + ","
                                    + totalIncomplete
                                    + ","
                                    + (64 * trials)
                                    + ","
                                    + sliceTicks);
                    AalEnergyClusterProbe.report.println(
                            recipe.id
                                    + " / "
                                    + scenario.id
                                    + ": jammed="
                                    + jammed
                                    + "/"
                                    + trials
                                    + " completed="
                                    + minCompleted
                                    + ".."
                                    + maxCompleted
                                    + "/64 sliceTicks="
                                    + sliceTicks);
                }
            }
            Files.write(
                    output.resolve("recipe-comparison-trials.csv"), raw, StandardCharsets.UTF_8);
            Files.write(
                    output.resolve("recipe-comparison-summary.csv"),
                    summary,
                    StandardCharsets.UTF_8);
            Files.write(
                    output.resolve("recipe-comparison-layouts.csv"),
                    layouts,
                    StandardCharsets.UTF_8);
            AalEnergyClusterProbe.report.println(
                    "Completed "
                            + (RECIPES.size() * SCENARIOS.size() * trials)
                            + " trials. CSV saved to "
                            + output.toAbsolutePath());
        } finally {
            AeWebPlanTest.restoreVanilla();
        }
    }

    static void apply(Recipe recipe) {
        AalEnergyClusterProbe.kindBySlot = recipe.kinds.clone();
        AalEnergyClusterProbe.amounts = recipe.amounts.clone();
        int count = Arrays.stream(recipe.kinds).max().orElseThrow() + 1;
        AalEnergyClusterProbe.kinds = new Item[count];
        for (int i = 0; i < count; i++)
            AalEnergyClusterProbe.kinds[i] = ToolBagTestItems.register(new Item());
    }

    static int firstRepeatedKind(Recipe recipe) {
        for (int k : recipe.kinds)
            if (Arrays.stream(recipe.kinds).filter(i -> i == k).count() > 1) return k;
        return recipe.kinds[0];
    }

    static int overclock(Recipe recipe) {
        long voltage = GTValues.V[9];
        OverclockCalculator calculator =
                new OverclockCalculator()
                        .setRecipeEUt(recipe.eut)
                        .setDurationUnderOneTickSupplier(
                                () -> (double) recipe.ticks / recipe.amounts.length)
                        .setParallel(1)
                        .setEUt(voltage * 64 / recipe.amounts.length)
                        .setLaserOC(true)
                        .setMaxRegularOverclocks(
                                GTUtility.getTier(voltage) - GTUtility.getTier(recipe.eut));
        calculator.setCurrentParallel(1).calculate();
        return calculator.getDuration();
    }
}
