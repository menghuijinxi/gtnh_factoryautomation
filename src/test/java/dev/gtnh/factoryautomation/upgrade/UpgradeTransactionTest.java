package dev.gtnh.factoryautomation.upgrade;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class UpgradeTransactionTest {

    private final BlockPos a = new BlockPos(0, 64, 0);
    private final BlockPos b = new BlockPos(1, 64, 0);
    private final BlockPos c = new BlockPos(2, 64, 0);
    private final List<BlockPos> group = Arrays.asList(a, b, c);

    @Test
    public void creativeSucceedsWithoutAccessingOrReturningMaterials() {
        Fake operations = new Fake();
        operations.stock = 0;
        assertEquals(UpgradeFailure.SUCCESS, UpgradeTransaction.execute(group, true, operations));
        assertEquals(new HashSet<>(group), operations.upgraded);
        assertEquals(0, operations.takeCalls);
        assertEquals(0, operations.refunded);
        assertEquals(0, operations.recycled);
    }

    @Test
    public void survivalConsumesOneTargetAndReturnsOneOldPartPerBlock() {
        Fake operations = new Fake();
        assertEquals(UpgradeFailure.SUCCESS, UpgradeTransaction.execute(group, false, operations));
        assertEquals(0, operations.stock);
        assertEquals(3, operations.recycled);
        assertEquals(0, operations.refunded);
        assertEquals(
            Arrays.asList(
                "validate",
                "validate",
                "validate",
                "take",
                "replace",
                "replace",
                "replace",
                "approve",
                "recycle"),
            operations.events);
    }

    @Test
    public void latePreflightRejectionDoesNotConsumeOrReplaceAnything() {
        Fake operations = new Fake();
        operations.invalid = c;
        assertEquals(UpgradeFailure.INVENTORY, UpgradeTransaction.execute(group, false, operations));
        assertEquals(3, operations.stock);
        assertEquals(0, operations.takeCalls);
        assertTrue(operations.upgraded.isEmpty());
    }

    @Test
    public void partialExtractionIsRefundedWithoutChangingWorld() {
        Fake operations = new Fake();
        operations.stock = 2;
        assertEquals(UpgradeFailure.MATERIALS, UpgradeTransaction.execute(group, false, operations));
        assertEquals(2, operations.stock);
        assertEquals(2, operations.refunded);
        assertTrue(operations.upgraded.isEmpty());
        assertEquals(0, operations.recycled);
    }

    @Test
    public void failureAfterMutatingSecondBlockRestoresBothAttemptedPositions() {
        Fake operations = new Fake();
        operations.failAt = b;
        assertEquals(UpgradeFailure.PLACEMENT, UpgradeTransaction.execute(group, false, operations));
        assertTrue(operations.upgraded.isEmpty());
        assertEquals(Arrays.asList(b, a), operations.restored);
        assertEquals(3, operations.stock);
        assertEquals(0, operations.recycled);
    }

    @Test
    public void claimPlacementCancellationRestoresWholeGroupAndRefunds() {
        Fake operations = new Fake();
        operations.cancelPlacement = true;
        assertEquals(UpgradeFailure.PERMISSION, UpgradeTransaction.execute(group, false, operations));
        assertTrue(operations.upgraded.isEmpty());
        assertEquals(Arrays.asList(c, b, a), operations.restored);
        assertEquals(3, operations.stock);
    }

    @Test
    public void creativeFailureRestoresWorldWithoutMaterialProvider() {
        Fake operations = new Fake();
        operations.failAt = a;
        assertEquals(UpgradeFailure.PLACEMENT, UpgradeTransaction.execute(group, true, operations));
        assertTrue(operations.upgraded.isEmpty());
        assertEquals(0, operations.takeCalls);
        assertEquals(0, operations.refunded);
    }

    @Test
    public void failedRollbackRetainsPaymentForUnrestoredBlock() {
        Fake operations = new Fake();
        operations.failAt = b;
        operations.unrestorable = b;
        assertEquals(UpgradeFailure.ROLLBACK_FAILED, UpgradeTransaction.execute(group, false, operations));
        assertEquals(new HashSet<>(Arrays.asList(b)), operations.upgraded);
        assertEquals(2, operations.stock);
        assertEquals(2, operations.refunded);
        assertEquals(0, operations.recycled);
    }

    @Test
    public void sourceErrorStopsBeforeAnyWorldChange() {
        Fake operations = new Fake();
        operations.sourceError = true;
        assertEquals(UpgradeFailure.MATERIAL_ERROR, UpgradeTransaction.execute(group, false, operations));
        assertTrue(operations.upgraded.isEmpty());
        assertEquals(0, operations.refunded);
    }

    @Test
    public void emptyPlanCannotConsumeOrSucceed() {
        Fake operations = new Fake();
        assertEquals(UpgradeFailure.CHANGED, UpgradeTransaction.execute(new ArrayList<>(), false, operations));
        assertTrue(operations.events.isEmpty());
    }

    @Test
    public void unexpectedEventExceptionAlsoRestoresAndRefunds() {
        Fake operations = new Fake();
        operations.eventError = true;
        assertEquals(UpgradeFailure.PLACEMENT, UpgradeTransaction.execute(group, false, operations));
        assertTrue(operations.upgraded.isEmpty());
        assertEquals(Arrays.asList(c, b, a), operations.restored);
        assertEquals(3, operations.stock);
    }

    @Test
    public void restoreExceptionDoesNotPreventRestoringOtherPositions() {
        Fake operations = new Fake();
        operations.failAt = b;
        operations.restoreError = b;
        assertEquals(UpgradeFailure.ROLLBACK_FAILED, UpgradeTransaction.execute(group, false, operations));
        assertEquals(Arrays.asList(b, a), operations.restored);
        assertEquals(new HashSet<>(Arrays.asList(b)), operations.upgraded);
        assertEquals(2, operations.stock);
    }

    private static final class Fake implements UpgradeTransaction.Operations {

        int stock = 3;
        int takeCalls;
        int refunded;
        int recycled;
        BlockPos invalid;
        BlockPos failAt;
        BlockPos unrestorable;
        boolean cancelPlacement;
        boolean sourceError;
        boolean eventError;
        BlockPos restoreError;
        final Set<BlockPos> upgraded = new HashSet<>();
        final List<BlockPos> restored = new ArrayList<>();
        final List<String> events = new ArrayList<>();

        @Override
        public void validate(BlockPos p) throws UpgradeException {
            events.add("validate");
            if (p.equals(invalid)) throw new UpgradeException(UpgradeFailure.INVENTORY);
        }

        @Override
        public int take(int requested) throws UpgradeException {
            events.add("take");
            takeCalls++;
            if (sourceError) throw new UpgradeException(UpgradeFailure.MATERIAL_ERROR);
            int extracted = Math.min(requested, stock);
            stock -= extracted;
            return extracted;
        }

        @Override
        public void refund(int count) {
            stock += count;
            refunded += count;
        }

        @Override
        public void replace(BlockPos p) throws UpgradeException {
            events.add("replace");
            upgraded.add(p);
            if (p.equals(failAt)) throw new UpgradeException(UpgradeFailure.PLACEMENT);
        }

        @Override
        public boolean restore(BlockPos p) {
            restored.add(p);
            if (p.equals(restoreError)) throw new IllegalStateException("simulated restore error");
            if (p.equals(unrestorable)) return false;
            upgraded.remove(p);
            return true;
        }

        @Override
        public void approvePlacement(List<BlockPos> positions) throws UpgradeException {
            events.add("approve");
            if (eventError) throw new IllegalStateException("simulated event handler error");
            if (cancelPlacement) throw new UpgradeException(UpgradeFailure.PERMISSION);
        }

        @Override
        public void recycle(int count) {
            events.add("recycle");
            recycled += count;
        }
    }
}
