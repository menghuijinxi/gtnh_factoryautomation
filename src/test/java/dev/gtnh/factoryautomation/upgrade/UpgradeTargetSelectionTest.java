package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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

public class UpgradeTargetSelectionTest {

    private final Item item = new Item();
    private final List<UpgradeEntry> entries = new ArrayList<>();
    private final Map<String, ItemStack> items = new LinkedHashMap<>();

    public UpgradeTargetSelectionTest() {
        for (int tier = 1; tier <= 8; tier++) add("tier-" + tier, "family", tier, item, tier * 7);
        add("peer", "family", 1, new Item(), 0);
        add("other-family", "other", 2, new Item(), 0);
    }

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    private void add(String key, String family, int tier, Item targetItem, int meta) {
        entries.add(new UpgradeEntry(key, family, tier, "T" + tier));
        items.put(key, new ItemStack(targetItem, 1, meta));
    }

    private List<ItemStack> options(DetectionResult grade) {
        List<ItemStack> result = new ArrayList<>();
        for (UpgradeEntry candidate : grade.getCandidates()) result.add(
            items.get(candidate.getKey())
                .copy());
        return result;
    }

    private ItemStack stock(int tier, int count) {
        return new ItemStack(item, count, tier * 7);
    }

    private UpgradeTargetSelection select(String key, UpgradeDirection direction, int required, Source source) {
        return UpgradeTargetSelection
            .preview(new UpgradeIndex(entries).targets(key, direction), this::options, required, false, () -> source);
    }

    private static void assertTier(int expected, UpgradeTargetSelection selected) {
        assertEquals(
            expected,
            selected.detection.getCandidates()
                .get(0)
                .getTier());
        assertEquals(UpgradeFailure.READY, UpgradeService.detectionFailure(selected.detection));
    }

    @Test
    public void onlyPartsFiveTiersHigherCanPayForTheWholeGroup() {
        Source source = new Source(stock(6, 3));
        UpgradeTargetSelection selected = select("tier-1", UpgradeDirection.UPGRADE, 3, source);
        assertTier(6, selected);
        assertTrue(selected.detection.skipsTier());
        assertEquals(3, selected.materials.available);
        assertEquals(0, source.actualCalls);
        assertEquals(3, source.remaining());
        for (int i = 0; i < 3; i++) assertEquals(
            42,
            selected.materials.replacement(i)
                .getItemDamage());
    }

    @Test
    public void nearestSufficientTierWinsOverHigherStockAndQueriesStopThere() {
        Source source = new Source(stock(7, 10), stock(3, 4), stock(2, 4));
        int[] created = { 0 };
        UpgradeTargetSelection selected = UpgradeTargetSelection.preview(
            new UpgradeIndex(entries).targets("tier-1", UpgradeDirection.UPGRADE),
            this::options,
            3,
            false,
            () -> {
                created[0]++;
                return source;
            });
        assertTier(2, selected);
        assertEquals(1, source.simulatedCalls);
        assertEquals(1, created[0]);
    }

    @Test
    public void partialNearerStockDoesNotBlockAFullyStockedHigherTier() {
        Source source = new Source(stock(2, 2), stock(6, 3));
        UpgradeTargetSelection selected = select("tier-1", UpgradeDirection.UPGRADE, 3, source);
        assertTier(6, selected);
        List<ItemStack> paid = new ArrayList<>();
        assertEquals(3, selected.materials.take(source, paid::add));
        assertEquals(2, source.remaining());
        assertEquals(3, paid.size());
        for (ItemStack stack : paid) assertEquals(42, stack.getItemDamage());
    }

    @Test
    public void differentTiersCannotCombineToPayForOneUniformGroup() {
        Source source = new Source(stock(2, 1), stock(3, 2));
        UpgradeTargetSelection selected = select("tier-1", UpgradeDirection.UPGRADE, 3, source);
        assertTier(2, selected);
        assertEquals(1, selected.materials.available);
        assertEquals(0, selected.materials.take(source, stack -> fail("Incomplete plan must not extract")));
        assertEquals(0, source.actualCalls);
        assertEquals(3, source.remaining());
    }

    @Test
    public void insufficientFartherStockIsShownWithItsActualTargetAndDeficit() {
        UpgradeTargetSelection selected = select("tier-1", UpgradeDirection.UPGRADE, 4, new Source(stock(6, 2)));
        assertTier(6, selected);
        assertEquals(2, selected.materials.available);
        assertEquals(
            42,
            selected.materials.displayTarget()
                .getItemDamage());
    }

    @Test
    public void noStockKeepsNearestRegisteredTargetForTheMissingMaterialsHint() {
        UpgradeTargetSelection selected = select("tier-1", UpgradeDirection.UPGRADE, 3, new Source());
        assertTier(2, selected);
        assertEquals(0, selected.materials.available);
        assertEquals(
            14,
            selected.materials.displayTarget()
                .getItemDamage());
    }

    @Test
    public void downgradeSearchesTheNearestSufficientLowerTierAndCanSkipFiveTiers() {
        UpgradeTargetSelection selected = select("tier-8", UpgradeDirection.DOWNGRADE, 3, new Source(stock(3, 3)));
        assertTier(3, selected);
        assertEquals(3, selected.materials.available);
        assertTier(6, select("tier-8", UpgradeDirection.DOWNGRADE, 3, new Source(stock(3, 3), stock(6, 3))));
    }

    @Test
    public void creativeUsesTheNearestRegisteredGradeWithoutAccessingAnyMaterialSource() {
        UpgradeIndex index = new UpgradeIndex(entries);
        for (UpgradeDirection direction : UpgradeDirection.values()) {
            String key = direction == UpgradeDirection.UPGRADE ? "tier-1" : "tier-8";
            UpgradeTargetSelection selected = UpgradeTargetSelection.preview(
                index.targets(key, direction),
                this::options,
                3,
                true,
                () -> { throw new AssertionError("Creative must not access a provider"); });
            assertTier(direction == UpgradeDirection.UPGRADE ? 2 : 7, selected);
            assertEquals(3, selected.materials.available);
        }
    }

    @Test
    public void sourcePeersOppositeDirectionAndOtherFamiliesCannotSupplyTargets() {
        Source source = new Source(
            stock(1, 64),
            stock(2, 64),
            new ItemStack(
                items.get("peer")
                    .getItem(),
                64),
            new ItemStack(
                items.get("other-family")
                    .getItem(),
                64));
        UpgradeTargetSelection selected = select("tier-4", UpgradeDirection.UPGRADE, 3, source);
        assertTier(5, selected);
        assertEquals(0, selected.materials.available);
    }

    @Test
    public void sameTierGlassAlternativesCombineAfterSkippingUnstockedGrades() {
        entries.clear();
        add("glass-base", "glass", 3, item, 3);
        add("glass-next", "glass", 4, item, 4);
        add("glass-main", "glass", 8, item, 8);
        Item alternate = new Item();
        add("glass-alternate", "glass", 8, alternate, 0);
        UpgradeIndex index = new UpgradeIndex(entries, Collections.singleton("glass"));
        Source source = new Source(new ItemStack(item, 1, 8), new ItemStack(alternate, 2));
        UpgradeTargetSelection selected = UpgradeTargetSelection
            .preview(index.targets("glass-base", UpgradeDirection.UPGRADE), this::options, 3, false, () -> source);
        assertTier(8, selected);
        assertEquals(DetectionResult.Status.EQUIVALENT, selected.detection.getStatus());
        assertEquals(
            2,
            selected.materials.summary()
                .size());
        assertEquals(3, selected.materials.take(source, stack -> {}));
        assertEquals(0, source.remaining());
    }

    @Test
    public void unreviewedSameTierAmbiguityIsNotResolvedJustByOwningOneVariant() {
        entries.clear();
        add("base", "machine", 1, item, 1);
        add("ambiguous-a", "machine", 6, item, 6);
        add("ambiguous-b", "machine", 6, new Item(), 6);
        Source source = new Source(new ItemStack(item, 64, 6));
        assertNull(select("base", UpgradeDirection.UPGRADE, 3, source));
        assertEquals(0, source.simulatedCalls);
    }

    @Test
    public void missingIntermediateRegistrationsDoNotPreventARegisteredStockedTarget() {
        entries.clear();
        add("base", "pipe", 1, item, 9);
        add("higher", "pipe", 6, item, 2);
        UpgradeTargetSelection selected = select(
            "base",
            UpgradeDirection.UPGRADE,
            2,
            new Source(new ItemStack(item, 2, 2)));
        assertTier(6, selected);
        assertEquals(2, selected.materials.available);
        assertEquals(
            2,
            selected.materials.displayTarget()
                .getItemDamage());
    }

    @Test
    public void nbtPartsCannotPayForPlainTargetParts() {
        ItemStack configured = stock(6, 64);
        configured.setTagCompound(new NBTTagCompound());
        configured.getTagCompound()
            .setString("owner", "another player");
        UpgradeTargetSelection selected = select("tier-1", UpgradeDirection.UPGRADE, 3, new Source(configured));
        assertTier(2, selected);
        assertEquals(0, selected.materials.available);
    }

    @Test
    public void inventoryChangesCannotSilentlyChangeTheConfirmedTargetTier() {
        UpgradeTargetSelection first = select("tier-1", UpgradeDirection.UPGRADE, 3, new Source(stock(6, 3)));
        UpgradeTargetSelection changed = select(
            "tier-1",
            UpgradeDirection.UPGRADE,
            3,
            new Source(stock(2, 3), stock(6, 3)));
        BlockPos origin = new BlockPos(0, 64, 0);
        List<BlockPos> positions = Arrays.asList(origin, new BlockPos(1, 64, 0), new BlockPos(2, 64, 0));
        ItemStack source = stock(1, 1);
        UpgradePreview original = new UpgradePreview(
            origin,
            true,
            1,
            UpgradeDirection.UPGRADE,
            first.detection,
            source,
            first.materials,
            positions,
            UpgradeFailure.READY);
        UpgradePreview current = new UpgradePreview(
            origin,
            true,
            1,
            UpgradeDirection.UPGRADE,
            changed.detection,
            source,
            changed.materials,
            positions,
            UpgradeFailure.READY);
        assertFalse(original.sameSelection(current));
    }

    @Test
    public void highestLowestAndUnknownIdentitiesHaveNoTargetsOrMaterialQueries() {
        UpgradeIndex index = new UpgradeIndex(entries);
        Source source = new Source(stock(3, 64));
        assertNull(
            UpgradeTargetSelection
                .preview(index.targets("tier-8", UpgradeDirection.UPGRADE), this::options, 3, false, () -> source));
        assertNull(
            UpgradeTargetSelection
                .preview(index.targets("tier-1", UpgradeDirection.DOWNGRADE), this::options, 3, false, () -> source));
        assertNull(
            UpgradeTargetSelection
                .preview(index.targets("unknown", UpgradeDirection.UPGRADE), this::options, 3, false, () -> source));
        assertEquals(0, source.simulatedCalls);
    }

    @Test
    public void orderedGradeQueryIsImmutableAndIndependentOfRegistrationIds() {
        UpgradeIndex index = new UpgradeIndex(entries);
        List<DetectionResult> grades = index.targets("tier-1", UpgradeDirection.UPGRADE);
        assertEquals(7, grades.size());
        assertEquals(
            2,
            grades.get(0)
                .getCandidates()
                .get(0)
                .getTier());
        assertEquals(
            8,
            grades.get(6)
                .getCandidates()
                .get(0)
                .getTier());
        try {
            grades.clear();
            fail("Targets must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertEquals(
                7,
                index.targets("tier-1", UpgradeDirection.UPGRADE)
                    .size());
        }
    }

    private static final class Source implements IItemSource {

        private final List<ItemStack> stock = new ArrayList<>();
        int simulatedCalls;
        int actualCalls;

        Source(ItemStack... stacks) {
            for (ItemStack stack : stacks) stock.add(stack.copy());
        }

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> filter, boolean simulate, int requested) {
            if (simulate) simulatedCalls++;
            else actualCalls++;
            Map<ItemStack, Integer> result = new LinkedHashMap<>();
            for (ItemStack stack : stock) {
                if (stack.stackSize <= 0 || !filter.test(stack)) continue;
                int amount = Math.min(requested, stack.stackSize);
                ItemStack unit = stack.copy();
                unit.stackSize = 1;
                result.put(unit, amount);
                if (!simulate) stack.stackSize -= amount;
                requested -= amount;
                if (requested == 0) break;
            }
            return result;
        }

        int remaining() {
            return stock.stream()
                .mapToInt(stack -> stack.stackSize)
                .sum();
        }
    }
}
