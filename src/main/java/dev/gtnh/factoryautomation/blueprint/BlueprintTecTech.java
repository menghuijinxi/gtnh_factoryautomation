package dev.gtnh.factoryautomation.blueprint;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gtnhintergalactic.tile.multi.elevator.TileEntitySpaceElevator;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleMiner;
import tectech.thing.metaTileEntity.hatch.MTEHatchRack;
import tectech.thing.metaTileEntity.multi.base.TTMultiblockBase;
import tectech.thing.metaTileEntity.multi.base.parameter.CompositeParameter;
import tectech.thing.metaTileEntity.multi.base.parameter.IParametrized;
import tectech.thing.metaTileEntity.multi.base.parameter.Parameter;

/** Native TecTech input settings and rack contents, independent of the rack's transient automation lock. */
final class BlueprintTecTech {

    private static final String[] INPUT_CONFIG = { "eParamsInD", "ePass", "eVoid" };
    private static final String[] MINER_CONFIG = { "isWhitelisted", "whitelist", "filter" };

    private BlueprintTecTech() {}

    static void capture(IMetaTileEntity machine, NBTTagCompound saved, NBTTagCompound config) {
        if (!(machine instanceof TTMultiblockBase)) return;
        captureElevator(machine, saved, config);
        // Input ratios and player switches only. Output readings, heat and in-flight computation are runtime state.
        for (String key : INPUT_CONFIG) if (saved.hasKey(key)) config.setTag(
            key,
            saved.getTag(key)
                .copy());
        if (machine instanceof IParametrized parametrized && saved.hasKey("parameters", 10))
            config.setTag("parameters", parameters(parametrized.getParameters(), saved.getCompoundTag("parameters")));
        // These are ghost filter settings, independent of the module's paid physical inventories.
        if (machine instanceof TileEntityModuleMiner)
            for (String key : MINER_CONFIG) if (saved.hasKey(key)) config.setTag(
                key,
                saved.getTag(key)
                    .copy());
    }

    static void captureElevator(IMetaTileEntity machine, NBTTagCompound saved, NBTTagCompound config) {
        if (machine instanceof TileEntitySpaceElevator && saved.hasKey("isExtensionEnabled"))
            config.setBoolean("isExtensionEnabled", saved.getBoolean("isExtensionEnabled"));
    }

    private static NBTTagCompound parameters(Iterable<Parameter<?, ?>> parameters, NBTTagCompound saved) {
        NBTTagCompound result = new NBTTagCompound();
        for (Parameter<?, ?> parameter : parameters) {
            String key = parameter.getNbtKey();
            // Native GUI visibility distinguishes player inputs from readings such as the miner's scan cursor.
            if (!parameter.shouldShowInGui() || !saved.hasKey(key)) continue;
            if (parameter instanceof CompositeParameter composite)
                result.setTag(key, parameters(composite.getValue(), saved.getCompoundTag(key)));
            else result.setTag(
                key,
                saved.getTag(key)
                    .copy());
        }
        return result;
    }

    static boolean restored(NBTTagCompound expected, NBTTagCompound actual) {
        NBTTagCompound wanted = expected.getCompoundTag("config"), current = actual.getCompoundTag("config");
        if (wanted.hasKey("isExtensionEnabled") && (!current.hasKey("isExtensionEnabled")
            || wanted.getBoolean("isExtensionEnabled") != current.getBoolean("isExtensionEnabled"))) return false;
        for (String key : INPUT_CONFIG) if (wanted.hasKey(key) && !wanted.getTag(key)
            .equals(current.getTag(key))) return false;
        if (wanted.hasKey("parameters") && !wanted.getTag("parameters")
            .equals(current.getTag("parameters"))) return false;
        for (String key : MINER_CONFIG) if (wanted.hasKey(key) && !wanted.getTag(key)
            .equals(current.getTag(key))) return false;
        return true;
    }

    static IInventory rackInventory(Object host) {
        if (!(host instanceof BaseMetaTileEntity base) || !(base.getMetaTileEntity() instanceof MTEHatchRack rack))
            return null;
        return new RackInventory(base, rack);
    }

    /** Used only by the blueprint's capture/payment/restore transaction, never exposed to automation. */
    private static final class RackInventory implements IInventory {

        private final BaseMetaTileEntity base;
        private final MTEHatchRack rack;

        private RackInventory(BaseMetaTileEntity base, MTEHatchRack rack) {
            this.base = base;
            this.rack = rack;
        }

        @Override
        public int getSizeInventory() {
            // Native getSizeInventory returns zero while active or above 2000 heat, although all four slots exist.
            return rack.mInventory.length;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return base.getStackInSlot(slot);
        }

        @Override
        public ItemStack decrStackSize(int slot, int amount) {
            return base.decrStackSize(slot, amount);
        }

        @Override
        public ItemStack getStackInSlotOnClosing(int slot) {
            return base.getStackInSlotOnClosing(slot);
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack stack) {
            base.setInventorySlotContents(slot, stack);
        }

        @Override
        public String getInventoryName() {
            return base.getInventoryName();
        }

        @Override
        public boolean hasCustomInventoryName() {
            return base.hasCustomInventoryName();
        }

        @Override
        public int getInventoryStackLimit() {
            return base.getInventoryStackLimit();
        }

        @Override
        public void markDirty() {
            base.markDirty();
        }

        @Override
        public boolean isUseableByPlayer(EntityPlayer player) {
            return base.isUseableByPlayer(player);
        }

        @Override
        public void openInventory() {
            base.openInventory();
        }

        @Override
        public void closeInventory() {
            base.closeInventory();
        }

        @Override
        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return base.isItemValidForSlot(slot, stack);
        }
    }
}
