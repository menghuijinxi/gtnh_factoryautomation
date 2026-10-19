package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonObject;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IInterfaceViewable;
import appeng.items.misc.ItemEncodedUltimatePattern;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.storage.AEEssentiaStack;
import thaumicenergistics.common.storage.AEEssentiaStackType;

/** Native pattern decoding, resource NBT and an actual interface inventory; no client counts are trusted. */
public class AeWebPatternAmountsTest {

    private static ItemEncodedUltimatePattern patternItem;
    private static IAEStackType<?> previousEssentia;

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
        previousEssentia = AEStackTypeRegistry.getType("essentia");
        AEStackTypeRegistry.register(AEEssentiaStackType.ESSENTIA_STACK_TYPE);
        Field unsafe = Class.forName("sun.misc.Unsafe")
            .getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        patternItem = (ItemEncodedUltimatePattern) unsafe.getType()
            .getMethod("allocateInstance", Class.class)
            .invoke(unsafe.get(null), ItemEncodedUltimatePattern.class);
        Field delegate = Item.class.getDeclaredField("delegate");
        delegate.setAccessible(true);
        delegate.set(
            patternItem,
            new cpw.mods.fml.common.registry.RegistryDelegate.Delegate<Item>(patternItem, Item.class));
        ToolBagTestItems.register(patternItem);
    }

    @AfterClass
    @SuppressWarnings("unchecked")
    public static void restore() throws Exception {
        Field registry = AEStackTypeRegistry.class.getDeclaredField("registry");
        registry.setAccessible(true);
        ((java.util.Map<String, IAEStackType<?>>) registry.get(null)).remove("essentia");
        if (previousEssentia != null) AEStackTypeRegistry.register(previousEssentia);
        WebCatalog.clear();
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void doublesAndHalvesMixedInputsAndOutputsWithoutLosingIdentityOrFlags() {
        ItemStack ingredient = ToolBagTestItems.ordinary(2);
        ingredient.setTagCompound(new NBTTagCompound());
        ingredient.getTagCompound()
            .setString("variant", "kept");
        ItemStack original = pattern(
            new IAEStack<?>[] { AEItemStack.create(ingredient), fluid(1000), null },
            new IAEStack<?>[] { item(4), fluid(144) });
        ItemStack before = original.copy();
        ItemStack doubled = resize(original, operation("double"));
        ICraftingPatternDetails details = decode(doubled);
        assertEquals(4, details.getAEInputs()[0].getStackSize());
        assertEquals(2000, details.getAEInputs()[1].getStackSize());
        assertNull(details.getAEInputs()[2]);
        assertEquals(8, details.getAEOutputs()[0].getStackSize());
        assertEquals(288, details.getAEOutputs()[1].getStackSize());
        assertEquals(
            "kept",
            ((appeng.api.storage.data.IAEItemStack) details.getAEInputs()[0]).getItemStack()
                .getTagCompound()
                .getString("variant"));
        assertTrue(details.canSubstitute());
        assertFalse(details.canBeSubstitute());
        assertEquals(
            "original-author",
            doubled.getTagCompound()
                .getString("author"));
        assertEquals(
            "preserved",
            doubled.getTagCompound()
                .getString("custom"));
        assertTrue(ItemStack.areItemStacksEqual(before, original));
        assertTrue(ItemStack.areItemStacksEqual(original, resize(doubled, operation("halve"))));
    }

    @Test
    public void selectedFluidOutputSetsTheRatioForEveryResourceIncludingEssentia() {
        ItemStack original = pattern(
            new IAEStack<?>[] { item(2), new AEEssentiaStack(Aspect.AIR, 6) },
            new IAEStack<?>[] { item(4), fluid(144) });
        JsonObject input = operation("set");
        input.addProperty("output", 1);
        input.addProperty("count", "216");
        ICraftingPatternDetails details = decode(resize(original, input));
        assertEquals(3, details.getAEInputs()[0].getStackSize());
        assertEquals(9, details.getAEInputs()[1].getStackSize());
        assertTrue(details.getAEInputs()[1] instanceof AEEssentiaStack);
        assertSame(Aspect.AIR, ((AEEssentiaStack) details.getAEInputs()[1]).getAspect());
        assertEquals(6, details.getAEOutputs()[0].getStackSize());
        assertEquals(216, details.getAEOutputs()[1].getStackSize());
    }

    @Test
    public void supportsExactLongQuantitiesBeyondJavascriptIntegerPrecision() {
        ItemStack original = pattern(new IAEStack<?>[] { item(1) }, new IAEStack<?>[] { item(1) });
        JsonObject input = operation("set");
        input.addProperty("output", 0);
        input.addProperty("count", "9007199254740993");
        ICraftingPatternDetails details = decode(resize(original, input));
        assertEquals(9007199254740993L, details.getAEInputs()[0].getStackSize());
        assertEquals(9007199254740993L, details.getAEOutputs()[0].getStackSize());
    }

    @Test
    public void automaticPatternMultiplierParsesExactPositiveLongs() {
        assertEquals(1, AeWebAutoPattern.multiplier("1"));
        assertEquals(9007199254740993L, AeWebAutoPattern.multiplier("9007199254740993"));
        assertEquals(Long.MAX_VALUE, AeWebAutoPattern.multiplier("9223372036854775807"));
        assertEquals(9007199254740993L, AeWebAutoPattern.outputAmount("9007199254740993"));
        assertEquals(Long.MAX_VALUE, AeWebAutoPattern.outputAmount("9223372036854775807"));
        for (String value : new String[] { "0", "-1", "1.5", "1e3", "", " 2", "01" }) {
            failure("invalid_pattern_multiplier", () -> AeWebAutoPattern.multiplier(value));
            failure("invalid_pattern_amount", () -> AeWebAutoPattern.outputAmount(value));
        }
        failure("pattern_amount_overflow", () -> AeWebAutoPattern.multiplier("9223372036854775808"));
        failure("pattern_amount_overflow", () -> AeWebAutoPattern.outputAmount("9223372036854775808"));
    }

    @Test
    public void fractionalInputsAndByproductsAreRejectedWithoutChangingTheOriginal() {
        ItemStack oddInput = pattern(new IAEStack<?>[] { item(1) }, new IAEStack<?>[] { item(4) });
        failure("pattern_amount_fractional", () -> resize(oddInput, operation("halve")));
        ItemStack oddByproduct = pattern(new IAEStack<?>[] { item(2) }, new IAEStack<?>[] { item(4), fluid(3) });
        ItemStack before = oddByproduct.copy();
        failure("pattern_amount_fractional", () -> resize(oddByproduct, operation("halve")));
        assertTrue(ItemStack.areItemStacksEqual(before, oddByproduct));
    }

    @Test
    public void checksBothIndividualAndCondensedQuantityOverflow() {
        ItemStack original = pattern(new IAEStack<?>[] { item(Long.MAX_VALUE) }, new IAEStack<?>[] { item(2) });
        failure("pattern_amount_overflow", () -> resize(original, operation("double")));
        IAEStack<?> same = item(Long.MAX_VALUE / 4);
        ItemStack duplicates = pattern(
            new IAEStack<?>[] { same, same.copy(), same.copy() },
            new IAEStack<?>[] { item(2) });
        assertNotNull(decode(duplicates));
        failure("pattern_amount_overflow", () -> resize(duplicates, operation("double")));
    }

    @Test
    public void rejectsInvalidNumbersAndWorkbenchPatterns() {
        ItemStack original = pattern(new IAEStack<?>[] { item(2) }, new IAEStack<?>[] { item(4) });
        for (String count : new String[] { "", "0", "-1", "1.5", "1e3", "NaN", "9223372036854775808" }) {
            JsonObject input = operation("set");
            input.addProperty("output", 0);
            input.addProperty("count", count);
            failure(
                count.equals("9223372036854775808") ? "pattern_amount_overflow" : "invalid_pattern_amount",
                () -> resize(original, input));
        }
        ICraftingPatternDetails workbench = (ICraftingPatternDetails) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { ICraftingPatternDetails.class },
            (proxy, method, args) -> {
                if (method.getName()
                    .equals("isCraftable")) return true;
                throw new AssertionError(method.getName());
            });
        failure(
            "pattern_amount_processing_only",
            () -> AeWebPatternAmounts.resize(original, workbench, operation("double")));
    }

    @Test
    public void writesBackToTheSameInterfaceSlotAndRejectsStaleRetries() {
        ItemStack original = pattern(new IAEStack<?>[] { item(2), fluid(1000) }, new IAEStack<?>[] { item(4) });
        InventoryBasic inventory = new InventoryBasic("patterns", false, 3);
        inventory.setInventorySlotContents(1, original);
        IInterfaceViewable provider = provider(inventory);
        String expected = WebCatalog.key(original);
        ItemStack changed = AeWebPatterns.resize(provider, 1, expected, operation("double"), null);
        assertSame(changed, inventory.getStackInSlot(1));
        assertNull(inventory.getStackInSlot(0));
        assertEquals(8, decode(changed).getAEOutputs()[0].getStackSize());
        failure("slot_changed", () -> AeWebPatterns.resize(provider, 1, expected, operation("double"), null));
        assertSame(changed, inventory.getStackInSlot(1));
    }

    @Test
    public void failedInterfaceSaveRestoresTheOriginalPattern() {
        ItemStack original = pattern(new IAEStack<?>[] { item(2) }, new IAEStack<?>[] { item(4) });
        InventoryBasic inventory = new InventoryBasic("patterns", false, 1);
        inventory.setInventorySlotContents(0, original);
        TileEntity tile = new TileEntity() {

            @Override
            public void markDirty() {
                throw new IllegalStateException("Simulated save failure");
            }
        };
        IInterfaceViewable provider = provider(inventory, tile);
        failure(
            "interface_write_failed",
            () -> AeWebPatterns.resize(provider, 0, WebCatalog.key(original), operation("double"), null));
        assertSame(original, inventory.getStackInSlot(0));
    }

    @Test
    public void silentlyRejectedWriteRestoresTheOriginalPattern() {
        ItemStack original = pattern(new IAEStack<?>[] { item(2) }, new IAEStack<?>[] { item(4) });
        InventoryBasic inventory = new InventoryBasic("patterns", false, 1) {

            @Override
            public void setInventorySlotContents(int slot, ItemStack stack) {
                super.setInventorySlotContents(slot, stack == original ? stack : null);
            }
        };
        inventory.setInventorySlotContents(0, original);
        failure(
            "interface_write_failed",
            () -> AeWebPatterns.resize(provider(inventory), 0, WebCatalog.key(original), operation("double"), null));
        assertSame(original, inventory.getStackInSlot(0));
    }

    private static ItemStack resize(ItemStack original, JsonObject input) {
        return AeWebPatternAmounts.resize(original, decode(original), input);
    }

    private static ICraftingPatternDetails decode(ItemStack stack) {
        ICraftingPatternDetails details = patternItem.getPatternForItem(stack, null);
        assertNotNull("Native AE must decode the pattern", details);
        return details;
    }

    private static IAEStack<?> item(long count) {
        return AEItemStack.create(ToolBagTestItems.ordinary(1))
            .setStackSize(count);
    }

    private static IAEStack<?> fluid(int count) {
        return AEFluidStack.create(new FluidStack(FluidRegistry.WATER, count));
    }

    private static ItemStack pattern(IAEStack<?>[] inputs, IAEStack<?>[] outputs) {
        ItemStack stack = new ItemStack(patternItem, 1);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("in", tags(inputs));
        tag.setTag("out", tags(outputs));
        tag.setString("author", "original-author");
        tag.setString("custom", "preserved");
        tag.setBoolean("substitute", true);
        tag.setBoolean("beSubstitute", false);
        stack.setTagCompound(tag);
        return stack;
    }

    private static NBTTagList tags(IAEStack<?>[] stacks) {
        NBTTagList list = new NBTTagList();
        for (IAEStack<?> stack : stacks) list.appendTag(stack == null ? new NBTTagCompound() : stack.toNBTGeneric());
        return list;
    }

    private static JsonObject operation(String operation) {
        JsonObject input = new JsonObject();
        input.addProperty("operation", operation);
        return input;
    }

    private static IInterfaceViewable provider(InventoryBasic inventory) {
        return provider(inventory, new TileEntity() {

            @Override
            public void markDirty() {}
        });
    }

    private static IInterfaceViewable provider(InventoryBasic inventory, TileEntity tile) {
        return (IInterfaceViewable) Proxy.newProxyInstance(
            IInterfaceViewable.class.getClassLoader(),
            new Class<?>[] { IInterfaceViewable.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getPatterns" -> inventory;
            case "numSlots" -> inventory.getSizeInventory();
            case "getTileEntity" -> tile;
            default -> throw new AssertionError(method.getName());
            });
    }

    private static void failure(String code, Runnable action) {
        try {
            action.run();
            fail(code);
        } catch (WebFailure failure) {
            assertEquals(code, failure.getMessage());
        }
    }
}
