package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.oredict.OreDictionary;

import org.junit.Before;
import org.junit.Test;

public class StructureChannelBlocksTest {

    private static final AtomicInteger NEXT_BLOCK_ID = new AtomicInteger(3500);

    private final Block block = new TestBlock();
    private final ItemBlock item = new ItemBlock(block) {

        @Override
        public int getMetadata(int meta) {
            return meta;
        }
    };

    @Before
    public void registerTestBlockAndItem() throws ReflectiveOperationException {
        // Raw registration avoids Forge's launch loader while keeping Minecraft's item/block ID lookup real.
        int id = NEXT_BLOCK_ID.getAndIncrement();
        String name = "factoryautomation_test:channel_block_" + id;
        for (Object[] entry : new Object[][] { { Block.blockRegistry, block }, { Item.itemRegistry, item } }) {
            java.lang.reflect.Method register = entry[0].getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(entry[0], id, name, entry[1]);
        }
    }

    private UpgradeIndex index(String name, Map<ItemStack, Integer> registrations) {
        Map<Integer, Integer> tiers = StructureChannelBlocks.tiers(block, registrations);
        return new UpgradeIndex(
            TieredBlockFamily.entries(name, tiers.keySet(), tiers::get, Integer::toString)
                .values());
    }

    @Test
    public void registeredStructuralPipeChainSupportsBronzeThroughTungstensteelInBothDirections() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        IntStream.rangeClosed(12, 15)
            .forEach(meta -> registrations.put(new ItemStack(item, 1, meta), meta - 11));
        assertEveryStep("gregtech:gt.blockcasings2", index("gregtech:gt.blockcasings2", registrations), 12, 15);
    }

    @Test
    public void registeredItemPipeChainSupportsTinThroughBlackPlutoniumInBothDirections() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        IntStream.rangeClosed(0, 7)
            .forEach(meta -> registrations.put(new ItemStack(item, 1, meta), meta + 1));
        assertEveryStep("gregtech:gt.blockcasings11", index("gregtech:gt.blockcasings11", registrations), 0, 7);
    }

    @Test
    public void registeredComponentAssemblyLineCasingsSupportLvThroughMaxInBothDirections() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        // GT 5.09.54.183 registers casing meta 0..13 with channel grades 1..14 (LV..MAX).
        IntStream.rangeClosed(0, 13)
            .forEach(meta -> registrations.put(new ItemStack(item, 1, meta), meta + 1));
        String name = "goodgenerator:componentAssemblylineCasing";
        UpgradeIndex index = index(name, registrations);
        assertEveryStep(name, index, 0, 13);
        assertEquals(
            1,
            index.detect(TieredBlockFamily.key(name, 0))
                .getSource()
                .getTier());
        assertEquals(
            14,
            index.detect(TieredBlockFamily.key(name, 13))
                .getSource()
                .getTier());
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect(TieredBlockFamily.key(name, 14))
                .getStatus());
        assertEquals(
            13,
            index.targets(TieredBlockFamily.key(name, 0), UpgradeDirection.UPGRADE)
                .size());
        assertEquals(
            13,
            index.targets(TieredBlockFamily.key(name, 13), UpgradeDirection.DOWNGRADE)
                .size());
    }

    @Test
    public void registeredSolenoidsSupportEveryMvThroughUmvStepAndKeepBoundaryTiers() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        IntStream.rangeClosed(0, 10)
            .forEach(meta -> registrations.put(new ItemStack(item, 1, meta), meta + 1));
        Map<Integer, Integer> tiers = StructureChannelBlocks.tiers(block, registrations);
        UpgradeIndex index = new UpgradeIndex(
            TieredBlockFamily.entries("solenoid", tiers.keySet(), meta -> meta + 2, Integer::toString)
                .values());
        assertEveryStep("solenoid", index, 0, 10);
        assertEquals(
            2,
            index.detect(TieredBlockFamily.key("solenoid", 0))
                .getSource()
                .getTier());
        assertEquals(
            12,
            index.detect(TieredBlockFamily.key("solenoid", 10))
                .getSource()
                .getTier());
    }

    private static void assertEveryStep(String name, UpgradeIndex index, int first, int last) {
        assertEquals(last - first + 1, index.size());
        for (int meta = first; meta < last; meta++) {
            DetectionResult next = index.detect(TieredBlockFamily.key(name, meta));
            DetectionResult previous = index.detect(TieredBlockFamily.key(name, meta + 1), UpgradeDirection.DOWNGRADE);
            assertEquals(DetectionResult.Status.UNIQUE, next.getStatus());
            assertEquals(DetectionResult.Status.UNIQUE, previous.getStatus());
            assertEquals(
                TieredBlockFamily.key(name, meta + 1),
                next.getCandidates()
                    .get(0)
                    .getKey());
            assertEquals(
                TieredBlockFamily.key(name, meta),
                previous.getCandidates()
                    .get(0)
                    .getKey());
            assertFalse(next.skipsTier());
        }
        assertEquals(
            DetectionResult.Status.NO_LOWER_REGISTERED,
            index.detect(TieredBlockFamily.key(name, first), UpgradeDirection.DOWNGRADE)
                .getStatus());
        assertEquals(
            DetectionResult.Status.NO_HIGHER_REGISTERED,
            index.detect(TieredBlockFamily.key(name, last))
                .getStatus());
    }

    @Test
    public void channelGradesDetermineTheOrderRatherThanConsecutiveMetadata() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        registrations.put(new ItemStack(item, 1, 9), 1);
        registrations.put(new ItemStack(item, 1, 4), 2);
        registrations.put(new ItemStack(item, 1, 12), 3);
        UpgradeIndex index = index("pipe", registrations);
        assertEquals(
            TieredBlockFamily.key("pipe", 4),
            index.detect(TieredBlockFamily.key("pipe", 9))
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            TieredBlockFamily.key("pipe", 9),
            index.detect(TieredBlockFamily.key("pipe", 4), UpgradeDirection.DOWNGRADE)
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(
            DetectionResult.Status.UNSUPPORTED,
            index.detect(TieredBlockFamily.key("pipe", 10))
                .getStatus());
    }

    @Test
    public void otherBlocksFramesWildcardNbtAndTileEntitiesCannotBecomeTargets() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        registrations.put(new ItemStack(item, 1, 2), 1);
        registrations.put(new ItemStack(new ItemBlock(new TestBlock()), 1, 0), 2);
        registrations.put(new ItemStack(item, 1, OreDictionary.WILDCARD_VALUE), 3);
        registrations.put(new ItemStack(new Item()), 4);
        registrations.put(new ItemStack(item, 1, 6), 0);
        registrations.put(new ItemStack(item, 1, 7), null);
        registrations.put(new ItemStack(item, 1, 99), 5);
        ItemStack withNbt = new ItemStack(item, 1, 8);
        withNbt.setTagCompound(new NBTTagCompound());
        registrations.put(withNbt, 6);
        registrations.put(null, 7);
        assertEquals(Collections.singletonMap(2, 1), StructureChannelBlocks.tiers(block, registrations));
    }

    @Test
    public void sameGradeCandidatesStayAmbiguousAndMissingGradesStayGaps() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        registrations.put(new ItemStack(item, 1, 0), 1);
        registrations.put(new ItemStack(item, 1, 1), 2);
        registrations.put(new ItemStack(item, 1, 2), 2);
        UpgradeIndex index = index("pipe", registrations);
        assertEquals(
            DetectionResult.Status.AMBIGUOUS,
            index.detect(TieredBlockFamily.key("pipe", 0))
                .getStatus());
        registrations.clear();
        registrations.put(new ItemStack(item, 1, 0), 1);
        registrations.put(new ItemStack(item, 1, 5), 3);
        assertTrue(
            index("pipe", registrations).detect(TieredBlockFamily.key("pipe", 0))
                .skipsTier());
    }

    @Test
    public void differentReviewedBlocksRemainSeparateFamilies() {
        List<UpgradeEntry> registrations = new ArrayList<>();
        for (String family : new String[] { "pipe", "item_pipe", "solenoid" }) {
            registrations.addAll(
                TieredBlockFamily.entries(family, java.util.Arrays.asList(0, 1), meta -> meta + 1, Integer::toString)
                    .values());
        }
        UpgradeIndex index = new UpgradeIndex(registrations);
        assertEquals(3, index.familyCount());
        assertEquals(
            TieredBlockFamily.key("pipe", 1),
            index.detect(TieredBlockFamily.key("pipe", 0))
                .getCandidates()
                .get(0)
                .getKey());
    }

    @Test
    public void conflictingDuplicateRegistrationsAreRejected() {
        Map<ItemStack, Integer> registrations = new LinkedHashMap<>();
        registrations.put(new ItemStack(item, 1, 2), 1);
        registrations.put(new ItemStack(item, 1, 2), 2);
        assertThrows(IllegalArgumentException.class, () -> StructureChannelBlocks.tiers(block, registrations));
    }

    private static final class TestBlock extends Block {

        TestBlock() {
            super(Material.iron);
        }

        @Override
        public boolean hasTileEntity(int meta) {
            return meta == 99;
        }
    }
}
