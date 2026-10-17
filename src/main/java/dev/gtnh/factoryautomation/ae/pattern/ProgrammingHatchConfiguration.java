package dev.gtnh.factoryautomation.ae.pattern;

import java.util.List;

import net.minecraft.item.ItemStack;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/** Read-only optional configuration adapter for ProgrammableHatches 0.2.0p25, including its buffered hatch. */
final class ProgrammingHatchConfiguration {

    private static final String TYPE = "reobf.proghatches.gt.metatileentity.DualInputHatch";

    private ProgrammingHatchConfiguration() {}

    static boolean append(IMetaTileEntity machine, List<ItemStack> configured) {
        Class<?> type = machine.getClass();
        while (type != null && !TYPE.equals(type.getName())) type = type.getSuperclass();
        if (type == null) return true;
        try {
            // Its getSharedItems() is empty. The local inventory includes the main ghost circuit even when
            // allowSelectCircuit() is false (that flag only hides the selector after shared upgrades are installed).
            for (int slot = 0; slot < machine.getSizeInventory(); slot++) {
                ItemStack item = machine.getStackInSlot(slot);
                if (item != null) configured.add(item);
            }
            // Read only the extra circuit settings. getItems()/inventories() enter recipe/ME cache paths, and
            // getDisplayItems() also includes ME stock marks, which do not prove that a catalyst is present.
            Object shared = type.getField("shared")
                .get(machine);
            Object circuits = shared.getClass()
                .getField("circuitInv")
                .get(shared);
            if (!(circuits instanceof List<?>)) throw new ReflectiveOperationException("Unknown circuit inventory");
            for (Object value : (List<?>) circuits) {
                if (value == null) continue;
                if (!(value instanceof ItemStack)) throw new ReflectiveOperationException("Unknown circuit entry");
                configured.add((ItemStack) value);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }
}
