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
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

public class EssentiaCellUpgradeAdapterTest {

    private static final AtomicInteger IDS = new AtomicInteger(3700);
    private final Block block = new Block(Material.iron) {};
    private final List<UpgradeEntry> entries = new ArrayList<>();
    private final Map<String, ItemStack> targets = new LinkedHashMap<>();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        register(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    @Before
    public void registerCellBlock() throws ReflectiveOperationException {
        registerBlock(block, true);
    }

    private static void registerBlock(Block block, boolean exactMetadata) throws ReflectiveOperationException {
        int id = IDS.getAndIncrement();
        String name = "factoryautomation_test:essentia_cell_" + id;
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

    private UpgradeIndex index(ItemStack... nativeTiers) {
        EssentiaCellUpgradeAdapter.append(entries, targets, block, Arrays.asList(nativeTiers));
        return new UpgradeIndex(entries);
    }

    private UpgradeIndex index() {
        return index(
            new ItemStack(block, 1, 0),
            new ItemStack(block, 1, 1),
            new ItemStack(block, 1, 2),
            new ItemStack(block, 1, 3));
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
    public void allFourNativeCellGradesSupportBothDirectionsAndBoundaries() {
        UpgradeIndex index = index();
        assertEquals(4, index.size());
        assertEquals(1, index.familyCount());
        for (int meta = 0; meta < 4; meta++) {
            assertTrue(ItemStack.areItemStacksEqual(new ItemStack(block, 1, meta), targets.get(key(meta))));
            DetectionResult next = index.detect(key(meta));
            assertEquals(
                "T" + (meta + 1),
                next.getSource()
                    .getGrade());
            if (meta == 3) continue;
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
            index.detect(key(0), UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect(key(3))
                .getStatus());
        for (int meta : new int[] { -1, 4, 32767 }) {
            assertEquals(
                DetectionResult.Status.UNSUPPORTED,
                index.detect(key(meta))
                    .getStatus());
            assertFalse(targets.containsKey(key(meta)));
        }
    }

    @Test
    public void gradesFollowNativeReferencesRatherThanMetadataArithmetic() {
        UpgradeIndex index = index(
            new ItemStack(block, 1, 0),
            new ItemStack(block, 1, 3),
            new ItemStack(block, 1, 1),
            new ItemStack(block, 1, 2));
        assertEquals(
            key(3),
            index.detect(key(0))
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            key(1),
            index.detect(key(3))
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            key(3),
            index.detect(key(1), UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void absentReferencesDoNotSynthesizeMissingItems() {
        UpgradeIndex index = index(new ItemStack(block, 1, 0), null, new ItemStack(block, 1, 2), null);
        assertEquals(2, index.size());
        assertTrue(
            index.detect(key(0))
                .skipsTier());
        assertEquals(
            key(2),
            index.detect(key(0))
                .getCandidates()
                .get(0)
                .getKey());
        assertFalse(targets.containsKey(key(1)));
        assertFalse(targets.containsKey(key(3)));
    }

    @Test
    public void creativeSelectsAdjacentGradesWithoutQueryingOrConsumingMaterials() {
        UpgradeIndex index = index();
        IItemSource forbidden = (filter, simulate, count) -> {
            throw new AssertionError("Creative queried materials");
        };
        UpgradeTargetSelection up = select(index, 0, UpgradeDirection.UPGRADE, 28, true, forbidden);
        assertEquals(28, up.materials.available);
        assertEquals(
            1,
            up.materials.displayTarget()
                .getItemDamage());
        UpgradeTargetSelection down = select(index, 3, UpgradeDirection.DOWNGRADE, 28, true, forbidden);
        assertEquals(
            2,
            down.materials.displayTarget()
                .getItemDamage());
    }

    @Test
    public void survivalSkipsInsufficientGradesAndPaysForTheWholeGroupInBothDirections() {
        UpgradeIndex index = index();
        Source stock = new Source(new ItemStack(block, 12, 1), new ItemStack(block, 28, 3));
        UpgradeTargetSelection up = select(index, 0, UpgradeDirection.UPGRADE, 28, false, stock);
        assertEquals(
            3,
            up.materials.displayTarget()
                .getItemDamage());
        assertEquals(28, up.materials.available);
        assertEquals(40, stock.remaining());
        assertEquals(28, up.materials.take(stock, stack -> assertEquals(3, stack.getItemDamage())));
        assertEquals(12, stock.remaining());
        Source lowerStock = new Source(new ItemStack(block, 12, 2), new ItemStack(block, 28, 0));
        UpgradeTargetSelection down = select(index, 3, UpgradeDirection.DOWNGRADE, 28, false, lowerStock);
        assertEquals(
            0,
            down.materials.displayTarget()
                .getItemDamage());
        assertEquals(28, down.materials.take(lowerStock, stack -> assertEquals(0, stack.getItemDamage())));
        assertEquals(12, lowerStock.remaining());
    }

    @Test
    public void differentGradesCannotCombineToReportSufficientStock() {
        UpgradeIndex index = index();
        Source stock = new Source(new ItemStack(block, 12, 1), new ItemStack(block, 16, 3));
        UpgradeTargetSelection selected = select(index, 0, UpgradeDirection.UPGRADE, 28, false, stock);
        assertEquals(
            1,
            selected.materials.displayTarget()
                .getItemDamage());
        assertEquals(12, selected.materials.available);
        assertEquals(0, selected.materials.take(stock, stack -> fail("Incomplete plan extracted materials")));
        assertEquals(28, stock.remaining());
    }

    @Test
    public void wrongBlocksTaggedItemsAndWildcardReferencesAreExcluded() throws ReflectiveOperationException {
        Block otherBlock = new Block(Material.iron) {};
        registerBlock(otherBlock, true);
        ItemStack tagged = new ItemStack(block, 1, 1);
        tagged.setTagCompound(new NBTTagCompound());
        UpgradeIndex index = index(
            new ItemStack(otherBlock, 1, 0),
            tagged,
            new ItemStack(block, 1, 32767),
            new ItemStack(block, 1, 3));
        assertEquals(1, index.size());
        assertFalse(index.contains(key(0)));
        assertFalse(index.contains(key(1)));
        assertTrue(index.contains(key(3)));
    }

    @Test
    public void lossyPlacementAndTileEntitiesCannotSupplyUpgradeableTargets() throws ReflectiveOperationException {
        Block lossyMetadata = new Block(Material.iron) {};
        registerBlock(lossyMetadata, false);
        EssentiaCellUpgradeAdapter.append(
            entries,
            targets,
            lossyMetadata,
            Arrays.asList(new ItemStack(lossyMetadata, 1, 1), new ItemStack(lossyMetadata, 1, 2)));
        assertTrue(entries.isEmpty());
        Block tileBlock = new Block(Material.iron) {

            @Override
            public boolean hasTileEntity(int meta) {
                return true;
            }
        };
        registerBlock(tileBlock, true);
        EssentiaCellUpgradeAdapter.append(
            entries,
            targets,
            tileBlock,
            Arrays.asList(new ItemStack(tileBlock, 1, 0), new ItemStack(tileBlock, 1, 1)));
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
