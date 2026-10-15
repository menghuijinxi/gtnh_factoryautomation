package dev.gtnh.assemblyprobe;

import java.util.Arrays;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import dev.gtnh.factoryautomation.blueprint.BlueprintBill;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintOperation;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlacement;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintSelection;
import dev.gtnh.factoryautomation.blueprint.BlueprintState;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import tectech.thing.metaTileEntity.hatch.MTEHatchRack;
import tectech.thing.metaTileEntity.multi.MTEQuantumComputer;

/** Blueprint transactions on registered, native GTNH machines; no substitute inventory/parameter implementation. */
public final class QuantumBlueprintAudit {
    private QuantumBlueprintAudit() {}

    public static void run(WorldServer world, Consumer<String> log) throws Exception {
        for (int x = -1; x <= 2; x++) for (int z = -1; z <= 2; z++) world.getChunkProvider().loadChunk(x, z);
        EntityPlayerMP player = FakePlayerFactory.getMinecraft(world);
        player.capabilities.isCreativeMode = false;
        player.setPosition(0.5, 90, 8.5);
        for (int slot = 0; slot < player.inventory.getSizeInventory(); slot++) player.inventory.setInventorySlotContents(slot, null);
        int computerId = id(MTEQuantumComputer.class), rackId = id(MTEHatchRack.class);
        BlockPos origin = new BlockPos(0, 90, 8);
        BaseMetaTileEntity source = place(world, player, origin, computerId);
        BaseMetaTileEntity sourceRack = place(world, player, new BlockPos(1, 90, 8), rackId);
        MTEQuantumComputer computer = (MTEQuantumComputer) source.getMetaTileEntity();
        require(computer.parametrization.trySetParameters(0, 2.75, 1.5), "Native parameter inputs accepted");
        computer.parametrization.getGroup(0).parameterOut[0].set(5500);
        computer.parametrization.getGroup(0).parameterOut[1].set(123456);
        computer.ePowerPass = computer.eSafeVoid = true;
        ItemStack[] modules = {
            ItemList.Circuit_Crystalprocessor.get(1), ItemList.Circuit_Crystalcomputer.get(1),
            ItemList.Circuit_Wetwaresupercomputer.get(1), ItemList.Circuit_Wetwaremainframe.get(1)
        };
        modules[2].setStackDisplayName("Blueprint module NBT check");
        for (int slot = 0; slot < 4; slot++) sourceRack.setInventorySlotContents(slot, modules[slot].copy());

        // Exercise both native reasons for hiding the physical slots, with the same real blueprint pipeline.
        for (int scenario = 0; scenario < 2; scenario++) {
            MTEHatchRack rack = (MTEHatchRack) sourceRack.getMetaTileEntity();
            rack.setHeat(scenario == 0 ? 5000 : 0);
            sourceRack.setActive(scenario == 1);
            require(sourceRack.getSizeInventory() == 0, "Native rack hides inventory before capture");
            BlueprintData.Cell capturedComputer = BlueprintState.capture(world, origin, origin, player);
            BlueprintData.Cell capturedRack = BlueprintState.capture(world, new BlockPos(1, 90, 8), origin, player);
            require(BlueprintState.contents(capturedRack.settings).size() == 4, "All four hidden module slots captured");
            require(!capturedComputer.settings.getCompoundTag("config").hasKey("eParamsOutD"), "Runtime readings excluded");
            BlueprintData data = BlueprintData.decode(new BlueprintData("Quantum blueprint audit", Arrays.asList(capturedComputer, capturedRack)).encode());
            BlockPos target = new BlockPos(scenario * 8, 90, 24);
            BlueprintPlan plan = new BlueprintPlan(player, data, target, 0);
            int supplied = 0;
            for (BlueprintBill.Entry entry : plan.bill.entries) {
                ItemStack stack = entry.item.copy(); stack.stackSize = entry.required;
                player.inventory.setInventorySlotContents(supplied++, stack);
            }
            require(BlueprintPlacement.execute(player, plan).complete, "Survival placement completed");
            BaseMetaTileEntity placed = (BaseMetaTileEntity) world.getTileEntity(target.x, target.y, target.z);
            BaseMetaTileEntity placedRack = (BaseMetaTileEntity) world.getTileEntity(target.x + 1, target.y, target.z);
            require(placed.getMetaTileEntity() instanceof MTEQuantumComputer, "Actual registered quantum computer placed");
            NBTTagCompound settings = BlueprintState.full(placed);
            require(settings.getCompoundTag("eParamsInD").getDouble("0") == 2.75, "Overclock ratio restored");
            require(settings.getCompoundTag("eParamsInD").getDouble("10") == 1.5, "Overvoltage ratio restored");
            require(settings.getBoolean("ePass") && settings.getBoolean("eVoid"), "Player switches restored");
            require(settings.getCompoundTag("eParamsOutD").getDouble("0") == 0 && settings.getCompoundTag("eParamsOutD").getDouble("10") == 0, "Computation/heat readings start fresh");
            require(settings.getInteger("mProgresstime") == 0, "No computation progress cloned");
            require(((MTEHatchRack) placedRack.getMetaTileEntity()).getHeat() == 0 && !placedRack.isActive(), "New rack starts cold and inactive");
            for (int slot = 0; slot < 4; slot++) {
                require(exact(modules[slot], placedRack.getStackInSlot(slot)), "Target module count/NBT/slot restored: " + slot);
                require(exact(modules[slot], sourceRack.getStackInSlot(slot)), "Source module unchanged: " + slot);
                require(count(player, modules[slot]) == 0, "Survival module paid exactly once");
            }
            require(sourceRack.getSizeInventory() == 0 && rack.getHeat() == (scenario == 0 ? 5000 : 0) && sourceRack.isActive() == (scenario == 1), "Capture preserves source heat/active state");
            require(BlueprintState.restored(capturedComputer, BlueprintState.capture(world, target, target, player)), "Native restored configuration passes validation");
            ((MTEHatchRack) placedRack.getMetaTileEntity()).setHeat(5000);
            BlueprintPlan deletion = new BlueprintPlan(player, data, target, 0, new BlueprintSelection(world, data, target, 0), BlueprintOperation.DELETE);
            require(BlueprintPlacement.execute(player, deletion).complete, "Hot copied rack removal completed");
            require(world.isAirBlock(target.x, target.y, target.z) && world.isAirBlock(target.x + 1, target.y, target.z), "Copied blocks removed");
            for (ItemStack module : modules) require(count(player, module) == 1, "Hot rack returns each paid module exactly once");
            for (int slot = 0; slot < player.inventory.getSizeInventory(); slot++) player.inventory.setInventorySlotContents(slot, null);
            log.accept("PASS: real quantum computer ID=" + computerId + ", rack ID=" + rackId + ", source=" + (scenario == 0 ? "heat 5000" : "active") + "; OC=2.75, OV=1.5; four distinct modules retain slots/count/NBT; survival payment and hot-rack removal returns exact.");
        }
        log.accept("PASS: quantum blueprint audit uses native registered tiles and real survival capture/encode/decode/place/delete. It does not test formed-computer production or GUI interaction.");
    }

    private static BaseMetaTileEntity place(WorldServer world, EntityPlayerMP player, BlockPos p, int id) {
        require(world.setBlock(p.x, p.y, p.z, GregTechAPI.sBlockMachines, 0, 3), "Native machine block placed");
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(p.x, p.y, p.z);
        tile.setInitialValuesAsNBT(null, (short) id);
        tile.setFrontFacing(ForgeDirection.NORTH);
        tile.setOwnerUuid(player.getUniqueID()); tile.setOwnerName(player.getCommandSenderName());
        tile.disableWorking();
        return tile;
    }

    private static int id(Class<?> type) {
        for (int id = 1; id < GregTechAPI.METATILEENTITIES.length; id++) if (type.isInstance(GregTechAPI.METATILEENTITIES[id])) return id;
        throw new AssertionError("Machine not registered: " + type.getName());
    }

    private static int count(EntityPlayerMP player, ItemStack wanted) {
        int count = 0;
        for (ItemStack stack : player.inventory.mainInventory) if (BlueprintState.matches(wanted, stack)) count += stack.stackSize;
        return count;
    }

    private static boolean exact(ItemStack expected, ItemStack actual) {
        return actual != null && expected.stackSize == actual.stackSize && BlueprintState.matches(expected, actual);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
