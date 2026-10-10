package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class ChannelBudgetTest {

    @Test
    public void bulkCapacityReservationDeduplicatesBottlenecksAndRejectsOverspendingAtomically() {
        ChannelBudget budget = new ChannelBudget();
        Object trunk = new Object();
        List<ChannelBudget.Limit> path = Arrays
            .asList(new ChannelBudget.Limit(trunk, 32), new ChannelBudget.Limit(trunk, 32));
        assertFalse(budget.reserve(path, 33));
        assertEquals(32, budget.available(path));
        assertTrue(budget.reserve(path, 20));
        assertEquals(12, budget.available(path));
        assertFalse(budget.reserve(path, 13));
        assertTrue(budget.reserve(path, 12));
        assertEquals(0, budget.available(path));
    }

    @Test
    public void multipleAccessPointsCannotSpendTheSameLastChannelOnTheirSharedTrunk() {
        ChannelBudget budget = new ChannelBudget();
        Object trunk = new Object();
        List<ChannelBudget.Limit> first = Arrays
            .asList(new ChannelBudget.Limit(new Object(), 32), new ChannelBudget.Limit(trunk, 1));
        List<ChannelBudget.Limit> second = Arrays
            .asList(new ChannelBudget.Limit(new Object(), 32), new ChannelBudget.Limit(trunk, 1));
        assertEquals(1, budget.available(first));
        assertTrue(budget.reserve(first));
        assertEquals(0, budget.available(second));
        assertFalse(budget.reserve(second));
    }

    @Test
    public void independentPathsCanUseBothSetsOfThirtyTwoChannels() {
        ChannelBudget budget = new ChannelBudget();
        List<ChannelBudget.Limit> first = Collections.singletonList(new ChannelBudget.Limit(new Object(), 32));
        List<ChannelBudget.Limit> second = Collections.singletonList(new ChannelBudget.Limit(new Object(), 32));
        for (int i = 0; i < 32; i++) {
            assertTrue(budget.reserve(first));
            assertTrue(budget.reserve(second));
        }
        assertFalse(budget.reserve(first));
        assertFalse(budget.reserve(second));
    }

    @Test
    public void failedReservationDoesNotConsumeAnotherPathsCapacity() {
        ChannelBudget budget = new ChannelBudget();
        Object shared = new Object();
        List<ChannelBudget.Limit> blocked = Arrays
            .asList(new ChannelBudget.Limit(shared, 5), new ChannelBudget.Limit(new Object(), 0));
        List<ChannelBudget.Limit> usable = Collections.singletonList(new ChannelBudget.Limit(shared, 5));
        assertFalse(budget.reserve(blocked));
        assertEquals(5, budget.available(usable));
    }

    @Test
    public void repeatedBottleneckIsReservedOnceAndOverfullRoutesCannotBeUsed() {
        ChannelBudget budget = new ChannelBudget();
        Object trunk = new Object();
        List<ChannelBudget.Limit> repeated = Arrays
            .asList(new ChannelBudget.Limit(trunk, 2), new ChannelBudget.Limit(trunk, 2));
        assertTrue(budget.reserve(repeated));
        assertEquals(1, budget.available(repeated));
        assertEquals(0, budget.available(Collections.singletonList(new ChannelBudget.Limit(new Object(), -3))));
    }
}
