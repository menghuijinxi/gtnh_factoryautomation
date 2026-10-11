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

public class TFFTUpgradeAdapterTest {

    private static final AtomicInteger IDS = new AtomicInteger(3650);
    private final Block block = new Block(Material.iron) {};
    private final List<UpgradeEntry> entries = new ArrayList<>();
    private final Map<String, ItemStack> targets = new LinkedHashMap<>();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        register(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    @Before
    public void registerStorageBlock() throws ReflectiveOperationException {
        registerBlock(block, true);
    }

    private static void registerBlock(Block block, boolean exactMetadata) throws ReflectiveOperationException {
        int id = IDS.getAndIncrement();
        String name = "factoryautomation_test:tfft_storage_" + id;
        register(Block.blockRegistry, id, name, block);
        register(Item.itemRegistry, id, name, new ItemBlock(block) {

            @Override
            public int getMetadata(int meta) {
                return exactMetadata ? meta : 0;
            }
        });
    }

    private static void register(Object registry, int id, String name, Object value)
        throws ReflectiveOperationException {
        java.lang.reflect.Method method = registry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        method.setAccessible(true);
        method.invoke(registry, id, name, value);
    }

    private String key(int meta) {
        return TieredBlockFamily.key(Block.blockRegistry.getNameForObject(block), meta);
    }

    private UpgradeIndex index() {
        TFFTUpgradeAdapter.append(entries, targets, block);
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

    private UpgradeTargetSelection select(UpgradeIndex index, int meta, UpgradeDirection direction, int required,
        boolean creative, IItemSource stock) {
        return UpgradeTargetSelection
            .preview(index.targets(key(meta), direction), this::options, required, creative, () -> stock);
    }

    @Test
    public void nativeStorageGradesSupportT1ThroughT10InBothDirectionsWithExactItems() {
        UpgradeIndex index = index();
        assertEquals(10, index.size());
        assertEquals(1, index.familyCount());
        for (int meta = 1; meta <= 10; meta++) {
            assertTrue(ItemStack.areItemStacksEqual(new ItemStack(block, 1, meta), targets.get(key(meta))));
            DetectionResult next = index.detect(key(meta));
            assertEquals(
                "T" + meta,
                next.getSource()
                    .getGrade());
            if (meta == 10) continue;
            assertEquals(DetectionResult.Status.UNIQUE, next.getStatus());
            assertEquals(
                key(meta + 1),
                next.getCandidates()
                    .get(0)
                    .getKey());
            DetectionResult previous = index.detect(key(meta + 1), UpgradeDirection.DOWNGRADE);
            assertEquals(
                key(meta),
                previous.getCandidates()
                    .get(0)
                    .getKey());
            assertFalse(next.skipsTier());
        }
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect(key(1), UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect(key(10))
                .getStatus());
    }

    @Test
    public void casingAndOutOfRangeMetadataNeverJoinTheStorageFamily() {
        UpgradeIndex index = index();
        for (int meta : new int[] { -1, 0, 11, 32767 }) {
            assertFalse(index.contains(key(meta)));
            assertFalse(targets.containsKey(key(meta)));
            assertEquals(
                DetectionResult.Status.UNSUPPORTED,
                index.detect(key(meta))
                    .getStatus());
        }
    }

    @Test
    public void creativeMovesOneStorageGradeWithoutReadingStock() {
        UpgradeIndex index = index();
        IItemSource forbidden = (filter, simulate, count) -> {
            throw new AssertionError("Creative queried materials");
        };
        UpgradeTargetSelection up = select(index, 1, UpgradeDirection.UPGRADE, 72, true, forbidden);
        assertEquals(72, up.materials.available);
        assertEquals(
            2,
            up.materials.displayTarget()
                .getItemDamage());
        UpgradeTargetSelection down = select(index, 10, UpgradeDirection.DOWNGRADE, 72, true, forbidden);
        assertEquals(
            9,
            down.materials.displayTarget()
                .getItemDamage());
    }

    @Test
    public void survivalUsesTheNearestSufficientStorageTierInBothDirectionsAndPaysExactly() {
        UpgradeIndex index = index();
        Source stock = new Source(
            new ItemStack(block, 50, 2),
            new ItemStack(block, 72, 6),
            new ItemStack(block, 72, 9));
        UpgradeTargetSelection up = select(index, 1, UpgradeDirection.UPGRADE, 72, false, stock);
        assertEquals(
            6,
            up.materials.displayTarget()
                .getItemDamage());
        assertEquals(72, up.materials.available);
        assertEquals(194, stock.remaining());
        UpgradeTargetSelection down = select(index, 10, UpgradeDirection.DOWNGRADE, 72, false, stock);
        assertEquals(
            9,
            down.materials.displayTarget()
                .getItemDamage());
        assertEquals(72, up.materials.take(stock, stack -> assertEquals(6, stack.getItemDamage())));
        assertEquals(122, stock.remaining());
    }

    @Test
    public void differentStorageGradesCannotCombineToPayForTheWholeGroup() {
        UpgradeIndex index = index();
        Source stock = new Source(new ItemStack(block, 50, 2), new ItemStack(block, 22, 6));
        UpgradeTargetSelection selected = select(index, 1, UpgradeDirection.UPGRADE, 72, false, stock);
        assertEquals(
            2,
            selected.materials.displayTarget()
                .getItemDamage());
        assertEquals(50, selected.materials.available);
        assertEquals(0, selected.materials.take(stock, stack -> fail("Incomplete plan extracted materials")));
        assertEquals(72, stock.remaining());
    }

    @Test
    public void invalidPlacementMetadataAndTileEntitiesAreRejected() throws ReflectiveOperationException {
        Block lossyMetadata = new Block(Material.iron) {};
        registerBlock(lossyMetadata, false);
        TFFTUpgradeAdapter.append(entries, targets, lossyMetadata);
        assertTrue(entries.isEmpty());
        Block tileBlock = new Block(Material.iron) {

            @Override
            public boolean hasTileEntity(int meta) {
                return true;
            }
        };
        registerBlock(tileBlock, true);
        TFFTUpgradeAdapter.append(entries, targets, tileBlock);
        assertTrue(targets.isEmpty());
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
