package dev.gtnh.factoryautomation.ae.pattern;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;

import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import appeng.api.config.Upgrades;
import appeng.api.implementations.items.IUpgradeModule;
import appeng.helpers.IInterfaceHost;
import appeng.parts.automation.UpgradeInventory;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

/** Real AE upgrade validation/count invalidation with a provider exposing the native nine-slot capacity rows. */
public class PatternCapacityTest {

    @BeforeClass
    public static void nativeFixtures() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restoreFixtures() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void fullInterfaceInstallsExactlyOneCardAndRetriesConsumeNothing() {
        Fixture fixture = new Fixture();
        Payment payment = new Payment(3);
        ItemStack pattern = pattern();
        AutoPatternService.Result result = install(fixture, pattern, payment);
        assertEquals(9, result.slot);
        assertEquals(1, result.capacityCards);
        assertEquals(1, fixture.upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        assertEquals(2, payment.cards);
        assertEquals(1, payment.blanks);
        result = install(fixture, pattern, payment);
        assertTrue(result.existing);
        assertEquals(0, result.capacityCards);
        assertEquals(2, payment.cards);
        assertEquals(1, payment.blanks);
    }

    @Test
    public void existingFreeSlotInAnotherInterfaceWinsBeforeAnyExpansion() {
        Fixture full = new Fixture(), empty = new Fixture();
        empty.patterns.setInventorySlotContents(4, null);
        Payment payment = new Payment(3);
        AutoPatternService.Result result = AutoPatternService
            .installPrepared(Arrays.asList(full.target(), empty.target()), pattern(), payment);
        assertEquals(4, result.slot);
        assertEquals(0, result.capacityCards);
        assertEquals(3, payment.cards);
        assertNull(full.upgrades.getStackInSlot(0));
    }

    @Test
    public void missingCardsReportsShortageAndRefundsBlankWithoutChangingInterface() {
        Fixture fixture = new Fixture();
        Payment payment = new Payment(0);
        failure("pattern_capacity_card_missing", () -> install(fixture, pattern(), payment));
        assertEquals(2, payment.blanks);
        assertEquals(0, payment.cards);
        assertNull(fixture.upgrades.getStackInSlot(0));
        assertNull(fixture.patterns.getStackInSlot(9));
    }

    @Test
    public void occupiedHiddenRowsRequireMinimumCardsAndPartialExtractionIsRefunded() {
        Fixture fixture = new Fixture();
        fixture.fill(9, 18);
        Payment payment = new Payment(1);
        failure("pattern_capacity_card_missing", () -> install(fixture, pattern(), payment));
        assertEquals(2, payment.blanks);
        assertEquals(1, payment.cards);
        assertEquals(0, fixture.upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        payment.cards = 2;
        AutoPatternService.Result result = install(fixture, pattern(), payment);
        assertEquals(18, result.slot);
        assertEquals(2, result.capacityCards);
        assertEquals(0, payment.cards);
        assertNotNull(fixture.patterns.getStackInSlot(9));
    }

    @Test
    public void selectsTargetRequiringFewerCardsBeforeConsumingThem() {
        Fixture two = new Fixture(), one = new Fixture();
        two.fill(9, 18);
        Payment payment = new Payment(1);
        AutoPatternService.Result result = AutoPatternService
            .installPrepared(Arrays.asList(two.target(), one.target()), pattern(), payment);
        assertSame(one.tile, result.destination);
        assertEquals(1, result.capacityCards);
        assertNull(two.upgrades.getStackInSlot(0));
    }

    @Test
    public void fullUpgradeSlotsPreserveOtherCardsAndReportInterfaceFull() {
        Fixture fixture = new Fixture();
        for (int i = 0; i < 4; i++) fixture.upgrades.setInventorySlotContents(i, ToolBagTestItems.ordinary(1));
        Payment payment = new Payment(3);
        failure("pattern_interfaces_full", () -> install(fixture, pattern(), payment));
        assertEquals(3, payment.cards);
        assertEquals(2, payment.blanks);
        for (int i = 0; i < 4; i++) assertNotNull(fixture.upgrades.getStackInSlot(i));
    }

    @Test
    public void nativeCapacityLimitCannotBeBypassed() {
        Fixture fixture = new Fixture();
        Payment payment = new Payment(4);
        for (int i = 0; i < 3; i++) fixture.upgrades.setInventorySlotContents(i, payment.card.copy());
        fixture.fill(9, 36);
        failure("pattern_interfaces_full", () -> install(fixture, pattern(), payment));
        assertEquals(3, fixture.upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        assertEquals(4, payment.cards);
        assertEquals(2, payment.blanks);
    }

    @Test
    public void failedPatternWriteRollsBackCapacityAndRefundsBothItems() {
        Fixture fixture = new Fixture();
        fixture.rejectPattern = true;
        Payment payment = new Payment(3);
        failure("interface_write_failed", () -> install(fixture, pattern(), payment));
        assertEquals(3, payment.cards);
        assertEquals(2, payment.blanks);
        assertEquals(0, fixture.upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        assertNull(fixture.patterns.getStackInSlot(9));
    }

    @Test
    public void rejectedCardWriteRefundsBothItems() {
        Fixture fixture = new Fixture();
        fixture.rejectCard = true;
        Payment payment = new Payment(2);
        failure("pattern_capacity_install_failed", () -> install(fixture, pattern(), payment));
        assertEquals(2, payment.cards);
        assertEquals(2, payment.blanks);
        assertNull(fixture.upgrades.getStackInSlot(0));
    }

    @Test
    public void exceptionAfterPartiallyInstallingCardsRollsBackAllPaidItems() {
        Fixture fixture = new Fixture();
        fixture.fill(9, 18);
        fixture.throwAfterSecondCard = true;
        Payment payment = new Payment(2);
        try {
            install(fixture, pattern(), payment);
            fail();
        } catch (IllegalStateException expected) {
            assertEquals("native upgrade listener", expected.getMessage());
        }
        assertEquals(2, payment.cards);
        assertEquals(2, payment.blanks);
        assertEquals(0, fixture.upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        assertNull(fixture.patterns.getStackInSlot(18));
    }

    @Test
    public void refusingCardRollbackDoesNotDuplicateRetainedCardOrPreventBlankRefund() {
        Fixture fixture = new Fixture();
        fixture.rejectPattern = true;
        fixture.rejectCardRemoval = true;
        Payment payment = new Payment(2);
        failure("interface_write_failed", () -> install(fixture, pattern(), payment));
        assertEquals(1, payment.cards);
        assertEquals(2, payment.blanks);
        assertEquals(1, fixture.upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
        assertNull(fixture.patterns.getStackInSlot(9));
    }

    @Test
    public void changedUpgradeSlotIsNotOverwrittenOrRefundedAsOurOwnCard() {
        Fixture fixture = new Fixture();
        ItemStack other = ToolBagTestItems.ordinary(1);
        Payment payment = new Payment(2) {

            @Override
            public ItemStack takeCapacityCards(int amount) {
                fixture.upgrades.setInventorySlotContents(0, other);
                return super.takeCapacityCards(amount);
            }
        };
        failure("slot_changed", () -> install(fixture, pattern(), payment));
        assertSame(other, fixture.upgrades.getStackInSlot(0));
        assertEquals(2, payment.cards);
        assertEquals(2, payment.blanks);
    }

    @Test
    public void missingBlankDoesNotConsumeOrInstallAnyCapacityCard() {
        Fixture fixture = new Fixture();
        Payment payment = new Payment(2);
        payment.blanks = 0;
        failure("invalid_or_missing_pattern", () -> install(fixture, pattern(), payment));
        assertEquals(2, payment.cards);
        assertNull(fixture.upgrades.getStackInSlot(0));
    }

    private static AutoPatternService.Result install(Fixture fixture, ItemStack pattern, Payment payment) {
        return AutoPatternService.installPrepared(Collections.singletonList(fixture.target()), pattern, payment);
    }

    private static final class Fixture {

        final TileEntity tile = new TileEntity();
        boolean rejectPattern, rejectCard, rejectCardRemoval, throwAfterSecondCard;
        final InventoryBasic patterns = new InventoryBasic("patterns", false, 36) {

            @Override
            public void setInventorySlotContents(int slot, ItemStack item) {
                if (!rejectPattern || slot < 9 || item == null) super.setInventorySlotContents(slot, item);
            }
        };
        final UpgradeInventory upgrades = new UpgradeInventory(null, 4) {

            @Override
            public int getMaxInstalled(Upgrades type) {
                return type == Upgrades.PATTERN_CAPACITY ? 3 : 0;
            }

            @Override
            public void setInventorySlotContents(int slot, ItemStack item) {
                if (item == null && rejectCardRemoval) throw new IllegalStateException("native removal listener");
                if (!rejectCard || item == null) super.setInventorySlotContents(slot, item);
                if (item != null && slot == 1 && throwAfterSecondCard)
                    throw new IllegalStateException("native upgrade listener");
            }
        };

        Fixture() {
            fill(0, 9);
        }

        void fill(int first, int end) {
            for (int i = first; i < end; i++) patterns.setInventorySlotContents(i, ToolBagTestItems.ordinary(1));
        }

        PatternTargets.Target target() {
            IInterfaceHost provider = (IInterfaceHost) Proxy.newProxyInstance(
                IInterfaceHost.class.getClassLoader(),
                new Class<?>[] { IInterfaceHost.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "getPatterns" -> patterns;
                case "rowSize" -> 9;
                case "numSlots" -> 9 * (1 + upgrades.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY));
                case "getInstalledUpgrades" -> upgrades.getInstalledUpgrades((Upgrades) args[0]);
                case "getInventoryByName" -> "upgrades".equals(args[0]) ? upgrades : null;
                case "getTileEntity" -> tile;
                default -> throw new AssertionError(method.getName());
                });
            return new PatternTargets.Target(provider, tile, 120);
        }
    }

    private static class Payment implements AutoPatternService.Payment {

        final ItemStack card = new ItemStack(ToolBagTestItems.register(new CapacityCard()));
        int cards, blanks = 2;

        Payment(int cards) {
            this.cards = cards;
        }

        public boolean takeBlank() {
            if (blanks <= 0) return false;
            blanks--;
            return true;
        }

        public void returnBlank() {
            blanks++;
        }

        public ItemStack capacityCard() {
            return card;
        }

        public ItemStack takeCapacityCards(int amount) {
            if (cards == 0) return null;
            ItemStack result = card.copy();
            result.stackSize = Math.min(cards, amount);
            cards -= result.stackSize;
            return result;
        }

        public void returnCapacityCards(ItemStack returned) {
            if (returned != null) cards += returned.stackSize;
        }
    }

    private static final class CapacityCard extends Item implements IUpgradeModule {

        public Upgrades getType(ItemStack item) {
            return Upgrades.PATTERN_CAPACITY;
        }
    }

    private static ItemStack pattern() {
        ItemStack result = ToolBagTestItems.ordinary(1);
        result.setTagCompound(new NBTTagCompound());
        result.getTagCompound()
            .setString("recipe", "capacity-test");
        return result;
    }

    private static void failure(String expected, Runnable action) {
        try {
            action.run();
            fail();
        } catch (PatternRecipe.Failure failure) {
            assertEquals(expected, failure.code);
        }
    }
}
