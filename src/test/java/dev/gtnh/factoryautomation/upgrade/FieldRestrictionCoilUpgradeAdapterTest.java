package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import org.apache.commons.lang3.tuple.Pair;
import org.junit.BeforeClass;
import org.junit.Test;

public class FieldRestrictionCoilUpgradeAdapterTest {

    private static final AtomicInteger IDS = new AtomicInteger(3800);
    private final List<UpgradeEntry> entries = new ArrayList<>();
    private final Map<String, ItemStack> targets = new LinkedHashMap<>();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        register(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    private static void register(Object registry, int id, String name, Object value)
        throws ReflectiveOperationException {
        java.lang.reflect.Method method = registry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        method.setAccessible(true);
        method.invoke(registry, id, name, value);
    }

    private Block block(boolean exact, boolean tile) throws ReflectiveOperationException {
        Block block = new Block(Material.iron) {

            @Override
            public boolean hasTileEntity(int meta) {
                return tile;
            }
        };
        int id = IDS.getAndIncrement();
        String name = "factoryautomation_test:field_coil_" + id;
        register(Block.blockRegistry, id, name, block);
        register(Item.itemRegistry, id, name, new ItemBlock(block) {

            @Override
            public int getMetadata(int meta) {
                return exact ? meta : 0;
            }
        });
        return block;
    }

    private String key(Block block, int meta) {
        return TieredBlockFamily.key(Block.blockRegistry.getNameForObject(block), meta);
    }

    @Test
    public void nativeTierApiOrdersFourDifferentBlocksInBothDirections() throws ReflectiveOperationException {
        List<Pair<Block, Integer>> variants = new ArrayList<>();
        Map<Block, Integer> tiers = new IdentityHashMap<>();
        for (int tier = 1; tier <= 4; tier++) {
            Block block = block(true, false);
            variants.add(Pair.of(block, 0));
            tiers.put(block, tier);
        }
        List<Pair<Block, Integer>> reversed = new ArrayList<>(variants);
        Collections.reverse(reversed);
        FieldRestrictionCoilUpgradeAdapter.append(entries, targets, reversed, (block, meta) -> tiers.get(block));
        UpgradeIndex index = new UpgradeIndex(entries);
        assertEquals(4, index.size());
        assertEquals(1, index.familyCount());
        for (int tier = 1; tier <= 4; tier++) {
            Block source = variants.get(tier - 1)
                .getLeft();
            DetectionResult up = index.detect(key(source, 0));
            DetectionResult down = index.detect(key(source, 0), UpgradeDirection.DOWNGRADE);
            assertEquals(
                "T" + tier,
                up.getSource()
                    .getGrade());
            assertEquals(
                tier,
                up.getSource()
                    .getTier());
            assertTrue(ItemStack.areItemStacksEqual(new ItemStack(source), targets.get(key(source, 0))));
            if (tier < 4) {
                assertEquals(DetectionResult.Status.UNIQUE, up.getStatus());
                assertEquals(
                    key(
                        variants.get(tier)
                            .getLeft(),
                        0),
                    up.getCandidates()
                        .get(0)
                        .getKey());
            } else assertEquals(DetectionResult.Status.NO_HIGHER_REGISTERED, up.getStatus());
            if (tier > 1) {
                assertEquals(DetectionResult.Status.UNIQUE, down.getStatus());
                assertEquals(
                    key(
                        variants.get(tier - 2)
                            .getLeft(),
                        0),
                    down.getCandidates()
                        .get(0)
                        .getKey());
            } else assertEquals(DetectionResult.Status.NO_LOWER_REGISTERED, down.getStatus());
            assertFalse(index.contains(key(source, 1)));
        }
    }

    @Test
    public void placementMetadataComesFromNativeVariantsAndMissingGradesAreNotInvented()
        throws ReflectiveOperationException {
        Block low = block(true, false);
        Block high = block(true, false);
        FieldRestrictionCoilUpgradeAdapter.append(
            entries,
            targets,
            Arrays.asList(Pair.of(high, 3), Pair.of(low, 7)),
            (block, meta) -> block == low && meta == 7 ? 1 : block == high && meta == 3 ? 4 : null);
        UpgradeIndex index = new UpgradeIndex(entries);
        assertEquals(2, index.size());
        DetectionResult result = index.detect(key(low, 7));
        assertTrue(result.skipsTier());
        assertEquals(
            key(high, 3),
            result.getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            3,
            targets.get(key(high, 3))
                .getItemDamage());
        assertEquals(
            key(low, 7),
            index.detect(key(high, 3), UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void incompleteUnknownAndUnsafeNativeVariantsAreExcluded() throws ReflectiveOperationException {
        Block valid = block(true, false);
        Block lossy = block(false, false);
        Block tile = block(true, true);
        Block unregistered = new Block(Material.iron) {};
        FieldRestrictionCoilUpgradeAdapter.append(
            entries,
            targets,
            Arrays.asList(
                null,
                Pair.of(null, 0),
                Pair.of(valid, null),
                Pair.of(unregistered, 0),
                Pair.of(lossy, 3),
                Pair.of(tile, 0),
                Pair.of(valid, -1),
                Pair.of(valid, 32767),
                Pair.of(valid, 1),
                Pair.of(valid, 2),
                Pair.of(valid, 0)),
            (block, meta) -> meta == 1 ? null : meta == 2 ? 0 : 1);
        assertEquals(1, entries.size());
        assertEquals(Collections.singleton(key(valid, 0)), targets.keySet());
    }
}
