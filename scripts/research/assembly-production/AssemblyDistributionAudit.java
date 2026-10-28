package dev.gtnh.assemblyprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.tile.storage.TileDrive;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import com.glodblock.github.loader.ItemAndBlockHolder;
import com.google.gson.GsonBuilder;
import dev.gtnh.factoryautomation.ae.wireless.WirelessHatch;
import dev.gtnh.factoryautomation.assembly.AssemblyDispatchController;
import dev.gtnh.factoryautomation.assembly.AssemblyDispatchData;
import dev.gtnh.factoryautomation.assembly.AssemblyLedger;
import dev.gtnh.factoryautomation.assembly.AssemblyInputBus;
import dev.gtnh.factoryautomation.assembly.AssemblyLineAccess;
import dev.gtnh.factoryautomation.assembly.AssemblyPatternInput;
import dev.gtnh.factoryautomation.assembly.AssemblyPlan;
import dev.gtnh.factoryautomation.assembly.AssemblyRuntime;
import dev.gtnh.factoryautomation.assembly.AssemblyStacks;
import dev.gtnh.factoryautomation.assembly.AssemblyWaila;
import dev.gtnh.factoryautomation.mixin.AccessorAssemblyLine;
import ggfab.mte.MTEAdvAssLine;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEExtendedPowerMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.util.AssemblyLineUtils;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.shutdown.SimpleShutDownReason;
import tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti;

/** Real-world observations. Reflection accesses only the existing disposable fixture helpers. */
public final class AssemblyDistributionAudit {
    private final Consumer<String> log;
    private final List<Map<String, Object>> results = new ArrayList<>();
    private final Set<UUID> seenStarts = new HashSet<>();
    private final boolean concentration = Boolean.getBoolean("assembly.probe.concentrationAudit");
    private final Case[] cases = concentration ? new Case[] {
        new Case("bio-uxv-batch-32-lines-100", "Circuit_Biomainframe", 13, true, 100, 32, 0, true, 2),
        new Case("bio-uxv-batch-32-lines-200", "Circuit_Biomainframe", 13, true, 200, 32, 0, true, 3),
        new Case("bio-uxv-batch-32-lines-streaming", "Circuit_Biomainframe", 13, true, 100, 32, 0, false, 2),
        new Case("motor-subtick-32-lines-small", "Electric_Motor_LuV", 13, false, 10, 32, 0, true, 1),
        new Case("motor-subtick-32-lines-overflow", "Electric_Motor_LuV", 13, false, 50, 32, 0, true, 2),
        new Case("sixteen-stage-pipeline", "@sixteen", 13, false, 32, 32, 0, true, 2),
        new Case("bio-uhv-batch-32-lines", "Circuit_Biomainframe", 9, true, 100, 32, 600, true, 10),
        new Case("bio-uxv-batch-legacy-reservation", "Circuit_Biomainframe", 13, true, 100, 32, 0, true, 2)
    } : new Case[] {
        new Case("bio-uhv-streaming-off-batch", "Circuit_Biomainframe", 9, false, 100, 2, 600, true),
        new Case("bio-uhv-batch", "Circuit_Biomainframe", 9, true, 100, 2, 600, true),
        new Case("bio-uxv-no-batch", "Circuit_Biomainframe", 13, false, 100, 2, 0, true),
        new Case("bio-uxv-batch", "Circuit_Biomainframe", 13, true, 100, 2, 0, true),
        new Case("motor-subtick-one-line", "Electric_Motor_LuV", 13, false, -8, 1, 0, true),
        new Case("motor-subtick-two-lines-two-batches", "Electric_Motor_LuV", 13, false, -2, 2, 0, true),
        new Case("motor-subtick-batch-two-lines", "Electric_Motor_LuV", 13, true, -2, 2, 0, true),
        new Case("sixteen-stage-pipeline", "@sixteen", 13, false, -32, 1, 0, true),
        new Case("bio-uxv-batch-two-hundred", "Circuit_Biomainframe", 13, true, 200, 2, 0, true),
        new Case("bio-uxv-batch-streaming", "Circuit_Biomainframe", 13, true, 100, 2, 0, false),
        new Case("bio-uxv-batch-legacy-reservation", "Circuit_Biomainframe", 13, true, 100, 2, 0, true)
    };
    private AssemblyProductionProbe fixture;
    private WorldServer world;
    private List<MTEExtendedPowerMultiBlockBase<?>> lines;
    private List<BaseMetaTileEntity> energy;
    private List<MTEHatchOutputBus> outputs;
    private List<WirelessHatch> endpoints;
    private AssemblyPatternInput source;
    private AssemblyDispatchController master;
    private Path output;
    private RecipeAssemblyLine recipe;
    private Future<ICraftingJob> job;
    private ICraftingLink link;
    private AssemblyStacks expectedReturns;
    private int tick, phase, caseIndex, phaseTick, startedAt, generated, total, rawParallel;
    private int[] outputByLine, maxParallel, maxSlices, maxInFlight, maxUnstarted, launches, firstOwned;
    private UUID[] lineIds;
    private boolean[] firstSeen;
    private boolean built;
    private int maxWorkingLines;
    private final boolean regression = Boolean.getBoolean("assembly.probe.distributionRegression");

    private static final class Case {
        final String name, target;
        final int tier, amount, activeLines, observeTicks, workingLimit;
        final boolean batch, gate;
        Case(String name, String target, int tier, boolean batch, int amount, int activeLines, int observeTicks, boolean gate) {
            this(name, target, tier, batch, amount, activeLines, observeTicks, gate, activeLines);
        }
        Case(String name, String target, int tier, boolean batch, int amount, int activeLines, int observeTicks, boolean gate, int workingLimit) {
            this.name = name; this.target = target; this.tier = tier; this.batch = batch;
            this.amount = amount; this.activeLines = activeLines; this.observeTicks = observeTicks; this.gate = gate;
            this.workingLimit = workingLimit;
        }
    }

    public AssemblyDistributionAudit(Consumer<String> log) { this.log = log; }

    @SuppressWarnings("unchecked")
    public boolean tick(WorldServer currentWorld, AssemblyProductionProbe probe) throws Exception {
        world = currentWorld; fixture = probe; tick++;
        if (!built) {
            caseIndex = Integer.getInteger("assembly.probe.distributionStart", 0);
            require(caseIndex >= 0 && caseIndex < cases.length, "Valid distribution case start index");
            int expectedLines = concentration ? 32 : 2;
            require(Boolean.getBoolean("assembly.probe.cpu") && Integer.getInteger("assembly.probe.lines", 0) == expectedLines,
                "Audit requires the selected real AAL fixture and a real AE CPU");
            invoke("build", new Class<?>[0]);
            lines = (List<MTEExtendedPowerMultiBlockBase<?>>) get("lines");
            energy = (List<BaseMetaTileEntity>) get("energy");
            outputs = (List<MTEHatchOutputBus>) get("outputs");
            endpoints = (List<WirelessHatch>) get("endpoints");
            source = (AssemblyPatternInput) get("source");
            master = (AssemblyDispatchController) get("master");
            output = (Path) get("output");
            require(lines.size() == expectedLines && lines.get(0).mInputHatches.size() <= 3, "Selected line fixture constructed");
            for (MTEExtendedPowerMultiBlockBase<?> line : lines) line.getBaseMetaTileEntity().disableWorking();
            built = true;
            log.accept("DISTRIBUTION: native recipe checks/OC/slices, registered hatches and real AE CPU; regression=" + regression);
            return false;
        }
        for (BaseMetaTileEntity hatch : energy) hatch.setStoredEU(1000000000000L);
        for (MTEExtendedPowerMultiBlockBase<?> line : lines)
            line.mWrench = line.mScrewdriver = line.mSoftMallet = line.mHardHammer = line.mSolderingTool = line.mCrowbar = true;
        if (phase == 0) {
            if (tick % 100 == 0) invoke("status", new Class<?>[]{String.class}, "distribution fixture readiness");
            boolean online = master.operational();
            for (WirelessHatch endpoint : endpoints) online &= AssemblyRuntime.online(endpoint);
            if (!online) { require(tick < 5000, "Initial network readiness deadline"); return false; }
            configure();
            phase = 1; phaseTick = tick;
        } else if (phase == 1) {
            if (tick - phaseTick < 40) return false;
            boolean online = master.operational();
            for (WirelessHatch endpoint : endpoints) online &= AssemblyRuntime.online(endpoint);
            if (!online) { require(tick - phaseTick < 1000, "Case network readiness deadline"); return false; }
            for (MTEExtendedPowerMultiBlockBase<?> line : lines)
                require(line.checkStructure(true, line.getBaseMetaTileEntity()), "Native structure valid after changing registered power hatch");
            seed(); phase = 2; phaseTick = tick;
        } else if (phase == 2) {
            if (tick - phaseTick < 40) return false;
            ICraftingGrid grid = source.getProxy().getCrafting();
            if (grid.getCraftingMultiPatterns().isEmpty() || grid.getCpus().isEmpty()) {
                require(tick - phaseTick < 1000, "Pattern publication deadline"); return false;
            }
            ItemStack request = recipe.mOutput.copy(); request.stackSize *= total;
            job = grid.beginCraftingJob(world, source.getProxy().getNode().getGrid(), action(), (IAEStack<?>) AEItemStack.create(request), null);
            set("job", job); phase = 3; phaseTick = tick;
        } else if (phase == 3) {
            if (!job.isDone()) { require(tick - phaseTick < 1000, "AE job planning deadline"); return false; }
            ICraftingJob planned = job.get();
            require(!planned.isSimulation(), "AE plans real job with sufficient stored ingredients");
            link = source.getProxy().getCrafting().submitJob(planned, null, null, true, action());
            require(link != null, "AE CPU accepts actual job"); set("link", link);
            log.accept("CASE_ORDER " + cases[caseIndex].name + " crafts=" + total + " CPU_bytes=" + planned.getByteTotal());
            phase = 4; phaseTick = tick;
            if (!cases[caseIndex].gate) start();
        } else if (phase == 4) {
            int cached = AssemblyPlan.maximum(recipe, source.dispatchSlots()[0].getItemInputs(), source.dispatchSlots()[0].getFluidInputs(), total);
            if (cached < total) {
                require(tick - phaseTick < 2000, "AE must deliver all gated material before machines are enabled; cached=" + cached);
                return false;
            }
            require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Disabled lines reserved no gated material");
            log.accept("CASE_MATERIAL_GATE " + cases[caseIndex].name + " all=" + cached + " complete recipes received from real AE CPU");
            if (regression && caseIndex == 0) verifyFailedProbes();
            if (cases[caseIndex].name.endsWith("legacy-reservation")) legacyReservation();
            start();
        } else if (phase == 5) {
            collect(); sample();
            if (tick % 100 == 0) {
                set("generated", generated);
                log.accept("CASE_PROGRESS " + cases[caseIndex].name + " elapsed=" + (tick - startedAt) + " output=" + Arrays.toString(outputByLine)
                    + " maxParallel=" + Arrays.toString(maxParallel) + " maxSlices=" + Arrays.toString(maxSlices)
                    + " maxUnstarted=" + Arrays.toString(maxUnstarted));
            }
            boolean complete = generated == total * recipe.mOutput.stackSize && (Boolean) invoke("cpuComplete", new Class<?>[0]);
            if (complete || (cases[caseIndex].observeTicks > 0 && tick - startedAt >= cases[caseIndex].observeTicks)) {
                finishCase(complete); phase = 6; phaseTick = tick;
            } else require(tick - startedAt < 20000, "Case production deadline exceeded");
        } else if (phase == 6) {
            AssemblyRuntime.refund(source);
            if (tick - phaseTick < 40) return false;
            require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Case cleanup leaves no ticket");
            require(AssemblyDispatchData.get().ledger.refunds().isEmpty(), "Case cleanup returns all unconsumed material");
            if (expectedReturns != null) {
                require(counts(stored()).equals(counts(expectedReturns)), "Actual AE cells exactly receive all and only unconsumed observed material");
                results.get(results.size() - 1).put("observationAbortRefundVerified", true);
                log.accept("CASE_REFUND " + cases[caseIndex].name + " real AE contents exactly equal unconsumed cache plus custody");
            }
            writeResults();
            if (++caseIndex == cases.length) {
                log.accept("PASS: all " + results.size() + " selected distribution/OC/pipeline scenarios measured; full-completion and bounded observations are marked separately.");
                return true;
            }
            configure(); phase = 1; phaseTick = tick;
        }
        return false;
    }

    private void configure() throws Exception {
        Case test = cases[caseIndex];
        require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Fresh case starts without custody");
        recipe = findRecipe(test);
        set("recipe", recipe);
        MTEHatchEnergyMulti prototype = (MTEHatchEnergyMulti) GregTechAPI.METATILEENTITIES[powerId(test.tier)];
        rawParallel = nativeLimit(recipe, prototype.maxEUInput(), prototype.maxWorkingAmperesIn());
        total = test.amount > 0 ? test.amount : -test.amount * rawParallel;
        require(total > 0 && total <= 8192, "Bounded real order amount");
        source.setInventorySlotContents(0, null);
        TileDrive drive = (TileDrive) world.getTileEntity(-1, 90, -20);
        drive.setInventorySlotContents(0, AEApi.instance().definitions().items().cell1024k().maybeStack(1).get());
        drive.setInventorySlotContents(1, new ItemStack(ItemAndBlockHolder.CELL16384KM));
        int lineCount = lines.size();
        lineIds = new UUID[lineCount]; outputByLine = new int[lineCount]; maxParallel = new int[lineCount];
        maxSlices = new int[lineCount]; maxInFlight = new int[lineCount]; maxUnstarted = new int[lineCount];
        launches = new int[lineCount]; firstOwned = new int[lineCount]; firstSeen = new boolean[lineCount];
        maxWorkingLines = 0;
        seenStarts.clear(); generated = 0; expectedReturns = null;
        for (int i = 0; i < lines.size(); i++) {
            MTEExtendedPowerMultiBlockBase<?> line = lines.get(i);
            line.getBaseMetaTileEntity().disableWorking();
            BaseMetaTileEntity old = energy.get(i);
            int x = old.xCoord, y = old.yCoord, z = old.zCoord;
            world.setBlockToAir(x, y, z);
            BaseMetaTileEntity replacement = (BaseMetaTileEntity) invoke("gt", new Class<?>[]{int.class, int.class, int.class, int.class, ForgeDirection.class}, x, y, z, powerId(test.tier), ForgeDirection.UP);
            energy.set(i, replacement);
            ItemStack stick = ItemList.Tool_DataStick.get(1);
            require(AssemblyLineUtils.setAssemblyLineRecipeOnDataStick(stick, recipe), "Actual research recipe encoded");
            line.mInventory[1] = stick; line.setBatchMode(test.batch);
            NBTTagCompound tag = new NBTTagCompound(); line.saveNBTData(tag);
            lineIds[i] = UUID.fromString(tag.getCompoundTag("factoryAssembly").getString("line"));
        }
        job = null; link = null; set("job", null); set("link", null); set("generated", 0);
        log.accept("CASE_BEGIN " + test.name + " product=" + recipe.mOutput.getDisplayName() + " hash=" + recipe.getPersistentHash()
            + " stages=" + recipe.mInputs.length + " EUt=" + recipe.mEUt + " duration=" + recipe.mDuration
            + " voltage=" + prototype.maxEUInput() + " amps=" + prototype.maxWorkingAmperesIn()
            + " batch=" + test.batch + " predictedNativeParallel=" + rawParallel + " activeLines=" + test.activeLines
            + " total=" + total + " allMaterialGate=" + test.gate + " observationTicks=" + test.observeTicks);
    }

    private void seed() throws Exception {
        source.setInventorySlotContents(0, (ItemStack) invoke("pattern", new Class<?>[]{RecipeAssemblyLine.class}, recipe));
        require(AssemblyPlan.matches(recipe, source.dispatchSlots()[0].getPatternDetails()), "Loaded actual recipe matches encoded AE pattern");
        for (ItemStack ingredient : recipe.mInputs) {
            ItemStack stock = ingredient.copy(); stock.stackSize = Math.multiplyExact(stock.stackSize, total);
            require(source.getProxy().getStorage().getItemInventory().injectItems(AEItemStack.create(stock), Actionable.MODULATE, action()) == null,
                "AE stores all setup item ingredients: " + stock);
        }
        for (FluidStack ingredient : recipe.mFluidInputs) {
            FluidStack stock = ingredient.copy(); stock.amount = Math.multiplyExact(stock.amount, total);
            IAEFluidStack leftover = source.getProxy().getStorage().getFluidInventory().injectItems(AEFluidStack.create(stock), Actionable.MODULATE, action());
            require(leftover == null, "AE stores all setup fluid ingredients: " + stock.getLocalizedName() + " amount=" + stock.amount
                + " leftover=" + (leftover == null ? 0 : leftover.getStackSize()));
        }
    }

    private void start() {
        for (int i = 0; i < cases[caseIndex].activeLines; i++) lines.get(i).getBaseMetaTileEntity().enableWorking();
        startedAt = tick; phase = 5;
    }

    private void legacyReservation() {
        // Old versions persist all 100 unstarted recipes under one line. Read that real custody back from NBT.
        AssemblyDispatchData data = AssemblyDispatchData.get();
        AssemblyLedger.Ticket old = AssemblyRuntime.reserve((AssemblyInputBus) lines.get(0).mInputBusses.get(0), lineIds[0], recipe, total);
        require(old != null && old.parallel == total && cache().empty(), "Legacy fixture owns every real material set under the first line");
        data.ledger = AssemblyLedger.load(data.ledger.save()); data.markDirty();
        NBTTagCompound tag = new NBTTagCompound();
        ((AssemblyLineAccess) lines.get(0)).factoryautomation$assemblyState().save(tag);
        tag.getCompoundTag("factoryAssembly").setString("pending", old.id.toString());
        ((AssemblyLineAccess) lines.get(0)).factoryautomation$assemblyState().load(tag);
        log.accept("CASE_LEGACY_NBT: restored " + total + " unstarted recipes and their saved first-line pending association");
    }

    private void verifyFailedProbes() {
        MTEAdvAssLine line = (MTEAdvAssLine) lines.get(0);
        Map<NBTTagCompound, Long> before = counts(cache());
        ItemStack stick = line.mInventory[1]; line.mInventory[1] = null;
        require(!line.checkProcessing().wasSuccessful(), "Missing research prevents native launch");
        line.mInventory[1] = stick;
        for (int slot = 0; slot < outputs.get(0).mInventory.length; slot++)
            outputs.get(0).mInventory[slot] = new ItemStack(net.minecraft.init.Blocks.stone, 64);
        line.setVoidingMode(gregtech.api.enums.VoidingMode.VOID_NONE);
        require(!line.checkProcessing().wasSuccessful(), "Full output prevents native launch after its material probe");
        Arrays.fill(outputs.get(0).mInventory, null);
        require(counts(cache()).equals(before), "Failed research/output probes preserve every real cached material and fluid");
        require(AssemblyDispatchData.get().ledger.tickets().isEmpty() && AssemblyDispatchData.get().ledger.refunds().isEmpty(),
            "Failed probes return speculative reservations to original cache without an AE refund");
        log.accept("PASS: actual native missing-research/full-output probes preserve full shared cache without stranded custody");
    }

    private void collect() throws Exception {
        for (int line = 0; line < outputs.size(); line++) {
            MTEHatchOutputBus bus = outputs.get(line);
            for (int slot = 0; slot < bus.mInventory.length; slot++) {
                ItemStack item = bus.mInventory[slot]; if (item == null) continue;
                require(GTUtility.areStacksEqual(item, recipe.mOutput), "Only requested native output produced");
                generated += item.stackSize; outputByLine[line] += item.stackSize;
                require(Platform.poweredInsert(source.getProxy().getEnergy(), source.getProxy().getStorage().getItemInventory(), AEItemStack.create(item), action()) == null, "Native output enters real AE CPU");
                bus.mInventory[slot] = null;
            }
        }
        require(generated <= total * recipe.mOutput.stackSize, "No excess output");
    }

    private void sample() {
        int[] owned = new int[lines.size()], unstarted = new int[lines.size()], inFlight = new int[lines.size()];
        for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) {
            int i = -1;
            for (int candidate = 0; candidate < lineIds.length; candidate++)
                if (ticket.line.equals(lineIds[candidate])) { i = candidate; break; }
            require(i >= 0, "Every ticket belongs to a current line"); owned[i] += ticket.parallel;
            if (!ticket.started()) unstarted[i] += ticket.parallel;
            else { inFlight[i] += ticket.parallel; if (seenStarts.add(ticket.id)) launches[i]++; }
        }
        int working = 0;
        for (int count : inFlight) if (count > 0) working++;
        maxWorkingLines = Math.max(maxWorkingLines, working);
        if (concentration && regression) require(working <= cases[caseIndex].workingLimit,
            "Small order must stay within actual pipeline capacity budget; working=" + working
                + " limit=" + cases[caseIndex].workingLimit);
        for (int i = 0; i < lines.size(); i++) {
            if (regression) require(unstarted[i] == 0, "No connected line retains unstarted speculative material after its native tick");
            MTEAdvAssLine line = (MTEAdvAssLine) lines.get(i);
            NBTTagCompound tag = new NBTTagCompound(); line.saveNBTData(tag);
            int occupied = 0; for (int progress : tag.getIntArray(MTEAdvAssLine.TAG_KEY_PROGRESS_TIMES)) if (progress >= 0) occupied++;
            maxSlices[i] = Math.max(maxSlices[i], occupied); maxInFlight[i] = Math.max(maxInFlight[i], inFlight[i]);
            maxUnstarted[i] = Math.max(maxUnstarted[i], unstarted[i]);
            if (occupied > 0) {
                int parallel = ((AccessorAssemblyLine) line).factoryautomation$currentParallel();
                maxParallel[i] = Math.max(maxParallel[i], parallel);
            }
            if (!firstSeen[i] && owned[i] > 0) {
                firstSeen[i] = true; firstOwned[i] = owned[i];
                log.accept("CASE_FIRST_OWNERSHIP " + cases[caseIndex].name + " line=" + i + " elapsed=" + (tick - startedAt)
                    + " owned=" + owned[i] + " unstarted=" + unstarted[i] + " inFlight=" + inFlight[i]
                    + " actualParallel=" + ((AccessorAssemblyLine) line).factoryautomation$currentParallel()
                    + " nativeDuration=" + line.mMaxProgresstime + " inputV=" + tag.getLong("inputV") + " inputEU=" + tag.getLong("inputEU"));
            }
        }
    }

    private void finishCase(boolean complete) throws Exception {
        Case test = cases[caseIndex];
        if (complete) {
            require(AssemblyDispatchData.get().ledger.tickets().isEmpty(), "Completed job leaves no stranded ticket");
            require(AssemblyDispatchData.get().ledger.refunds().isEmpty(), "Completed job has no refund");
            require(cache().empty(), "Completed job leaves no item or fluid cache");
            IAEItemStack storedOutput = source.getProxy().getStorage().getItemInventory().getStorageList().findPrecise(AEItemStack.create(recipe.mOutput));
            require(storedOutput != null && storedOutput.getStackSize() == generated, "All requested output is in actual AE storage");
        }
        if (test.name.equals("motor-subtick-one-line")) require(maxParallel[0] > 1, "Native sub-tick OC really launches several recipes per batch");
        if (test.name.equals("sixteen-stage-pipeline")) require(Arrays.stream(maxSlices).max().getAsInt() == 16,
            "Actual native pipeline reaches all sixteen occupied stages");
        if (regression && test.target.equals("Circuit_Biomainframe"))
            require(Arrays.stream(launches).filter(count -> count > 0).count() >= 2,
                "At least two compatible AALs start real work even with batch mode or legacy custody");
        if (concentration && test.target.equals("Electric_Motor_LuV")) require(Arrays.stream(maxParallel).max().getAsInt() == rawParallel,
            "Native sub-tick OC retains its actual parallel on whichever line starts first");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("case", test.name); row.put("recipe", recipe.mOutput.getDisplayName()); row.put("recipeHash", recipe.getPersistentHash());
        row.put("sharedReservationRegression", regression);
        row.put("stages", recipe.mInputs.length); row.put("recipeEUt", recipe.mEUt); row.put("recipeDuration", recipe.mDuration);
        row.put("hatchTier", test.tier); row.put("hatchAmperes", 64); row.put("batch", test.batch); row.put("materialGate", test.gate);
        row.put("crafts", total); row.put("outputsPerCraft", recipe.mOutput.stackSize); row.put("activeLines", test.activeLines);
        row.put("predictedNativeParallel", rawParallel); row.put("elapsedTicks", tick - startedAt); row.put("completed", complete);
        row.put("outputByLine", outputByLine); row.put("maxActualParallelByLine", maxParallel); row.put("maxOccupiedStagesByLine", maxSlices);
        row.put("maxInFlightCraftsByLine", maxInFlight); row.put("maxUnstartedReservedByLine", maxUnstarted);
        row.put("firstOwnedByLine", firstOwned); row.put("observedLaunchesByLine", launches);
        row.put("maxSimultaneouslyWorkingLines", maxWorkingLines); row.put("workingLineLimit", test.workingLimit);
        row.put("concentrationAudit", concentration);
        results.add(row); writeResults();
        log.accept("CASE_RESULT " + new GsonBuilder().create().toJson(row));
        if (!complete) {
            require(test.gate && generated == 0, "Bounded observations have all materials delivered and no outputs before cancellation");
            expectedReturns = cache();
            for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) {
                AssemblyStacks rest = ticket.remainder();
                for (ItemStack item : rest.items) expectedReturns.add(item);
                for (FluidStack fluid : rest.fluids) expectedReturns.add(fluid);
            }
            link.cancel();
        }
        for (MTEExtendedPowerMultiBlockBase<?> line : lines) {
            line.stopMachine(SimpleShutDownReason.ofNormal("assembly_distribution_audit_case_end"));
            line.getBaseMetaTileEntity().disableWorking();
        }
        source.refundAll(false); source.setInventorySlotContents(0, null);
    }

    private AssemblyStacks cache() {
        AssemblyStacks result = new AssemblyStacks();
        if (source.dispatchSlots()[0] == null) return result;
        for (ItemStack item : source.dispatchSlots()[0].getItemInputs()) result.add(item);
        for (FluidStack fluid : source.dispatchSlots()[0].getFluidInputs()) result.add(fluid);
        return result;
    }

    private AssemblyStacks stored() throws Exception {
        AssemblyStacks result = new AssemblyStacks();
        for (IAEItemStack item : source.getProxy().getStorage().getItemInventory().getStorageList()) result.add(item.getItemStack());
        for (IAEFluidStack fluid : source.getProxy().getStorage().getFluidInventory().getStorageList()) result.add(fluid.getFluidStack());
        return result;
    }

    private Map<NBTTagCompound, Long> counts(AssemblyStacks stacks) {
        Map<NBTTagCompound, Long> result = new LinkedHashMap<>();
        NBTTagCompound all = new NBTTagCompound(); all.setTag("rows", AssemblyWaila.rows(stacks));
        for (int i = 0; i < all.getTagList("rows", 10).tagCount(); i++) {
            NBTTagCompound row = (NBTTagCompound) all.getTagList("rows", 10).getCompoundTagAt(i).copy();
            long amount = row.getLong("amount"); row.removeTag("amount"); result.put(row, amount);
        }
        return result;
    }

    private RecipeAssemblyLine findRecipe(Case test) {
        if (!test.target.equals("@sixteen")) {
            ItemStack product = ItemList.valueOf(test.target).get(1);
            for (RecipeAssemblyLine candidate : RecipeAssemblyLine.sAssemblylineRecipes)
                if (GTUtility.areStacksEqual(candidate.mOutput, product)) return candidate;
            throw new AssertionError("Loaded actual recipe missing: " + test.target);
        }
        RecipeAssemblyLine best = null; int shortest = Integer.MAX_VALUE, candidates = 0;
        long voltage = GTValues.V[test.tier];
        for (RecipeAssemblyLine candidate : RecipeAssemblyLine.sAssemblylineRecipes) {
            if (candidate.mInputs.length == 16 && candidates++ < 20) log.accept("SIXTEEN_CANDIDATE output=" + candidate.mOutput
                + " EUt=" + candidate.mEUt + " duration=" + candidate.mDuration + " fluids="
                + Arrays.toString(Arrays.stream(candidate.mFluidInputs).mapToInt(f -> f == null ? 0 : f.amount).toArray()));
            if (candidate.mInputs.length != 16 || candidate.mFluidInputs.length == 0 || candidate.mFluidInputs.length > 3
                || candidate.mOutput == null || candidate.mEUt <= 0 || (long) candidate.mEUt * 16 > voltage * 64
                || candidate.mEUt > voltage) continue;
            // Some loaded add-on recipes use enormous stacks; 32 full sets must fit real cells and int stacks.
            long fluidPerCraft = 0; boolean bounded = true;
            for (FluidStack fluid : candidate.mFluidInputs) {
                bounded &= fluid != null && fluid.amount > 0;
                if (fluid != null) fluidPerCraft += fluid.amount;
            }
            for (ItemStack item : candidate.mInputs) bounded &= item != null && item.stackSize > 0 && item.stackSize <= 1000000;
            if (!bounded || fluidPerCraft > 1000000) continue;
            int parallel = nativeLimit(candidate, voltage, 64);
            if (parallel > 8) continue;
            OverclockCalculator calculator = calculator(candidate, voltage, 64).setCurrentParallel(parallel).calculate();
            if (calculator.getDuration() < shortest) { shortest = calculator.getDuration(); best = candidate; }
        }
        require(best != null, "A loaded sixteen-stage real recipe is available"); return best;
    }

    private static OverclockCalculator calculator(RecipeAssemblyLine recipe, long voltage, long amperes) {
        return new OverclockCalculator().setRecipeEUt(recipe.mEUt)
            .setDurationUnderOneTickSupplier(() -> (double) recipe.mDuration / recipe.mInputs.length)
            .setParallel(1).setEUt(voltage * amperes / recipe.mInputs.length).setLaserOC(true)
            .setMaxRegularOverclocks(GTUtility.getTier(voltage) - GTUtility.getTier(recipe.mEUt));
    }

    private static int nativeLimit(RecipeAssemblyLine recipe, long voltage, long amperes) {
        return Math.max(1, GTUtility.safeInt((long) calculator(recipe, voltage, amperes).calculateMultiplierUnderOneTick(), 0));
    }

    private static int powerId(int tier) {
        if (tier == 9) return MetaTileEntityIDs.UHV64AEnergyHatch.ID;
        if (tier == 13) return MetaTileEntityIDs.UXV64AEnergyHatch.ID;
        throw new AssertionError("Unsupported test hatch tier " + tier);
    }

    private MachineSource action() { return new MachineSource((IActionHost) source.getBaseMetaTileEntity()); }

    private void writeResults() throws Exception {
        Files.write(output.resolve("distribution-results.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results).getBytes(StandardCharsets.UTF_8));
    }

    private Object get(String name) throws Exception { Field field = AssemblyProductionProbe.class.getDeclaredField(name); field.setAccessible(true); return field.get(fixture); }
    private void set(String name, Object value) throws Exception { Field field = AssemblyProductionProbe.class.getDeclaredField(name); field.setAccessible(true); field.set(fixture, value); }
    private Object invoke(String name, Class<?>[] types, Object... args) throws Exception {
        Method method = AssemblyProductionProbe.class.getDeclaredMethod(name, types); method.setAccessible(true);
        try { return method.invoke(fixture, args); }
        catch (java.lang.reflect.InvocationTargetException failure) {
            Throwable cause = failure.getCause(); if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause; throw failure;
        }
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
