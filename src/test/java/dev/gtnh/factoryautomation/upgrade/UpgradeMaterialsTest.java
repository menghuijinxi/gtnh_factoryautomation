package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

public class UpgradeMaterialsTest {

    @BeforeClass
    public static void registerVanillaDamageHelper() throws ReflectiveOperationException {
        // Register only StructureLib's raw damage helper; normal registration requires the Forge launch loader.
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    private final Item primary = new Item();
    private final Item elf = new Item();
    private final Item other = new Item();
    private final List<ItemStack> options = Arrays.asList(new ItemStack(primary), new ItemStack(elf));

    @Test
    public void absentPrimaryUsesOwnedElfGlassAndDoesNotConsumeDuringPreview() {
        Source source = new Source(new ItemStack(elf, 3));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 3, false, () -> source);
        assertEquals(3, plan.available);
        assertEquals(
            elf,
            plan.displayTarget()
                .getItem());
        assertEquals(0, source.actualCalls);
        MaterialEscrow escrow = new MaterialEscrow();
        assertEquals(3, plan.take(source, escrow::record));
        assertEquals(0, source.remaining());
        assertEquals(3, escrow.count());
    }

    @Test
    public void sameGradeStocksCombineAndEachReplacementKeepsItsPaidType() {
        Source source = new Source(new ItemStack(primary, 2), new ItemStack(elf, 1));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 3, false, () -> source);
        assertEquals(3, plan.available);
        assertEquals(
            2,
            plan.summary()
                .size());
        List<ItemStack> taken = new ArrayList<>();
        assertEquals(3, plan.take(source, taken::add));
        for (int i = 0; i < taken.size(); i++)
            assertTrue(ItemStack.areItemStacksEqual(taken.get(i), plan.replacement(i)));
    }

    @Test
    public void materialSourceOrderIsRespectedAcrossGlassVariants() {
        Source source = new Source(new ItemStack(elf), new ItemStack(primary));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 1, false, () -> source);
        assertEquals(
            elf,
            plan.displayTarget()
                .getItem());
        assertEquals(1, source.simulatedCalls);
    }

    @Test
    public void insufficientCombinedStockConsumesNothing() {
        Source source = new Source(new ItemStack(primary), new ItemStack(elf));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 3, false, () -> source);
        assertEquals(2, plan.available);
        assertEquals(0, plan.take(source, stack -> fail("No extraction allowed")));
        assertEquals(0, source.actualCalls);
        assertEquals(2, source.remaining());
    }

    @Test
    public void creativeDoesNotEvenConstructTheMaterialSource() {
        UpgradeMaterials plan = UpgradeMaterials.preview(
            options,
            3,
            true,
            () -> { throw new AssertionError("Creative must bypass all material sources"); });
        assertEquals(3, plan.available);
        for (int i = 0; i < 3; i++) assertEquals(
            primary,
            plan.replacement(i)
                .getItem());
    }

    @Test
    public void differentGradeMetadataAndNbtDoNotPayForTargetGlass() {
        ItemStack protectedGlass = new ItemStack(elf);
        protectedGlass.setTagCompound(new NBTTagCompound());
        protectedGlass.getTagCompound()
            .setString("owner", "another player");
        Source source = new Source(new ItemStack(primary, 8, 1), protectedGlass, new ItemStack(other, 8));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 3, false, () -> source);
        assertEquals(0, plan.available);
        assertEquals(17, source.remaining());
    }

    @Test
    public void removingOnePlannedVariantBeforeExecutionConsumesNothing() {
        Source source = new Source(new ItemStack(primary), new ItemStack(elf));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 2, false, () -> source);
        source.stock.get(1).stackSize = 0;
        assertEquals(0, plan.take(source, stack -> fail("Whole plan must preflight first")));
        assertEquals(0, source.actualCalls);
    }

    @Test
    public void changingASecondaryVariantRequiresNewConfirmation() {
        List<ItemStack> candidates = Arrays.asList(new ItemStack(primary), new ItemStack(elf), new ItemStack(other));
        UpgradeMaterials original = UpgradeMaterials
            .fromInventory(candidates, Arrays.asList(new ItemStack(primary), new ItemStack(elf)), 2);
        UpgradeMaterials changed = UpgradeMaterials
            .fromInventory(candidates, Arrays.asList(new ItemStack(primary), new ItemStack(other)), 2);
        assertTrue(ItemStack.areItemStacksEqual(original.displayTarget(), changed.displayTarget()));
        assertFalse(original.sameSelection(changed));
    }

    @Test
    public void lateProviderFailureCanRefundEachConfirmedVariantExactlyOnce() {
        Source source = new Source(new ItemStack(primary), new ItemStack(elf, 2));
        UpgradeMaterials plan = UpgradeMaterials.preview(options, 3, false, () -> source);
        source.failActualCall = 3;
        MaterialEscrow escrow = new MaterialEscrow();
        try {
            plan.take(source, escrow::record);
            fail("Expected provider failure");
        } catch (IllegalStateException expected) {
            assertEquals(2, escrow.count());
        }
        List<ItemStack> refunded = new ArrayList<>();
        escrow.refund(escrow.count(), i -> false, refunded::add);
        assertEquals(
            primary,
            refunded.get(0)
                .getItem());
        assertEquals(
            elf,
            refunded.get(1)
                .getItem());
        escrow.refund(2, i -> false, stack -> fail("No duplicate refund"));
        assertEquals(0, escrow.count());
    }

    @Test
    public void failedRollbackRetainsThePaymentForThatPositionsVariant() {
        MaterialEscrow escrow = new MaterialEscrow();
        escrow.record(new ItemStack(primary));
        escrow.record(new ItemStack(elf));
        escrow.record(new ItemStack(other));
        List<ItemStack> refunded = new ArrayList<>();
        escrow.refund(2, i -> i == 1, refunded::add);
        assertEquals(
            primary,
            refunded.get(0)
                .getItem());
        assertEquals(
            other,
            refunded.get(1)
                .getItem());
        assertEquals(1, escrow.count());
    }

    @Test
    public void duplicateRepresentativesCannotCountStockTwice() {
        UpgradeMaterials plan = UpgradeMaterials.fromInventory(
            Arrays.asList(new ItemStack(elf), new ItemStack(elf)),
            Collections.singletonList(new ItemStack(elf)),
            2);
        assertEquals(1, plan.available);
    }

    @Test
    public void emptyAndAbsentNbtRepresentativesCannotCountStockTwice() {
        ItemStack emptyTag = new ItemStack(elf);
        emptyTag.setTagCompound(new NBTTagCompound());
        UpgradeMaterials plan = UpgradeMaterials.fromInventory(
            Arrays.asList(new ItemStack(elf), emptyTag),
            Collections.singletonList(new ItemStack(elf, 50)),
            72);
        assertEquals(50, plan.available);
    }

    private static final class Source implements IItemSource {

        final List<ItemStack> stock = new ArrayList<>();
        int simulatedCalls;
        int actualCalls;
        int failActualCall = -1;

        Source(ItemStack... stock) {
            for (ItemStack stack : stock) this.stock.add(stack.copy());
        }

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> predicate, boolean simulate, int requested) {
            if (simulate) simulatedCalls++;
            else if (++actualCalls == failActualCall) throw new IllegalStateException("Provider disconnected");
            Map<ItemStack, Integer> extracted = new LinkedHashMap<>();
            for (ItemStack stack : stock) {
                if (stack.stackSize <= 0 || !predicate.test(stack)) continue;
                int amount = Math.min(requested, stack.stackSize);
                ItemStack key = stack.copy();
                key.stackSize = 1;
                extracted.put(key, amount);
                if (!simulate) stack.stackSize -= amount;
                requested -= amount;
                if (requested == 0) break;
            }
            return extracted;
        }

        int remaining() {
            return stock.stream()
                .mapToInt(stack -> stack.stackSize)
                .sum();
        }
    }
}
