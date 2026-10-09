package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

public class MaterialSimulationTest {

    private final Item item = new Item();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    @Test
    public void oneEnergyHatchSeenByTwoExtractorsRemainsOneOfTwoRequired() {
        SharedSource source = new SharedSource(new ItemStack(item), 1, 2);
        // This reproduces StructureCompat querying the same network through overlapping wireless extractors.
        assertEquals(
            2,
            source.take(stack -> true, true, 2)
                .values()
                .stream()
                .mapToInt(Integer::intValue)
                .sum());
        UpgradeMaterials plan = preview(source, 2);
        assertEquals(1, plan.available);
        assertEquals(0, plan.take(source, stack -> fail("Insufficient stock must not be consumed")));
        assertEquals(1, source.remaining);
        assertEquals(0, source.actualCalls);
    }

    @Test
    public void fiftyGlassSeenByThreeExtractorsCannotPayForSeventyTwo() {
        SharedSource source = new SharedSource(new ItemStack(item), 50, 3);
        UpgradeMaterials plan = preview(source, 72);
        assertEquals(50, plan.available);
        assertEquals(0, plan.take(source, stack -> fail("Insufficient glass must not be consumed")));
        assertEquals(50, source.remaining);
    }

    @Test
    public void enoughSharedStockCanBeConsumedExactlyOnce() {
        SharedSource source = new SharedSource(new ItemStack(item), 72, 3);
        UpgradeMaterials plan = preview(source, 72);
        assertEquals(72, plan.available);
        MaterialEscrow escrow = new MaterialEscrow();
        assertEquals(72, plan.take(source, escrow::record));
        assertEquals(72, escrow.count());
        assertEquals(0, source.remaining);
    }

    @Test
    public void preflightAlsoRejectsSharedStockThatDecreasedAfterPreview() {
        SharedSource source = new SharedSource(new ItemStack(item), 2, 3);
        UpgradeMaterials plan = preview(source, 2);
        source.remaining = 1;
        assertEquals(0, plan.take(source, stack -> fail("Preflight must detect the actual shortfall")));
        assertEquals(0, source.actualCalls);
    }

    @Test
    public void filteredTerminalViewsReserveTheSameUnderlyingInventory() {
        Object inventory = new Object();
        MaterialSimulation.InventoryIdentity firstView = () -> inventory;
        MaterialSimulation.InventoryIdentity secondView = () -> inventory;
        withinQuery(() -> {
            assertEquals(
                50,
                MaterialSimulation.extract(firstView, new ItemStack(item), 72, count -> Math.min(count, 50)));
            assertEquals(
                0,
                MaterialSimulation.extract(secondView, new ItemStack(item), 22, count -> Math.min(count, 50)));
        });
    }

    @Test
    public void terminalsWithDifferentPowerLimitsCanUseTheRemainingSharedStock() {
        Object inventory = new Object();
        withinQuery(() -> {
            assertEquals(
                30,
                MaterialSimulation.extract(inventory, new ItemStack(item), 30, count -> Math.min(count, 100)));
            assertEquals(
                42,
                MaterialSimulation.extract(inventory, new ItemStack(item), 42, count -> Math.min(count, 100)));
        });
    }

    @Test
    public void independentNetworksAndDifferentItemVariantsKeepSeparateReservations() {
        Object first = new Object();
        Object second = new Object();
        ItemStack tagged = new ItemStack(item);
        tagged.setTagCompound(new NBTTagCompound());
        tagged.getTagCompound()
            .setString("owner", "player");
        withinQuery(() -> {
            assertEquals(1, MaterialSimulation.extract(first, new ItemStack(item), 2, count -> 1));
            assertEquals(1, MaterialSimulation.extract(second, new ItemStack(item), 2, count -> 1));
            assertEquals(1, MaterialSimulation.extract(first, new ItemStack(item, 1, 1), 2, count -> 1));
            assertEquals(1, MaterialSimulation.extract(first, tagged, 2, count -> 1));
            assertEquals(0, MaterialSimulation.extract(first, new ItemStack(item), 2, count -> 1));
        });
    }

    @Test
    public void repeatedPreviewsHaveFreshReservationsAndDoNotChangeNormalProjectorQueries() {
        SharedSource source = new SharedSource(new ItemStack(item), 50, 3);
        assertEquals(50, preview(source, 72).available);
        assertEquals(50, preview(source, 72).available);
        assertEquals(
            72,
            source.take(stack -> true, true, 72)
                .values()
                .stream()
                .mapToInt(Integer::intValue)
                .sum());
        assertEquals(50, source.remaining);
    }

    @Test
    public void exceptionAlwaysClearsReservations() {
        Object inventory = new Object();
        try {
            withinQuery(() -> {
                MaterialSimulation.extract(inventory, new ItemStack(item), 2, count -> 1);
                throw new IllegalStateException("Terminal disconnected");
            });
            fail("Expected provider failure");
        } catch (IllegalStateException expected) {
            assertEquals(1, MaterialSimulation.extract(inventory, new ItemStack(item), 2, count -> 1));
        }
    }

    private UpgradeMaterials preview(SharedSource source, int required) {
        return UpgradeMaterials.preview(Collections.singletonList(source.unit), required, false, () -> source);
    }

    private static void withinQuery(Runnable action) {
        MaterialSimulation.query((predicate, simulate, count) -> {
            action.run();
            return Collections.emptyMap();
        }, stack -> true, 72);
    }

    /** Models overlapping StructureCompat extractors, with actual withdrawals sharing the same stock. */
    private static final class SharedSource implements IItemSource {

        final Object inventory = new Object();
        final ItemStack unit;
        final int extractors;
        int remaining;
        int actualCalls;

        SharedSource(ItemStack unit, int remaining, int extractors) {
            this.unit = unit;
            this.remaining = remaining;
            this.extractors = extractors;
        }

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> predicate, boolean simulate, int count) {
            if (!simulate) actualCalls++;
            Map<ItemStack, Integer> extracted = new LinkedHashMap<>();
            if (!predicate.test(unit)) return extracted;
            int found = 0;
            for (int i = 0; i < extractors && found < count; i++) {
                int requested = count - found;
                int amount = simulate
                    ? (int) MaterialSimulation.extract(inventory, unit, requested, n -> Math.min(n, remaining))
                    : Math.min(requested, remaining);
                if (amount == 0) continue;
                extracted.merge(unit, amount, Integer::sum);
                found += amount;
                if (!simulate) remaining -= amount;
            }
            return extracted;
        }
    }
}
