package dev.gtnh.platinaleafprobe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import bartworks.system.material.WerkstoffLoader;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLConstructionEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import dev.gtnh.factoryautomation.ae.terminal.RecipeReference;
import dev.gtnh.factoryautomation.compat.PlatinaLeafRecipe;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;

/** Validate the actual optional integration and GT's native lookup/consumption without touching a saved world. */
@Mod(modid = "platinaleafprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class PlatinaLeafGameProbe {

    private final Path output = Paths.get(System.getProperty("platina.probe.output"));
    private final List<String> report = new ArrayList<>();
    private int checks;
    private boolean complete;

    @Mod.EventHandler
    public void constructed(FMLConstructionEvent event) throws Exception {
        // Same isolated-test MCLib selection used by the existing full-modpack probes.
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical = Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded = Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)), "Test MCLib versions match");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field field = helper.getDeclaredField("existingLibPackages");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> packages = (List<String>) field.get(null);
        packages.remove("makamys.mclib");
        packages.add(0, "makamys.mclib");
    }

    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) throws Exception {
        Throwable failure = null;
        try { verify(); } catch (Throwable error) { failure = error; error.printStackTrace(); report.add("FAIL: " + error); }
        report.add("Checks=" + checks + "; native GTNH 2.9.0-RC-1 recipe registry; no saved world opened.");
        Files.createDirectories(output);
        Files.write(output.resolve(failure == null ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8);
        complete = true;
        FMLCommonHandler.instance().bus().register(this);
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && complete) Minecraft.getMinecraft().shutdown();
    }

    private void verify() {
        RecipeMap<?> map = RecipeMap.ALL_RECIPE_MAPS.get(PlatinaLeafRecipe.MAP);
        require(map != null, "TST deep chemical distortion map exists");
        ItemStack leaf = new ItemStack(GameRegistry.findItem("cropsnh", "materialLeaf"), 252, 12);
        require("item.cropsnh:materialLeaf.platinaLeaf".equals(leaf.getUnlocalizedName()), "Registered CropsNH variant is the platina leaf");
        ItemStack powder = WerkstoffLoader.PTMetallicPowder.get(OrePrefixes.dust, 28);
        GTRecipe original = null, added = null;
        int leafRecipes = 0;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mDuration != 400 || recipe.mEUt != 1920 || recipe.mSpecialValue != 9900) continue;
            for (ItemStack input : recipe.mInputs) {
                if (input.isItemEqual(powder) && input.stackSize == 28 && recipe.mInputs.length == 2) original = recipe;
                if (input.isItemEqual(leaf) && input.stackSize == 252) { added = recipe; leafRecipes++; }
            }
        }
        require(original != null, "Original 28 platinum metallic powder recipe remains available");
        require(added != null && leafRecipes == 1, "Exactly one 252-leaf variant registered before client recipe lookup");
        require(added.mInputs.length == original.mInputs.length, "Leaf variant replaces powder without adding another consumed ingredient");
        require(added.mOutputs.length == 3 && added.mFluidOutputs.length == 0, "Original three item outputs and no fluid output retained");
        assertStack(Materials.Platinum.getDust(20), added.mOutputs[0], "20 platinum dust");
        assertStack(WerkstoffLoader.PTResidue.get(OrePrefixes.dust, 20), added.mOutputs[1], "20 platinum residue");
        assertStack(WerkstoffLoader.PDMetallicPowder.get(OrePrefixes.dust, 36), added.mOutputs[2], "36 palladium metallic powder");
        require(added.mDuration == 400 && added.mEUt == 1920 && added.mSpecialValue == 9900, "20 seconds, 1920 EU/t and 9900 K retained");
        require(added.mFluidInputs.length == 2 && added.mFluidInputs[0].isFluidStackIdentical(Materials.Chlorine.getGas(3760))
            && added.mFluidInputs[1].isFluidStackIdentical(Materials.Oxygen.getGas(45000)), "3760 L chlorine and 45000 L oxygen retained");
        require(Arrays.equals(original.mInputChances, added.mInputChances) && Arrays.equals(original.mOutputChances, added.mOutputChances)
            && Arrays.equals(original.mFluidInputChances, added.mFluidInputChances) && Arrays.equals(original.mFluidOutputChances, added.mFluidOutputChances), "All input/output chance arrays retained");
        require(added.getRecipeCategory() == original.getRecipeCategory(), "Original NEI recipe category retained");
        String originalFingerprint = RecipeReference.fingerprint(original);
        int count = map.getAllRecipes().size();
        PlatinaLeafRecipe.register();
        require(map.getAllRecipes().size() == count, "Repeated registration does not duplicate recipes");
        require(originalFingerprint.equals(RecipeReference.fingerprint(original)), "Original recipe remains unchanged after integration");
        ItemStack lens = Arrays.stream(added.mInputs).filter(stack -> stack.stackSize == 0).findFirst().get().copy();
        require(lens.isItemEqual(Arrays.stream(original.mInputs).filter(stack -> stack.stackSize == 0).findFirst().get()), "Original non-consumed Radox polymer lens retained");
        lens.stackSize = 1;
        ItemStack[] exact = inputs(lens, leaf, 252);
        require(map.findRecipeQuery().items(exact).fluids(fluids(added)).voltage(1920).find() == added, "Native machine lookup resolves 252 leaves split across four real stacks");
        require(map.findRecipeQuery().items(inputs(lens, leaf, 251)).fluids(fluids(added)).voltage(1920).find() == null, "251 leaves cannot run a recipe");
        require(map.findRecipeQuery().items(exact).fluids(fluids(added)).voltage(480).find() == null, "Lower voltage cannot run the leaf recipe");
        FluidStack[] consumedFluids = fluids(added);
        require(added.isRecipeInputEqual(true, consumedFluids, exact), "Native GT consumption accepts exactly 252 leaves");
        require(exact[0].stackSize == 1, "Catalyst remains after processing");
        int remaining = 0;
        for (int index = 1; index < exact.length; index++) remaining += exact[index].stackSize;
        require(remaining == 0, "Exactly 252 leaves consumed once");
        require(consumedFluids[0].amount == 0 && consumedFluids[1].amount == 0, "Native consumption debits original gas quantities once");
        require(originalFingerprint.equals(RecipeReference.fingerprint(original)), "Processing the leaf recipe does not mutate the original recipe");
    }

    private ItemStack[] inputs(ItemStack lens, ItemStack leaf, int amount) {
        List<ItemStack> inputs = new ArrayList<>();
        inputs.add(lens.copy());
        while (amount > 0) { ItemStack stack = leaf.copy(); stack.stackSize = Math.min(64, amount); inputs.add(stack); amount -= stack.stackSize; }
        return inputs.toArray(new ItemStack[0]);
    }

    private FluidStack[] fluids(GTRecipe recipe) {
        return Arrays.stream(recipe.mFluidInputs).map(FluidStack::copy).toArray(FluidStack[]::new);
    }

    private void assertStack(ItemStack expected, ItemStack actual, String description) {
        require(ItemStack.areItemStacksEqual(expected, actual), "Output matches " + description);
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
        report.add("PASS: " + message);
    }
}
