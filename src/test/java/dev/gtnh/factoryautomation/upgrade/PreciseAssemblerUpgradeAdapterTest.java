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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

public class PreciseAssemblerUpgradeAdapterTest {

    private static final AtomicInteger IDS = new AtomicInteger(3600);
    private final Block imprecise = new Block(Material.iron) {};
    private final Block precise = new Block(Material.iron) {};
    private final List<UpgradeEntry> entries = new ArrayList<>();
    private final Map<String, ItemStack> targets = new LinkedHashMap<>();
    private final Map<ItemStack, Integer> registrations = new LinkedHashMap<>();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        register(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    @Before
    public void registerCasings() throws ReflectiveOperationException {
        for (Block block : new Block[] { imprecise, precise }) {
            int id = IDS.getAndIncrement();
            String name = "factoryautomation_test:unit_casing_" + id;
            register(Block.blockRegistry, id, name, block);
            register(Item.itemRegistry, id, name, new ItemBlock(block) {

                @Override
                public int getMetadata(int meta) {
                    return meta;
                }
            });
        }
        // Match the pinned loader, including its extra indicator; insertion order is deliberately reversed.
        for (int meta = 4; meta >= 0; meta--) registrations.put(new ItemStack(precise, 1, meta), meta + 2);
        registrations.put(new ItemStack(imprecise), 1);
    }

    private static void register(Object registry, int id, String name, Object value)
        throws ReflectiveOperationException {
        java.lang.reflect.Method method = registry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        method.setAccessible(true);
        method.invoke(registry, id, name, value);
    }

    private static String key(Block block, int meta) {
        return TieredBlockFamily.key(Block.blockRegistry.getNameForObject(block), meta);
    }

    private UpgradeIndex index() {
        entries.clear();
        targets.clear();
        PreciseAssemblerUpgradeAdapter.append(entries, targets, imprecise, precise, registrations);
        return new UpgradeIndex(entries);
    }

    private List<ItemStack> options(DetectionResult result) {
        return Collections.singletonList(
            targets.get(
                result.getCandidates()
                    .get(0)
                    .getKey())
                .copy());
    }

    private UpgradeTargetSelection select(UpgradeIndex index, String source, UpgradeDirection direction, int required,
        boolean creative, IItemSource stock) {
        return UpgradeTargetSelection
            .preview(index.targets(source, direction), this::options, required, creative, () -> stock);
    }

    @Test
    public void wholeChainSupportsBothDirectionsAcrossTheTwoBlocksAndStopsAtRealBoundaries() {
        UpgradeIndex index = index();
        List<String> chain = Arrays
            .asList(key(imprecise, 0), key(precise, 0), key(precise, 1), key(precise, 2), key(precise, 3));
        assertEquals(5, index.size());
        assertEquals(1, index.familyCount());
        for (int i = 0; i < chain.size() - 1; i++) {
            DetectionResult next = index.detect(chain.get(i));
            DetectionResult previous = index.detect(chain.get(i + 1), UpgradeDirection.DOWNGRADE);
            assertEquals(DetectionResult.Status.UNIQUE, next.getStatus());
            assertEquals(DetectionResult.Status.UNIQUE, previous.getStatus());
            assertEquals(
                chain.get(i + 1),
                next.getCandidates()
                    .get(0)
                    .getKey());
            assertEquals(
                chain.get(i),
                previous.getCandidates()
                    .get(0)
                    .getKey());
            assertFalse(next.skipsTier());
            assertEquals(
                "T" + i,
                next.getSource()
                    .getGrade());
        }
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect(chain.get(0), UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect(chain.get(4))
                .getStatus());
        assertTrue(ItemStack.areItemStacksEqual(new ItemStack(imprecise), targets.get(chain.get(0))));
        assertTrue(ItemStack.areItemStacksEqual(new ItemStack(precise, 1, 3), targets.get(chain.get(4))));
    }

    @Test
    public void phantomMkFiveOtherBlocksAndInvalidBaseMetadataAreExcluded() {
        registrations.put(new ItemStack(imprecise, 1, 1), 7);
        registrations.put(new ItemStack(new Item()), 8);
        UpgradeIndex index = index();
        assertEquals(5, index.size());
        assertFalse(index.contains(key(precise, 4)));
        assertFalse(index.contains(key(imprecise, 1)));
        assertFalse(targets.containsKey(key(precise, 4)));
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect(key(precise, 3))
                .getStatus());
    }

    @Test
    public void creativeCanUpgradeAndDowngradeAcrossBlocksWithoutAnyMaterials() {
        UpgradeIndex index = index();
        IItemSource forbidden = (filter, simulate, count) -> {
            throw new AssertionError("Creative queried materials");
        };
        UpgradeTargetSelection upgraded = select(
            index,
            key(imprecise, 0),
            UpgradeDirection.UPGRADE,
            72,
            true,
            forbidden);
        assertEquals(72, upgraded.materials.available);
        assertTrue(ItemStack.areItemStacksEqual(new ItemStack(precise), upgraded.materials.displayTarget()));
        UpgradeTargetSelection downgraded = select(
            index,
            key(precise, 0),
            UpgradeDirection.DOWNGRADE,
            72,
            true,
            forbidden);
        assertTrue(ItemStack.areItemStacksEqual(new ItemStack(imprecise), downgraded.materials.displayTarget()));
    }

    @Test
    public void survivalSkipsInsufficientNearerGradesAndPaysWithStockedMkFour() {
        UpgradeIndex index = index();
        Source stock = new Source(new ItemStack(precise, 50, 0), new ItemStack(precise, 72, 3));
        UpgradeTargetSelection selected = select(index, key(imprecise, 0), UpgradeDirection.UPGRADE, 72, false, stock);
        assertEquals(
            key(precise, 3),
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(72, selected.materials.available);
        assertTrue(selected.detection.skipsTier());
        assertEquals(122, stock.remaining());
        assertEquals(72, selected.materials.take(stock, stack -> assertEquals(3, stack.getItemDamage())));
        assertEquals(50, stock.remaining());
    }

    @Test
    public void survivalCanDowngradeToTheStockedImpreciseBlock() {
        UpgradeIndex index = index();
        Source stock = new Source(new ItemStack(imprecise, 4, 0));
        UpgradeTargetSelection selected = select(index, key(precise, 3), UpgradeDirection.DOWNGRADE, 4, false, stock);
        assertEquals(
            key(imprecise, 0),
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            4,
            selected.materials.take(stock, stack -> assertEquals(Item.getItemFromBlock(imprecise), stack.getItem())));
        assertEquals(0, stock.remaining());
    }

    @Test
    public void differentGradesCannotCombineToHideAMaterialShortage() {
        UpgradeIndex index = index();
        Source stock = new Source(new ItemStack(precise, 50, 0), new ItemStack(precise, 22, 3));
        UpgradeTargetSelection selected = select(index, key(imprecise, 0), UpgradeDirection.UPGRADE, 72, false, stock);
        assertEquals(
            key(precise, 0),
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(50, selected.materials.available);
        assertEquals(0, selected.materials.take(stock, stack -> fail("Incomplete plan extracted materials")));
        assertEquals(72, stock.remaining());
    }

    @Test
    public void missingIndicatorsAreNotSynthesizedFromMetadata() {
        registrations.entrySet()
            .removeIf(
                entry -> entry.getKey()
                    .getItem() == Item.getItemFromBlock(precise)
                    && entry.getKey()
                        .getItemDamage() == 1);
        UpgradeIndex index = index();
        assertFalse(index.contains(key(precise, 1)));
        assertEquals(
            key(precise, 2),
            index.detect(key(precise, 0))
                .getCandidates()
                .get(0)
                .getKey());
        assertTrue(
            index.detect(key(precise, 0))
                .skipsTier());
    }

    private static final class Source implements IItemSource {

        private final List<ItemStack> stock;

        Source(ItemStack... stacks) {
            stock = Arrays.asList(stacks);
        }

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> filter, boolean simulate, int requested) {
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
