package dev.gtnh.assemblyprobe;

import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLConstructionEvent;

/** Disposable integration smoke test, compiled only into the temporary probe JAR. Opens no world. */
@Mod(modid = "assemblydispatchprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class AssemblyDispatchGameProbe {
    @Mod.EventHandler public void constructed(FMLConstructionEvent event) throws Exception {
        if (!Boolean.getBoolean("assembly.probe.preferCanonicalMclib")) return;
        // Two installed copies advertise the same version; prefer the complete existing copy for this test process.
        Class<?> helper = Class.forName("makamys.mclib.core.sharedstate.SharedLibHelper");
        Class<?> canonical = Class.forName("makamys.mclib.core.MCLib");
        Class<?> shaded = Class.forName("com.gtnewhorizon.cropsnh.shadow.makamys.mclib.core.MCLib");
        require(canonical.getField("VERSION").get(null).equals(shaded.getField("VERSION").get(null)), "MCLib versions equal");
        Class.forName("net.sf.cglib.proxy.NoOp");
        Field packages = helper.getDeclaredField("existingLibPackages"); packages.setAccessible(true);
        @SuppressWarnings("unchecked") List<String> registered = (List<String>) packages.get(null);
        registered.remove("makamys.mclib"); registered.add(0, "makamys.mclib");
        Files.write(Paths.get(System.getProperty("assembly.probe.output"), "startup-adjustment.txt"),
            Arrays.asList("Test process only: selected existing canonical MCLib " + canonical.getField("VERSION").get(null) + " before equal-version shaded copy; no game JAR modified."), StandardCharsets.UTF_8);
    }
    @Mod.EventHandler public void preInit(FMLPreInitializationEvent event) {
        if (Boolean.getBoolean("assembly.probe.early")) verify(true);
    }
    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        verify(false);
    }
    private void verify(boolean early) {
        Path output = Paths.get(System.getProperty("assembly.probe.output"));
        List<String> report = new ArrayList<>();
        try {
            Class<?> lineType = Class.forName("ggfab.mte.MTEAdvAssLine");
            Class<?> access = Class.forName("dev.gtnh.factoryautomation.assembly.AssemblyLineAccess");
            require(access.isAssignableFrom(lineType), "Advanced assembly line dispatch Mixin applied");
            report.add("PASS: native AAL implements dispatch access");
            Class<?> batch = Class.forName("dev.gtnh.factoryautomation.mixin.AccessorAssemblyMultiblock");
            Object line = lineType.getConstructor(String.class).newInstance("assembly_probe");
            require(((Integer) batch.getMethod("factoryautomation$maxBatchSize").invoke(line)) > 0, "Base batch accessor works");
            Object[] machines = (Object[]) Class.forName("gregtech.api.GregTechAPI").getField("METATILEENTITIES").get(null);
            Map<String, Object> parts = new LinkedHashMap<>();
            for (Object machine : machines) if (machine != null && machine.getClass().getName().startsWith("dev.gtnh.factoryautomation.assembly.")) parts.put(machine.getClass().getSimpleName(), machine);
            if (early) {
                for (String name : Arrays.asList("AssemblyPatternInput", "AssemblyInputBus", "AssemblyInputHatch", "AssemblyDispatchPort")) {
                    Class<?> type = Class.forName("dev.gtnh.factoryautomation.assembly." + name);
                    parts.put(name, type.getConstructor(String.class, int.class, String[].class, Class.forName("[[[Lgregtech.api.interfaces.ITexture;")).newInstance("probe_" + name, 10, null, null));
                }
                parts.put("AssemblyDispatchController", Class.forName("dev.gtnh.factoryautomation.assembly.AssemblyDispatchController").getConstructor(String.class).newInstance("probe_master"));
                report.add("LIMIT: early startup probe uses placed-type constructors; mod-init registry not yet populated");
            }
            require(parts.size() == 5, "All five dispatch blocks registered");
            for (Object part : parts.values()) {
                Object placed = part.getClass().getMethod("newMetaEntity", Class.forName("gregtech.api.interfaces.tileentity.IGregTechTileEntity")).invoke(part, new Object[] { null });
                require(placed.getClass() == part.getClass(), "Placed device preserves specialized type");
                if (!part.getClass().getSimpleName().equals("AssemblyDispatchController")) {
                    Object[] directions = Class.forName("net.minecraftforge.common.util.ForgeDirection").getEnumConstants();
                    for (Object direction : directions) require("NONE".equals(String.valueOf(part.getClass().getMethod("getCableConnectionType", direction.getClass()).invoke(part, direction))), "Wireless endpoint has no cable connection");
                }
                report.add("PASS: " + (early ? "constructed and placed type " : "registration and placed type ") + part.getClass().getSimpleName());
            }
            Object source = parts.get("AssemblyPatternInput");
            require(((Object[]) source.getClass().getMethod("dispatchSlots").invoke(source)).length == 36, "Native private cache accessor works");
            require(Class.forName("dev.gtnh.factoryautomation.mixin.AccessorAssemblyPatternSlot").isAssignableFrom(Class.forName("gregtech.common.tileentities.machines.MTEHatchCraftingInputME$PatternSlot")), "Pattern stock return accessor applied");
            require(!((Iterator<?>) source.getClass().getMethod("inventories").invoke(source)).hasNext(), "Generic consumers see no pattern cache");
            report.add("PASS: inherited pattern cache accessible only through dispatch API");
            @SuppressWarnings("unchecked") List<Object> buses = (List<Object>) lineType.getField("mInputBusses").get(line);
            buses.add(parts.get("AssemblyInputBus"));
            Object failed = lineType.getMethod("checkProcessing").invoke(line);
            require(!(Boolean) failed.getClass().getMethod("wasSuccessful").invoke(failed), "Unconnected specialized line cannot start");
            Field slicesField = lineType.getDeclaredField("slices"); slicesField.setAccessible(true);
            Object slice = ((Object[]) slicesField.get(line))[0];
            Method start = slice.getClass().getDeclaredMethod("start"); start.setAccessible(true);
            require(!(Boolean) start.invoke(slice), "Disconnected slice must not consume");
            report.add("PASS: native checkProcessing and inner Slice.start apply dispatch guards");
            Class<?> standardType = Class.forName("gregtech.common.tileentities.machines.multi.MTEAssemblyLine");
            require(access.isAssignableFrom(standardType), "Ordinary assembly line dispatch Mixin applied");
            Object standard = standardType.getConstructor(String.class).newInstance("ordinary_assembly_probe");
            @SuppressWarnings("unchecked") List<Object> standardBuses = (List<Object>) standardType.getField("mInputBusses").get(standard);
            standardBuses.add(parts.get("AssemblyInputBus"));
            Object standardFailed = standardType.getMethod("checkProcessing").invoke(standard);
            require(!(Boolean) standardFailed.getClass().getMethod("wasSuccessful").invoke(standardFailed), "Disconnected ordinary line cannot start");
            report.add("PASS: ordinary AL implements dispatch access and rejects disconnected endpoints");
            verifyAbortEntries(lineType, access, report);
            require(Class.forName("gregtech.common.tileentities.machines.MTEHatchInputBusME").getSuperclass() != null, "Native ME class still loads");
            report.add("LIMIT: smoke test uses in-memory custody data and disconnected endpoints; no saved world, AE crafting CPU or 32-line game production run");
            Files.write(output.resolve("complete.txt"), report, StandardCharsets.UTF_8);
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.write(output.resolve("failed.txt"), Collections.singletonList(failure.toString()), StandardCharsets.UTF_8); } catch (Exception ignored) {}
        }
        // Runs after mod initialization has completed; a temporary process opens no user world.
        cpw.mods.fml.common.FMLCommonHandler.instance().exitJava(Files.exists(output.resolve("complete.txt")) ? 0 : 1, false);
    }

    @SuppressWarnings("unchecked")
    private static void verifyAbortEntries(Class<?> lineType, Class<?> access, List<String> report) throws Exception {
        // No save is opened: install a temporary in-memory overworld solely for our real WorldSavedData.
        Field unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Class<?> worldType = Class.forName("net.minecraft.world.WorldServer");
        Object world = unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, worldType);
        field(Class.forName("net.minecraft.world.World"), "mapStorage", "field_72988_C").set(world,
            Class.forName("net.minecraft.world.storage.MapStorage").getConstructor(Class.forName("net.minecraft.world.storage.ISaveHandler")).newInstance(new Object[] { null }));
        Field worldsField = Class.forName("net.minecraftforge.common.DimensionManager").getDeclaredField("worlds");
        worldsField.setAccessible(true);
        Map<Integer, Object> worlds = (Map<Integer, Object>) worldsField.get(null);
        Object previous = worlds.put(0, world);
        try {
            Object data = Class.forName("dev.gtnh.factoryautomation.assembly.AssemblyDispatchData").getMethod("get").invoke(null);
            Object ledger = data.getClass().getField("ledger").get(data);
            Class<?> tagType = Class.forName("net.minecraft.nbt.NBTTagCompound");
            Class<?> itemType = Class.forName("net.minecraft.item.Item");
            Class<?> stackType = Class.forName("net.minecraft.item.ItemStack");
            Class<?> fluidType = Class.forName("net.minecraftforge.fluids.FluidStack");
            Class<?> baseType = Class.forName("gregtech.api.interfaces.tileentity.IGregTechTileEntity");
            Class<?> ticketType = Class.forName("dev.gtnh.factoryautomation.assembly.AssemblyLedger$Ticket");
            Constructor<?> ticketConstructor = ticketType.getConstructors()[0];
            Object redstone = field(Class.forName("net.minecraft.init.Items"), "redstone", "field_151137_ax").get(null);
            Object water = Class.forName("net.minecraftforge.fluids.FluidRegistry").getField("WATER").get(null);
            for (String entry : Arrays.asList("power-loss stopMachine", "disconnected onRunningTick", "disconnected while manually disabled", "invalid checkStructure")) {
                boolean disconnected = entry.startsWith("disconnected");
                boolean initiallyEnabled = !entry.contains("manually disabled");
                Object line = lineType.getConstructor(String.class).newInstance("abort_probe");
                final boolean[] enabled = { initiallyEnabled };
                Object base = Proxy.newProxyInstance(baseType.getClassLoader(), new Class<?>[] { baseType }, (proxy, method, arguments) -> {
                    switch (method.getName()) {
                        case "isServerSide": return true;
                        case "isAllowedToWork": return enabled[0];
                        case "disableWorking": enabled[0] = false; return null;
                        case "enableWorking": enabled[0] = true; return null;
                        case "getMetaTileEntity": return line;
                        case "getWorld": return world;
                    }
                    Class<?> result = method.getReturnType();
                    if (result == boolean.class) return false;
                    if (result == byte.class) return (byte) 0;
                    if (result == short.class) return (short) 0;
                    if (result == int.class) return 0;
                    if (result == long.class) return 0L;
                    if (result == float.class) return 0F;
                    if (result == double.class) return 0D;
                    if (result == char.class) return (char) 0;
                    return null;
                });
                lineType.getMethod("setBaseMetaTileEntity", baseType).invoke(line, base);
                // The optional player notification tracker needs a running server, outside this startup probe.
                Class<?> multi = Class.forName("gregtech.api.metatileentity.implementations.MTEMultiBlockBase");
                Field notifications = multi.getDeclaredField("makePowerfailEvents"); notifications.setAccessible(true); notifications.setBoolean(line, false);
                Object state = access.getMethod("factoryautomation$assemblyState").invoke(line);
                UUID identity = UUID.randomUUID(), origin = UUID.randomUUID();
                Object itemArray = Array.newInstance(stackType, 3);
                for (int i = 0; i < 3; i++) Array.set(itemArray, i, stackType.getConstructor(itemType, int.class).newInstance(redstone, i + 2));
                Object fluidArray = Array.newInstance(fluidType, 1);
                Array.set(fluidArray, 0, fluidType.getConstructor(Class.forName("net.minecraftforge.fluids.Fluid"), int.class).newInstance(water, 100));
                Object ticket = ticketConstructor.newInstance(UUID.randomUUID(), identity, UUID.randomUUID(), UUID.randomUUID(), origin, 123, 1, itemArray, fluidArray);
                ledger.getClass().getMethod("add", ticketType).invoke(ledger, ticket);
                require((Boolean) ticketType.getMethod("consume", int.class).invoke(ticket, 0), "Fixture starts first stage");
                UUID ticketId = (UUID) ticketType.getField("id").get(ticket);
                Object waitingItems = Array.newInstance(stackType, 3);
                for (int i = 0; i < 3; i++) Array.set(waitingItems, i, stackType.getConstructor(itemType, int.class).newInstance(redstone, i + 2));
                Object waitingFluids = Array.newInstance(fluidType, 1);
                Array.set(waitingFluids, 0, fluidType.getConstructor(Class.forName("net.minecraftforge.fluids.Fluid"), int.class).newInstance(water, 100));
                Object waiting = ticketConstructor.newInstance(UUID.randomUUID(), identity, UUID.randomUUID(), UUID.randomUUID(), origin, 123, 1, waitingItems, waitingFluids);
                ledger.getClass().getMethod("add", ticketType).invoke(ledger, waiting);
                UUID waitingId = (UUID) ticketType.getField("id").get(waiting);
                Object outer = tagType.newInstance(), savedState = tagType.newInstance();
                method(tagType, "setString", "func_74778_a", String.class, String.class).invoke(savedState, "line", identity.toString());
                method(tagType, "setString", "func_74778_a", String.class, String.class).invoke(savedState, "stage0", ticketId.toString());
                method(tagType, "setString", "func_74778_a", String.class, String.class).invoke(savedState, "pending", waitingId.toString());
                method(tagType, "setTag", "func_74782_a", String.class, Class.forName("net.minecraft.nbt.NBTBase")).invoke(outer, "factoryAssembly", savedState);
                state.getClass().getMethod("load", tagType).invoke(state, outer);
                lineType.getField("mMaxProgresstime").setInt(line, 60);
                Field slices = lineType.getDeclaredField("slices"); slices.setAccessible(true);
                Object slice = ((Object[]) slices.get(line))[0];
                Field progress = slice.getClass().getDeclaredField("progress"); progress.setAccessible(true); progress.setInt(slice, 10);
                if (entry.startsWith("power")) {
                    Object reason = Class.forName("gregtech.api.util.shutdown.ShutDownReasonRegistry").getField("POWER_LOSS").get(null);
                    lineType.getMethod("stopMachine", Class.forName("gregtech.api.util.shutdown.ShutDownReason")).invoke(line, reason);
                } else if (entry.startsWith("disconnected")) {
                    require(!(Boolean) lineType.getMethod("onRunningTick", stackType).invoke(line, new Object[] { null }), "Disconnected line stops");
                } else {
                    require(!(Boolean) lineType.getMethod("checkStructure", boolean.class, baseType).invoke(line, false, base), "Invalid structure rejected");
                }
                require(ledger.getClass().getMethod("get", UUID.class).invoke(ledger, ticketId) == null, "Interrupted running custody removed");
                require(lineType.getField("mMaxProgresstime").getInt(line) == 0 && progress.getInt(slice) == -1, "Native progress cleared");
                require(enabled[0] == (disconnected && initiallyEnabled), "Network interruption preserves automatic retry and manual disable");
                Object refund = ((Map<?, ?>) ledger.getClass().getMethod("refunds").invoke(ledger)).get(origin);
                List<?> returnedItems = (List<?>) refund.getClass().getField("items").get(refund);
                int expectedItems = disconnected ? 7 : 16;
                require(returnedItems.size() == 1 && field(stackType, "stackSize", "field_77994_a").getInt(returnedItems.get(0)) == expectedItems, "Refund scope matches interruption kind");
                require(((List<?>) refund.getClass().getField("fluids").get(refund)).size() == (disconnected ? 0 : 1), "Only unconsumed launch fluids refunded");
                if (disconnected) {
                    require(ledger.getClass().getMethod("get", UUID.class).invoke(ledger, waitingId) == waiting, "Unstarted reservation retained");
                    Object failed = lineType.getMethod("checkProcessing").invoke(line);
                    require(!(Boolean) failed.getClass().getMethod("wasSuccessful").invoke(failed), "Offline recipe polling waits");
                    require(ledger.getClass().getMethod("get", UUID.class).invoke(ledger, waitingId) == waiting, "Offline polling does not cancel queued work");
                    lineType.getMethod("onRunningTick", stackType).invoke(line, new Object[] { null });
                    require(ledger.getClass().getMethod("get", UUID.class).invoke(ledger, waitingId) == waiting, "Repeated interruption retains waiting reservation");
                } else {
                    require(ledger.getClass().getMethod("get", UUID.class).invoke(ledger, waitingId) == null, "Terminal stop releases waiting reservation");
                    state.getClass().getMethod("abort", multi).invoke(state, line);
                }
                require(field(stackType, "stackSize", "field_77994_a").getInt(returnedItems.get(0)) == expectedItems, "Duplicate stop cannot refund twice");
                report.add("PASS: native " + entry + " clears interrupted progress; " + (disconnected ? "waiting custody and retry policy retained" : "all line remainders returned") + "; no duplicate refund");
            }
        } finally {
            if (previous == null) worlds.remove(0); else worlds.put(0, previous);
        }
    }

    private static Field field(Class<?> type, String mcp, String srg) throws Exception {
        try { return type.getField(mcp); } catch (NoSuchFieldException ignored) { return type.getField(srg); }
    }
    private static Method method(Class<?> type, String mcp, String srg, Class<?>... args) throws Exception {
        try { return type.getMethod(mcp, args); } catch (NoSuchMethodException ignored) { return type.getMethod(srg, args); }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
