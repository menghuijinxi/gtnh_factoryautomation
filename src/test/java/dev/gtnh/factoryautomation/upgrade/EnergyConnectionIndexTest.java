package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.BeforeClass;
import org.junit.Test;

import com.gtnewhorizon.structurelib.structure.IItemSource;

public class EnergyConnectionIndexTest {

    private final List<EnergyConnectionIndex.Rating> ratings = new ArrayList<>();
    private final Map<String, ItemStack> items = new LinkedHashMap<>();
    private final Item item = new Item();

    @BeforeClass
    public static void registerRawDamageHelper() throws ReflectiveOperationException {
        UpgradeTargetSelectionTest.registerRawDamageHelper();
    }

    private void add(String key, EnergyHatchFamily.Kind kind, int voltage, int amperes) {
        ratings.add(new EnergyConnectionIndex.Rating(key, kind, voltage, amperes, "V" + voltage));
        items.put(key, new ItemStack(item, 1, items.size() * 7));
    }

    private List<ItemStack> options(DetectionResult result) {
        return result.getCandidates()
            .stream()
            .map(
                entry -> items.get(entry.getKey())
                    .copy())
            .collect(Collectors.toList());
    }

    private Stock stock(String key, int count) {
        return new Stock(key, count);
    }

    private final class Stock implements IItemSource {

        private final ItemStack stack;
        int actualCalls;

        Stock(String key, int count) {
            stack = items.get(key)
                .copy();
            stack.stackSize = count;
        }

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> filter, boolean simulate, int requested) {
            if (!simulate) actualCalls++;
            if (!filter.test(stack) || stack.stackSize == 0) return Collections.emptyMap();
            return Collections.singletonMap(stack, Math.min(requested, stack.stackSize));
        }
    }

    private static List<String> keys(List<DetectionResult> targets) {
        return targets.stream()
            .map(
                result -> result.getCandidates()
                    .get(0)
                    .getKey())
            .collect(Collectors.toList());
    }

    private void setup() {
        add("wired", EnergyHatchFamily.Kind.WIRED, 6, 16);
        add("same", EnergyHatchFamily.Kind.WIRELESS, 6, 16);
        add("amperes", EnergyHatchFamily.Kind.WIRELESS, 6, 64);
        add("voltage", EnergyHatchFamily.Kind.WIRELESS, 7, 16);
        add("both", EnergyHatchFamily.Kind.WIRELESS, 8, 256);
    }

    @Test
    public void exactRatingComesFirstThenSmallestVoltageAndAmperageWithoutAnyDecrease() {
        setup();
        add("lower-voltage", EnergyHatchFamily.Kind.WIRELESS, 5, 4096);
        add("lower-amperes", EnergyHatchFamily.Kind.WIRELESS, 10, 4);
        add("own-connection", EnergyHatchFamily.Kind.WIRED, 7, 64);
        EnergyConnectionIndex index = new EnergyConnectionIndex(ratings);
        assertEquals(Arrays.asList("same", "amperes", "voltage", "both"), keys(index.targets("wired")));
        assertEquals(
            "same",
            index.detect("wired")
                .getCandidates()
                .get(0)
                .getKey());
        assertEquals(UpgradeFailure.READY, UpgradeService.detectionFailure(index.detect("wired")));
    }

    @Test
    public void wiredAndWirelessSwitchInBothDirectionsAtEqualRatings() {
        setup();
        EnergyConnectionIndex index = new EnergyConnectionIndex(ratings);
        assertEquals(Collections.singletonList("wired"), keys(index.targets("same")));
        assertTrue(index.contains("same"));
        assertFalse(index.contains("unknown"));
    }

    @Test
    public void laserTargetsAreWiredReceiversForConnectionSwitchesButNotOrdinaryWiredUpgrades() {
        add("laser", EnergyHatchFamily.Kind.LASER, 7, 1024);
        add("wireless", EnergyHatchFamily.Kind.WIRELESS, 7, 1024);
        add("normal", EnergyHatchFamily.Kind.WIRED, 7, 64);
        EnergyConnectionIndex index = new EnergyConnectionIndex(ratings);
        assertEquals(Collections.singletonList("wireless"), keys(index.targets("laser")));
        assertEquals(Collections.singletonList("laser"), keys(index.targets("wireless")));
        assertFalse(EnergyHatchFamily.oppositeConnection(EnergyHatchFamily.Kind.LASER, EnergyHatchFamily.Kind.WIRED));
        assertTrue(EnergyHatchFamily.canMigrate(EnergyHatchFamily.Kind.LASER, EnergyHatchFamily.Kind.WIRELESS));
        assertFalse(EnergyHatchFamily.canMigrate(EnergyHatchFamily.Kind.LASER, EnergyHatchFamily.Kind.WIRED));
        assertFalse(EnergyHatchFamily.canMigrate(null, EnergyHatchFamily.Kind.WIRELESS));
    }

    @Test
    public void equalRatingWithEnoughStockWinsAndInsufficientEqualStockCanUseMuchHigherRating() {
        setup();
        EnergyConnectionIndex index = new EnergyConnectionIndex(ratings);
        Stock exact = stock("same", 3);
        UpgradeTargetSelection selected = UpgradeTargetSelection
            .preview(index.targets("wired"), this::options, 3, false, () -> exact);
        assertEquals(
            "same",
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(3, selected.materials.available);
        assertEquals(0, exact.actualCalls);
        Stock higher = stock("both", 3);
        IItemSource combined = (filter, simulate, requested) -> {
            Map<ItemStack, Integer> available = new LinkedHashMap<>(stock("same", 2).take(filter, simulate, requested));
            available.putAll(higher.take(filter, simulate, requested));
            return available;
        };
        selected = UpgradeTargetSelection.preview(index.targets("wired"), this::options, 3, false, () -> combined);
        assertEquals(
            "both",
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(3, selected.materials.available);
        for (int i = 0; i < 3; i++) assertEquals(
            items.get("both")
                .getItemDamage(),
            selected.materials.replacement(i)
                .getItemDamage());
        assertEquals(0, higher.actualCalls);
    }

    @Test
    public void partialStockShowsMissingAmountAndNeverCombinesDifferentRatings() {
        setup();
        Stock higher = stock("both", 2);
        UpgradeTargetSelection selected = UpgradeTargetSelection
            .preview(new EnergyConnectionIndex(ratings).targets("wired"), this::options, 3, false, () -> higher);
        assertEquals(
            "both",
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(2, selected.materials.available);
        assertEquals(0, higher.actualCalls);
    }

    @Test
    public void creativeSwitchUsesEqualRatingsWithoutReadingAnyMaterials() {
        setup();
        UpgradeTargetSelection selected = UpgradeTargetSelection.preview(
            new EnergyConnectionIndex(ratings).targets("wired"),
            this::options,
            2,
            true,
            () -> { throw new AssertionError("Creative must not read stock"); });
        assertEquals(
            "same",
            selected.detection.getCandidates()
                .get(0)
                .getKey());
        assertEquals(2, selected.materials.available);
    }

    @Test
    public void duplicateModelRatingsStayAmbiguousAndNoCompatibleRatingHasSpecificFailure() {
        setup();
        add("same-duplicate", EnergyHatchFamily.Kind.WIRELESS, 6, 16);
        EnergyConnectionIndex index = new EnergyConnectionIndex(ratings);
        assertEquals(
            DetectionResult.Status.AMBIGUOUS,
            index.detect("wired")
                .getStatus());
        assertEquals(
            2,
            index.detect("wired")
                .getCandidates()
                .size());
        assertEquals(
            DetectionResult.Status.NO_CONNECTION_REGISTERED,
            index.detect("both")
                .getStatus());
        assertEquals(UpgradeFailure.NO_CONNECTION, UpgradeService.detectionFailure(index.detect("both")));
        assertTrue(
            index.targets("unknown")
                .isEmpty());
    }

    @Test
    public void snapshotDoesNotDependOnRegistrationOrderAndRejectsConflictingRatings() {
        setup();
        EnergyConnectionIndex first = new EnergyConnectionIndex(ratings);
        Collections.reverse(ratings);
        assertEquals(keys(first.targets("wired")), keys(new EnergyConnectionIndex(ratings).targets("wired")));
        ratings.clear();
        assertEquals(
            4,
            first.targets("wired")
                .size());
        assertThrows(
            UnsupportedOperationException.class,
            () -> first.targets("wired")
                .clear());
        add("same-id", EnergyHatchFamily.Kind.WIRED, 6, 16);
        add("same-id", EnergyHatchFamily.Kind.WIRELESS, 6, 16);
        assertThrows(IllegalArgumentException.class, () -> new EnergyConnectionIndex(ratings));
    }

    @Test
    public void switchingProfilesPreservesOwnerFacingAndTextureAndCapsLocalEnergy() throws Exception {
        UUID owner = UUID.randomUUID();
        NBTTagCompound original = new NBTTagCompound();
        original.setInteger("mID", 8);
        original.setString("mOwnerUuid", owner.toString());
        original.setString("mOwnerName", "player");
        original.setByte("mFacing", (byte) 3);
        original.setByte("texturePage", (byte) 2);
        original.setByte("textureIndex", (byte) 4);
        original.setLong("mStoredEnergy", 1000000);
        original.setInteger("amperes", 128);
        for (MachineStateMigration.Profile targetProfile : new MachineStateMigration.Profile[] {
            MachineStateMigration.Profile.HATCH, MachineStateMigration.Profile.ENERGY_MULTI,
            MachineStateMigration.Profile.WIRELESS_MULTI, MachineStateMigration.Profile.LASER }) {
            NBTTagCompound defaults = new NBTTagCompound();
            defaults.setInteger("mID", 20);
            NBTTagCompound migrated = MachineStateMigration.migrate(original, defaults, targetProfile, 512000);
            int planned = EnergyHatchState.targetAmperes(128, 256, 1024);
            EnergyHatchState
                .writeAmperes(migrated, planned, 1024, MachineStateMigration.configuredAmperes(targetProfile));
            WirelessHatchState.validateOwner(migrated.getString("mOwnerUuid"), owner);
            assertEquals(20, migrated.getInteger("mID"));
            assertEquals(3, migrated.getByte("mFacing"));
            assertEquals(4, migrated.getByte("textureIndex"));
            assertEquals(512000, migrated.getLong("mStoredEnergy"));
            assertEquals(MachineStateMigration.configuredAmperes(targetProfile), migrated.hasKey("amperes"));
            MachineStateMigration.verify(migrated, (NBTTagCompound) migrated.copy(), targetProfile);
        }
    }

    @Test
    public void switchingModeInvalidatesOldConfirmationAndUsesSwitchMessages() {
        setup();
        DetectionResult detection = new EnergyConnectionIndex(ratings).detect("wired");
        UpgradeMaterials materials = UpgradeMaterials.preview(options(detection), 1, true, () -> null);
        BlockPos position = new BlockPos(0, 64, 0);
        UpgradePreview voltage = new UpgradePreview(
            position,
            false,
            1,
            UpgradeDirection.UPGRADE,
            EnergyUpgradeAxis.VOLTAGE,
            detection,
            items.get("wired"),
            materials,
            Collections.singletonList(position),
            UpgradeFailure.READY);
        UpgradePreview connection = new UpgradePreview(
            position,
            false,
            1,
            UpgradeDirection.UPGRADE,
            EnergyUpgradeAxis.CONNECTION,
            detection,
            items.get("wired"),
            materials,
            Collections.singletonList(position),
            UpgradeFailure.READY);
        assertFalse(voltage.sameSelection(connection));
        assertEquals("factoryautomation.mode.switch", connection.operationKey());
        assertEquals("factoryautomation.switch.completed", connection.completedKey());
    }
}
