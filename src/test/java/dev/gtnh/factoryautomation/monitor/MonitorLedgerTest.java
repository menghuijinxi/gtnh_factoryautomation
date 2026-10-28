package dev.gtnh.factoryautomation.monitor;

import static org.junit.Assert.*;

import java.math.BigInteger;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class MonitorLedgerTest {

    private static MonitorResource resource(String name, int damage, String value) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("registry", name);
        tag.setInteger("damage", damage);
        if (value != null) {
            NBTTagCompound nbt = new NBTTagCompound();
            nbt.setString("model", value);
            tag.setTag("nbt", nbt);
        }
        return MonitorResource.load(tag);
    }

    @Test
    public void productionConsumptionTransfersAndScopeHistoryRemainIndependent() {
        ProductionLedger ledger = new ProductionLedger();
        MonitorResource iron = resource("test:iron", 0, null);
        ledger.record("p:save:alice", iron, false, 900);
        ledger.record("t:save:team", iron, true, 1200);
        assertEquals(
            BigInteger.valueOf(900),
            ledger.scope("p:save:alice")
                .get(0).total.consumed);
        assertEquals(
            BigInteger.ZERO,
            ledger.scope("p:save:alice")
                .get(0).total.produced);
        assertEquals(
            BigInteger.valueOf(1200),
            ledger.scope("t:save:team")
                .get(0).total.produced);
        assertTrue(
            ledger.scope("t:save:other")
                .isEmpty());
        assertTrue(
            ledger.scope("p:save:bob")
                .isEmpty());
    }

    @Test
    public void minuteQueriesUseExactClosedMinutesAndExposePartialHistory() {
        ProductionLedger ledger = new ProductionLedger();
        MonitorResource iron = resource("test:iron", 0, null);
        ledger.elapsedMillis = 59_999;
        ledger.record("a", iron, true, 7);
        ProductionLedger.Series series = ledger.scope("a")
            .get(0);
        assertEquals(BigInteger.ZERO, ledger.query(series, 1).produced);
        ledger.elapsedMillis = 60_000;
        ledger.record("a", iron, true, 11);
        assertEquals(BigInteger.valueOf(7), ledger.query(series, 1).produced);
        ledger.elapsedMillis = 120_000;
        assertEquals(BigInteger.valueOf(11), ledger.query(series, 1).produced);
        assertEquals(BigInteger.valueOf(18), ledger.query(series, 10).produced);
        assertEquals(BigInteger.valueOf(18), ledger.query(series, 0).produced);
    }

    @Test
    public void longOverflowPromotesWithoutWrappingAndRoundTripsExactly() {
        ProductionLedger ledger = new ProductionLedger();
        MonitorResource iron = resource("test:iron", 0, "first");
        ledger.record("a", iron, true, Long.MAX_VALUE);
        ledger.record("a", iron, true, Long.MAX_VALUE);
        ledger.record("a", iron, false, 5);
        ledger.elapsedMillis = 70_000;
        ProductionLedger restored = ProductionLedger.load(ledger.save());
        assertEquals(
            BigInteger.valueOf(Long.MAX_VALUE)
                .multiply(BigInteger.valueOf(2)),
            restored.scope("a")
                .get(0).total.produced);
        assertEquals(
            BigInteger.valueOf(5),
            restored.query(
                restored.scope("a")
                    .get(0),
                1).consumed);
        assertEquals(70_000, restored.elapsedMillis);
        assertEquals(iron, restored.resources.get(0));
    }

    @Test
    public void identitiesSeparateMetadataNbtAndFluidAndDoNotAliasMutableTags() {
        ProductionLedger ledger = new ProductionLedger();
        assertEquals(0, ledger.resource(resource("test:item", 0, "a")));
        assertEquals(0, ledger.resource(resource("test:item", 0, "a")));
        assertEquals(1, ledger.resource(resource("test:item", 1, "a")));
        assertEquals(2, ledger.resource(resource("test:item", 0, "b")));
        NBTTagCompound fluid = resource("test:item", 0, "a").save();
        fluid.setBoolean("fluid", true);
        assertEquals(3, ledger.resource(MonitorResource.load(fluid)));
        NBTTagCompound saved = ledger.resources.get(0)
            .save();
        saved.getCompoundTag("nbt")
            .setString("model", "changed");
        assertEquals(resource("test:item", 0, "a"), ledger.resources.get(0));
    }

    @Test
    public void retentionDropsResolutionWithoutLosingCumulativeIntegers() {
        ProductionLedger ledger = new ProductionLedger();
        MonitorResource resource = resource("test:item", 0, null);
        ledger.record("a", resource, true, 7);
        ledger.elapsedMillis = (ProductionLedger.RETAIN_MINUTES + 2L) * 60_000;
        ledger.record("a", resource, true, 11);
        assertFalse(
            ledger.scope("a")
                .get(0).minutes.containsKey(0L));
        assertEquals(
            BigInteger.valueOf(18),
            ProductionLedger.load(ledger.save())
                .scope("a")
                .get(0).total.produced);
    }

    @Test
    public void unknownOwnershipAndNonpositiveDeltasDoNotCreatePublicAccounts() {
        ProductionLedger ledger = new ProductionLedger();
        MonitorResource resource = resource("test:item", 0, null);
        ledger.record(null, resource, true, 1);
        ledger.record("", resource, true, 1);
        ledger.record("a", resource, true, 0);
        ledger.record("a", resource, false, -1);
        assertTrue(ledger.resources.isEmpty());
        assertTrue(
            ledger.scope("")
                .isEmpty());
    }
}
