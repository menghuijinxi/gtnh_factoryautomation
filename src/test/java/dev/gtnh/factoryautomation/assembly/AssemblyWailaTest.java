package dev.gtnh.factoryautomation.assembly;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

public class AssemblyWailaTest {

    private static Item part;

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
        part = ToolBagTestItems.register(new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "Test part";
            }
        });
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    private static AssemblyLedger.Ticket ticket(UUID master, UUID source, UUID network) {
        return new AssemblyLedger.Ticket(
            master,
            UUID.randomUUID(),
            source,
            UUID.randomUUID(),
            network,
            123,
            1,
            new ItemStack[] { new ItemStack(part, 2), new ItemStack(part, 3) },
            new FluidStack[] { new FluidStack(FluidRegistry.WATER, 100) });
    }

    @Test
    public void summarySeparatesCachedReservedAndRunningRemaindersWithoutTakingMaterial() {
        UUID master = UUID.randomUUID(), source = UUID.randomUUID(), network = UUID.randomUUID();
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket running = ticket(master, source, network);
        assertTrue(running.consume(0));
        ledger.add(running);
        ledger.add(ticket(master, source, network));
        ledger.add(ticket(master, UUID.randomUUID(), network));
        AssemblyStacks cache = new AssemblyStacks();
        cache.add(new ItemStack(part, 70));
        NBTTagCompound before = ledger.save();
        NBTTagCompound view = AssemblyWaila
            .describe(ledger, null, source, cache, Collections.singleton(network), true, 1);
        assertEquals(1, view.getInteger("waiting"));
        assertEquals(1, view.getInteger("started"));
        assertEquals(
            70,
            view.getTagList("cached", 10)
                .getCompoundTagAt(0)
                .getLong("amount"));
        assertEquals(
            5,
            view.getTagList("reserved", 10)
                .getCompoundTagAt(0)
                .getLong("amount"));
        assertEquals(
            2,
            view.getTagList("reserved", 10)
                .tagCount());
        assertEquals(
            3,
            view.getTagList("processing", 10)
                .getCompoundTagAt(0)
                .getLong("amount"));
        assertEquals(
            1,
            view.getTagList("processing", 10)
                .tagCount()); // Launch fluid is already consumed.
        assertEquals(before, ledger.save());
        assertEquals(70, cache.items.get(0).stackSize);
        NBTTagCompound all = AssemblyWaila
            .describe(ledger, master, null, cache, Collections.singleton(network), true, 2);
        assertEquals(2, all.getInteger("waiting"));
    }

    @Test
    public void displayKeepsNbtDistinctAndUsesLongCountsAboveOneStackLimit() {
        AssemblyStacks cache = new AssemblyStacks();
        cache.add(new ItemStack(part, Integer.MAX_VALUE));
        cache.add(new ItemStack(part, Integer.MAX_VALUE));
        ItemStack tagged = new ItemStack(part, 19);
        tagged.stackTagCompound = new NBTTagCompound();
        tagged.stackTagCompound.setString("grade", "different");
        cache.add(tagged);
        cache.add(new FluidStack(FluidRegistry.WATER, 1000));
        NBTTagList rows = AssemblyWaila.rows(cache);
        assertEquals(3, rows.tagCount());
        assertEquals(
            4294967294L,
            rows.getCompoundTagAt(0)
                .getLong("amount"));
        assertEquals(
            19,
            rows.getCompoundTagAt(1)
                .getLong("amount"));
        assertEquals(
            "different",
            rows.getCompoundTagAt(1)
                .getCompoundTag("item")
                .getCompoundTag("tag")
                .getString("grade"));
        assertEquals(
            1000,
            rows.getCompoundTagAt(2)
                .getLong("amount"));
        assertEquals(Integer.MAX_VALUE, cache.items.get(0).stackSize);
    }

    @Test
    public void clientRendersMaterialsFromServerPacketWithoutServerLedgerAccess() {
        AssemblyStacks cache = new AssemblyStacks();
        cache.add(new ItemStack(part, 70000));
        cache.add(new FluidStack(FluidRegistry.WATER, 16000));
        NBTTagCompound packet = new NBTTagCompound();
        packet.setTag(
            AssemblyWaila.TAG,
            AssemblyWaila
                .describe(new AssemblyLedger(), UUID.randomUUID(), null, cache, Collections.emptySet(), true, 1));
        List<String> lines = new ArrayList<>();
        AssemblyWaila.append(lines, packet, false);
        assertTrue(
            lines.stream()
                .anyMatch(line -> line.contains("Test part") && line.contains("70,000")));
        assertTrue(
            lines.stream()
                .anyMatch(line -> line.contains("16,000 mB")));
    }

    @Test
    public void queuedReturnsAreShownForTheirSupplyNetworkOnly() {
        UUID network = UUID.randomUUID();
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyStacks cache = new AssemblyStacks();
        cache.add(new ItemStack(part, 90));
        ledger.refund(network, cache);
        ledger.refund(UUID.randomUUID(), cache);
        NBTTagCompound view = AssemblyWaila
            .describe(ledger, UUID.randomUUID(), null, new AssemblyStacks(), Collections.singleton(network), false, 1);
        assertEquals(
            90,
            view.getTagList("refund", 10)
                .getCompoundTagAt(0)
                .getLong("amount"));
    }

    @Test
    public void destroyedSourceRefundsItsRunningAndWaitingRemaindersOnceAcrossSaveReload() {
        UUID master = UUID.randomUUID(), source = UUID.randomUUID(), network = UUID.randomUUID();
        AssemblyLedger ledger = new AssemblyLedger();
        AssemblyLedger.Ticket running = ticket(master, source, network);
        assertTrue(running.consume(0));
        ledger.add(running);
        ledger.add(ticket(master, source, network));
        AssemblyLedger.Ticket other = ticket(master, UUID.randomUUID(), network);
        ledger.add(other);
        ledger.abortSource(source);
        ledger = AssemblyLedger.load(ledger.save());
        ledger.abortSource(source);
        assertEquals(
            1,
            ledger.tickets()
                .size());
        assertNotNull(ledger.get(other.id));
        assertEquals(
            8,
            ledger.refunds()
                .get(network).items.get(0).stackSize);
        assertEquals(
            100,
            ledger.refunds()
                .get(network).fluids.get(0).amount);
    }
}
