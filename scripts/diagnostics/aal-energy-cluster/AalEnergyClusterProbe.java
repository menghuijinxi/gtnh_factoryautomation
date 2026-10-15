import appeng.api.config.Actionable;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.*;
import appeng.api.storage.data.*;
import appeng.me.cache.GridStorageCache;
import appeng.me.helpers.AENetworkProxy;
import appeng.util.item.AEItemStack;

import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;

import ggfab.mte.MTEAdvAssLine;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.*;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

import net.minecraft.item.*;
import net.minecraftforge.fluids.*;

import reobf.proghatches.gt.metatileentity.meinput.DecoyInputBusME;

import java.lang.reflect.*;
import java.util.*;

/**
 * Diagnostic fixture: executes pinned native AAL slices and PH extraction against memory storage.
 * Does not start Minecraft, apply mixins, load a save, or test the complete distributor/AE network.
 */
public class AalEnergyClusterProbe {
    static final java.io.PrintStream report = System.out;
    static Object unsafe;
    static Class<?> uc;
    static Item[] kinds = new Item[7];
    static int[] kindBySlot = {0, 1, 1, 1, 1, 2, 3, 4, 4, 5, 6};
    static int[] amounts = {32, 1, 1, 1, 1, 8, 2, 64, 64, 16, 32};
    static String[] names = {
        "Americium plate",
        "UV circuit",
        "Energy module",
        "ZPM field generator",
        "HPIC wafer",
        "SMD diode",
        "Naquadah alloy cable"
    };
    static Method hasAll, sliceStart;
    static Field slicesField, progressField;
    static boolean quiet, clusterAssertions = true;
    static long scheduleSeed = -1;

    public static void main(String[] args) throws Exception {
        initialize();
        runClusterChecks();
        AeWebPlanTest.restoreVanilla();
    }

    static void initialize() throws Exception {
        Thread.currentThread().setName("Server thread");
        uc = Class.forName("sun.misc.Unsafe");
        Field uf = uc.getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        unsafe = uf.get(null);
        AeWebPlanTest.initializeVanilla();
        for (Field f : gregtech.api.GregTechAPI.class.getDeclaredFields())
            if (net.minecraft.block.Block.class.isAssignableFrom(f.getType())
                    && Modifier.isStatic(f.getModifiers())
                    && f.get(null) == null) f.set(null, net.minecraft.init.Blocks.fire);
        field(com.gtnewhorizon.structurelib.StructureLib.class, "blockHint")
                .set(null, net.minecraft.init.Blocks.fire);
        for (int i = 0; i < kinds.length; i++) kinds[i] = ToolBagTestItems.register(new Item());
        hasAll =
                MTEAdvAssLine.class.getDeclaredMethod(
                        "hasAllItems", GTRecipe.RecipeAssemblyLine.class, int.class);
        hasAll.setAccessible(true);
        slicesField = field(MTEAdvAssLine.class, "slices");
        Class<?> sc = Class.forName("ggfab.mte.MTEAdvAssLine$Slice");
        progressField = field(sc, "progress");
        sliceStart = sc.getDeclaredMethod("start");
        sliceStart.setAccessible(true);
    }

    static void runClusterChecks() throws Exception {
        verifyNativeRefreshEntry();
        for (int count : new int[] {1, 2, 16, 32})
            for (int orders : new int[] {1, 4, 64}) run(count, orders, false, 0);
        run(32, 64, true, 0);
        for (int delay : new int[] {1, 10, 20, 100, 2000}) run(32, 64, false, delay);
        for (int count : new int[] {1, 2, 16}) run(count, 64, false, 100);
        for (int duration : new int[] {1, 10, 20, 181}) run(32, 64, false, 100, duration);
        long voltage = gregtech.api.enums.GTValues.V[9];
        OverclockCalculator oc =
                new OverclockCalculator()
                        .setRecipeEUt(200000)
                        .setDurationUnderOneTickSupplier(() -> 2000.0 / 11)
                        .setParallel(1)
                        .setEUt(voltage * 64 / 11)
                        .setLaserOC(true)
                        .setMaxRegularOverclocks(
                                GTUtility.getTier(voltage) - GTUtility.getTier(200000));
        oc.setCurrentParallel(1).calculate();
        report.println(
                "UHV64A native overclock: sliceTicks="
                        + oc.getDuration()
                        + " perSliceEUt="
                        + oc.getConsumption()
                        + " OCs="
                        + oc.getPerformedOverclocks());
        run(32, 64, false, 0, oc.getDuration(), 1);
        run(32, 64, false, 1, oc.getDuration(), 1);
        run(32, 64, false, 100, oc.getDuration(), 4);
        run(32, 64, false, 80, oc.getDuration(), 1);
        run(32, 64, false, 90, oc.getDuration(), 1);
        run(32, 64, false, 100, oc.getDuration(), 1);
        if (run(32, 64, true, 0, oc.getDuration(), 1).completed != 61)
            throw new AssertionError("reversed priorities did not reproduce");
        for (int minimum : new int[] {2, 4, 16, 64}) {
            Outcome result = run(32, 64, false, 0, oc.getDuration(), 1, minimum);
            if (minimum >= 4 && (result.completed == 64 || result.waiting == 0))
                throw new AssertionError("minimum threshold did not reproduce");
        }
        verifyUniqueInputControl(oc.getDuration());
    }

    record Outcome(int completed, int waiting) {}

    static void verifyUniqueInputControl(int sliceTicks) throws Exception {
        Item[] repeatedKinds = kinds;
        int[] repeatedSlots = kindBySlot;
        try {
            kinds = new Item[11];
            kindBySlot = new int[11];
            for (int i = 0; i < 11; i++) {
                kinds[i] = ToolBagTestItems.register(new Item());
                kindBySlot[i] = i;
            }
            report.println(
                    "Unique-item control: same amounts, each recipe position uses a distinct item");
            Outcome reversed = run(32, 64, true, 0, sliceTicks, 1);
            Outcome threshold = run(32, 64, false, 0, sliceTicks, 1, 64);
            if (reversed.completed != 64
                    || reversed.waiting != 0
                    || threshold.completed != 64
                    || threshold.waiting != 0)
                throw new AssertionError("unique-item control failed");
        } finally {
            kinds = repeatedKinds;
            kindBySlot = repeatedSlots;
        }
    }

    static void verifyNativeRefreshEntry() throws Exception {
        Pool pool = new Pool(1, false);
        NativeDecoy d = pool.decoy;
        field(MTEHatchInputBusME.class, "autoPullItemList").setBoolean(d, true);
        d.startRecipeProcessing();
        d.startRecipeProcessing();
        if (d.refreshCalls != 2 || Arrays.stream(d.items).filter(Objects::nonNull).count() != 7)
            throw new AssertionError("p25 processing entry did not refresh every time");
        field(MTEHatchInputBusME.class, "autoPullItemList").setBoolean(d, false);
        d.startRecipeProcessing();
        if (d.refreshCalls != 2) throw new AssertionError("disabled auto-pull refreshed");
        report.println(
                "p25 native processing entry: enabled refreshed 2/2 calls; disabled refreshed 0/1"
                        + " calls");
    }

    static Outcome run(int machineCount, int orders, boolean reverse, int configDelay)
            throws Exception {
        return run(machineCount, orders, reverse, configDelay, 2);
    }

    static Outcome run(
            int machineCount, int orders, boolean reverse, int configDelay, int sliceTicks)
            throws Exception {
        return run(machineCount, orders, reverse, configDelay, sliceTicks, 4);
    }

    static Outcome run(
            int machineCount,
            int orders,
            boolean reverse,
            int configDelay,
            int sliceTicks,
            int missingKind)
            throws Exception {
        return run(machineCount, orders, reverse, configDelay, sliceTicks, missingKind, 1);
    }

    static Outcome run(
            int machineCount,
            int orders,
            boolean reverse,
            int configDelay,
            int sliceTicks,
            int missingKind,
            int minimum)
            throws Exception {
        Pool pool = new Pool(orders, reverse);
        pool.decoy.minimum = minimum;
        List<Line> lines = new ArrayList<>();
        GTRecipe.RecipeAssemblyLine recipe = alloc(GTRecipe.RecipeAssemblyLine.class);
        recipe.mInputs = new ItemStack[amounts.length];
        recipe.mOreDictAlt = new ItemStack[amounts.length][];
        recipe.mFluidInputs = new FluidStack[0];
        for (int i = 0; i < amounts.length; i++)
            recipe.mInputs[i] = new ItemStack(kinds[kindBySlot[i]], amounts[i]);
        for (int i = 0; i < machineCount; i++) {
            Line l = makeLine(pool, recipe, configDelay);
            ((Bus) l.mInputBusses.get(15)).missingKind = missingKind;
            l.mMaxProgresstime = amounts.length * sliceTicks;
            lines.add(l);
        }
        int[] startTicks = new int[machineCount];
        int startWindow = 0;
        if (scheduleSeed >= 0) {
            Random random = new Random(scheduleSeed);
            Collections.shuffle(lines, random);
            startWindow = 4 * sliceTicks;
            for (int i = 0; i < startTicks.length; i++)
                startTicks[i] = random.nextInt(startWindow + 1);
        }
        for (int tick = 0;
                tick
                        < Math.max(
                                2000,
                                (orders + amounts.length) * sliceTicks + configDelay + startWindow);
                tick++) {
            pool.tick = tick;
            for (int machine = 0; machine < lines.size(); machine++) {
                if (tick < startTicks[machine]) continue;
                Line l = lines.get(machine);
                Object[] slices = (Object[]) slicesField.get(l);
                if (!l.started) {
                    l.startRecipeProcessing();
                    if ((Boolean) hasAll.invoke(l, recipe, 1))
                        l.started = (Boolean) sliceStart.invoke(slices[0]);
                    l.endRecipeProcessing();
                }
                if (l.started) l.onRunningTick(null);
            }
            if (lines.stream().mapToInt(l -> l.completed).sum() == orders) break;
            if (tick >= Math.max(configDelay, startWindow)) {
                boolean active = false;
                for (Line l : lines)
                    for (Object s : (Object[]) slicesField.get(l))
                        if (progressField.getInt(s) > 0) active = true;
                // Storage is static after the last injected visibility change. No running slice
                // means neither a pending transition nor an idle line can make further progress.
                if (!active) break;
            }
        }
        int completed = lines.stream().mapToInt(l -> l.completed).sum();
        List<String> waiting = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++)
            for (Object s : (Object[]) slicesField.get(lines.get(i)))
                if (progressField.getInt(s) == 0) {
                    waiting.add(
                            "line "
                                    + (i + 1)
                                    + " slice "
                                    + (field(s.getClass(), "id").getInt(s) + 1));
                }
        if (!quiet)
            report.println(
                    "machines="
                            + machineCount
                            + " orders="
                            + orders
                            + " reversePriority="
                            + reverse
                            + " configDelay="
                            + configDelay
                            + " missingKind="
                            + missingKind
                            + " minPull="
                            + minimum
                            + " sliceTicks="
                            + sliceTicks
                            + " completed="
                            + completed
                            + " stuck="
                            + waiting.size()
                            + " leftover="
                            + Arrays.toString(pool.stock)
                            + " first="
                            + (waiting.isEmpty() ? "none" : waiting.get(0)));
        if (!reverse
                && configDelay == 0
                && minimum == 1
                && (completed != orders
                        || !waiting.isEmpty()
                        || Arrays.stream(pool.stock).sum() != 0))
            throw new AssertionError("valid baseline did not finish");
        if (clusterAssertions
                && machineCount == 32
                && sliceTicks == 2
                && configDelay == 100
                && (waiting.isEmpty() || pool.stock[7] <= 0 || pool.stock[8] != 0))
            throw new AssertionError("delayed decoy did not reproduce wafer imbalance");
        if (!reverse && configDelay == 1 && (completed != orders || !waiting.isEmpty()))
            throw new AssertionError("one-tick refresh did not finish");
        if (clusterAssertions
                && sliceTicks == 45
                && missingKind == 1
                && configDelay == 100
                && (completed != 0
                        || waiting.isEmpty()
                        || pool.stock[4] != 0
                        || pool.stock[1] + pool.stock[2] + pool.stock[3] != 96))
            throw new AssertionError("UHV64A delayed circuit did not reproduce");
        return new Outcome(completed, waiting.size());
    }

    static Line makeLine(Pool pool, GTRecipe.RecipeAssemblyLine recipe, int configDelay)
            throws Exception {
        Line l = alloc(Line.class);
        l.pool = pool;
        l.mInputBusses = new ArrayList<>();
        l.mInputHatches = new ArrayList<>();
        for (int i = 0; i < Math.min(amounts.length, 15); i++) {
            Bus b = alloc(Bus.class);
            b.slot = i;
            b.pool = pool;
            l.mInputBusses.add(b);
        }
        for (int i = amounts.length; i < 15; i++) {
            Bus b = alloc(Bus.class);
            b.slot = -2;
            b.pool = pool;
            l.mInputBusses.add(b);
        }
        Bus decoyView = alloc(Bus.class);
        decoyView.slot = -1;
        decoyView.pool = pool;
        decoyView.configDelay = configDelay;
        l.mInputBusses.add(decoyView);
        set(l, "currentRecipe", recipe);
        set(l, "currentInputLength", amounts.length);
        set(l, "currentRecipeParallel", 1);
        set(l, "baseEUt", -1L);
        set(l, "mDataAccessHatches", new ArrayList<>());
        l.mMaxProgresstime = 22;
        l.mOutputItems = new ItemStack[] {new ItemStack(kinds[0])};
        Class<?> sc = Class.forName("ggfab.mte.MTEAdvAssLine$Slice");
        Constructor<?> c = sc.getDeclaredConstructor(MTEAdvAssLine.class, int.class);
        c.setAccessible(true);
        Object arr = Array.newInstance(sc, 16);
        for (int i = 0; i < 16; i++) Array.set(arr, i, c.newInstance(l, i));
        slicesField.set(l, arr);
        IGregTechTileEntity base =
                (IGregTechTileEntity)
                        Proxy.newProxyInstance(
                                AalEnergyClusterProbe.class.getClassLoader(),
                                new Class[] {IGregTechTileEntity.class},
                                (p, m, a) -> {
                                    if (m.getName().equals("isAllowedToWork")) return true;
                                    if (m.getReturnType() == boolean.class) return false;
                                    if (m.getReturnType() == int.class) return 0;
                                    if (m.getReturnType() == long.class) return 0L;
                                    return null;
                                });
        field(MetaTileEntity.class, "mBaseMetaTileEntity").set(l, base);
        return l;
    }

    static class Line extends MTEAdvAssLine {
        Pool pool;
        boolean inTransaction, started;
        int completed;
        Map<GTUtility.ItemId, ItemStack> snapshots;
        IdentityHashMap<ItemStack, Integer> originalSizes;
        IdentityHashMap<ItemStack, Bus> origins;

        Line() {
            super("diagnostic");
        }

        @Override
        public void startRecipeProcessing() {
            if (inTransaction) return;
            inTransaction = true;
            originalSizes = new IdentityHashMap<>();
            origins = new IdentityHashMap<>();
            for (var b : mInputBusses) {
                Bus bus = (Bus) b;
                bus.snapshot();
                for (ItemStack s : bus.items)
                    if (s != null) {
                        originalSizes.put(s, s.stackSize);
                        origins.put(s, bus);
                    }
            }
            snapshots = super.getStoredInputsFromME();
            try {
                set(this, "curBatchItemsFromME", snapshots);
                set(this, "curBatchFluidsFromME", new HashMap<Fluid, FluidStack>());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        @Override
        public void endRecipeProcessing() {
            if (!inTransaction) return;
            for (var e : snapshots.entrySet()) {
                ItemStack s = e.getValue();
                int k = Arrays.asList(kinds).indexOf(s.getItem());
                int consumed = originalSizes.get(s) - s.stackSize;
                if (consumed > 0) {
                    if (origins.get(s).slot < 0) pool.extract(k, consumed);
                    else pool.stock[origins.get(s).slot] -= consumed;
                }
            }
            inTransaction = false;
        }

        @Override
        public boolean addOutputAtomic(ItemStack s) {
            completed += s.stackSize;
            return true;
        }

        @Override
        public boolean drainEnergyInput(long eu) {
            return true;
        }
    }

    static class Bus extends MTEHatchInputBusME {
        Pool pool;
        int slot;
        int configDelay;
        int missingKind = 4;
        ItemStack[] items;

        Bus() {
            super("diagnostic", true, 1, new String[0], null);
        }

        void snapshot() {
            if (slot == -2) items = new ItemStack[0];
            else if (slot >= 0)
                items =
                        new ItemStack[] {
                            pool.stock[slot] > 0
                                    ? new ItemStack(kinds[kindBySlot[slot]], pool.stock[slot])
                                    : null
                        };
            else {
                // Invoke PH's real item enumeration and duplicate summation. Delayed visibility is
                // deliberately injected AFTER enumeration; it is not the normal p25 auto-pull path.
                pool.decoy.overridedBehoviour(pool.decoy.minimum);
                items = new ItemStack[16];
                for (int i = 0; i < items.length; i++) {
                    ItemStack s = pool.decoy.items[i];
                    if (s != null
                            && !(pool.tick < configDelay && s.getItem() == kinds[missingKind]))
                        items[i] = s.copy();
                }
            }
        }

        @Override
        public boolean isValid() {
            return true;
        }

        @Override
        public int getSizeInventory() {
            return items.length;
        }

        @Override
        public ItemStack getStackInSlot(int i) {
            return items[i];
        }

        @Override
        public ItemStack getFirstValidStack(boolean match) {
            for (ItemStack i : items) if (i != null) return i;
            return null;
        }

        @Override
        public void updateSlots() {}
    }

    static class Pool {
        int[] stock = new int[amounts.length];
        NativeDecoy decoy;
        int tick;

        Pool(int orders, boolean reverse) throws Exception {
            Set<ICellProvider> providers = new LinkedHashSet<>();
            for (int i = 0; i < amounts.length; i++) {
                final int slot = i;
                final int priority = reverse ? amounts.length - i : i + 1;
                stock[i] = orders * amounts[i];
                IMEInventoryHandler<IAEItemStack> inv =
                        (IMEInventoryHandler<IAEItemStack>)
                                Proxy.newProxyInstance(
                                        AalEnergyClusterProbe.class.getClassLoader(),
                                        new Class[] {IMEInventoryHandler.class},
                                        (p, m, a) -> {
                                            switch (m.getName()) {
                                                case "getPriority":
                                                    return priority;
                                                case "getAvailableItems":
                                                    IItemList<IAEItemStack> list =
                                                            (IItemList<IAEItemStack>) a[0];
                                                    if (stock[slot] > 0)
                                                        list.addStorage(
                                                                AEItemStack.create(
                                                                        new ItemStack(
                                                                                kinds[
                                                                                        kindBySlot[
                                                                                                slot]],
                                                                                stock[slot])));
                                                    return list;
                                                case "extractItems":
                                                    IAEItemStack request = (IAEItemStack) a[0];
                                                    if (request.getItem() != kinds[kindBySlot[slot]]
                                                            || stock[slot] == 0) return null;
                                                    long count =
                                                            Math.min(
                                                                    stock[slot],
                                                                    request.getStackSize());
                                                    if (a[1] == Actionable.MODULATE)
                                                        stock[slot] -= (int) count;
                                                    return request.copy().setStackSize(count);
                                                case "hashCode":
                                                    return slot + 100;
                                                case "equals":
                                                    return p == a[0];
                                                case "toString":
                                                    return "slot-" + (slot + 1);
                                                default:
                                                    throw new AssertionError(m.getName());
                                            }
                                        });
                ICellProvider provider =
                        (ICellProvider)
                                Proxy.newProxyInstance(
                                        AalEnergyClusterProbe.class.getClassLoader(),
                                        new Class[] {ICellProvider.class},
                                        (p, m, a) -> {
                                            switch (m.getName()) {
                                                case "getCellArray":
                                                    return Collections.singletonList(inv);
                                                case "getPriority":
                                                    return priority;
                                                case "hashCode":
                                                    return slot + 200;
                                                case "equals":
                                                    return p == a[0];
                                                default:
                                                    throw new AssertionError(m.getName());
                                            }
                                        });
                providers.add(provider);
            }
            GridStorageCache cache = alloc(GridStorageCache.class);
            field(GridStorageCache.class, "activeCellProviders").set(cache, providers);
            MemoryProxy proxy = alloc(MemoryProxy.class);
            proxy.storage = cache;
            decoy = alloc(NativeDecoy.class);
            decoy.proxy = proxy;
            decoy.items = new ItemStack[16];
            decoy.minimum = 1;
        }

        int total(int k) {
            int n = 0;
            for (int i = 0; i < amounts.length; i++) if (kindBySlot[i] == k) n += stock[i];
            return n;
        }

        void extract(int k, int count) {
            IAEItemStack result =
                    (IAEItemStack)
                            decoy.overridedExtract(
                                    null,
                                    AEItemStack.create(new ItemStack(kinds[k], count)),
                                    Actionable.MODULATE,
                                    null);
            if (result == null || result.getStackSize() != count)
                throw new AssertionError("partial extraction");
        }
    }

    static class NativeDecoy extends DecoyInputBusME {
        AENetworkProxy proxy;
        ItemStack[] items;
        int minimum, refreshCalls;

        NativeDecoy() {
            super("diagnostic", 1, new String[0], null);
        }

        @Override
        public AENetworkProxy getProxy() {
            return proxy;
        }

        public IAEStack qureyStorage(
                IMEMonitor m,
                IAEStack r,
                Actionable a,
                appeng.api.networking.security.BaseActionSource s) {
            return overridedExtract(m, r, a, s);
        }

        public void setConfigItem(MTEHatchInputBusME h, int i, ItemStack c, ItemStack s) {
            items[i] = s == null ? null : s.copy();
        }

        public void setConfigFluid(
                gregtech.common.tileentities.machines.MTEHatchInputME h,
                int i,
                FluidStack c,
                FluidStack s) {}

        public int minAutoPull() {
            return minimum;
        }

        @Override
        protected void refreshItemList() {
            refreshCalls++;
            overridedBehoviour(minAutoPull());
        }

        @Override
        protected void updateAllInformationSlots() {}

        @Override
        public boolean isAllowedToWork() {
            return true;
        }
    }

    static class MemoryProxy extends AENetworkProxy {
        IStorageGrid storage;

        MemoryProxy() {
            super(null, "diagnostic", null, false);
        }

        @Override
        public IStorageGrid getStorage() {
            return storage;
        }
    }

    static Field field(Class<?> c, String n) throws Exception {
        Field f = c.getDeclaredField(n);
        f.setAccessible(true);
        return f;
    }

    static void set(Object o, String n, Object v) throws Exception {
        field(MTEAdvAssLine.class, n).set(o, v);
    }

    static <T> T alloc(Class<T> c) throws Exception {
        return c.cast(uc.getMethod("allocateInstance", Class.class).invoke(unsafe, c));
    }
}
