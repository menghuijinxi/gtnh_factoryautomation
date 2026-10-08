package dev.gtnh.factoryautomation.upgrade;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTETransformer;
import gregtech.api.metatileentity.implementations.MTEWirelessEnergy;
import gregtech.common.misc.WirelessNetworkManager;
import tectech.thing.metaTileEntity.hatch.MTEHatchWirelessMulti;

/** Explicit state adapters, not a list of machine IDs. Unknown subclasses must not inherit an unsafe migration. */
public final class MachineStateAdapter {

    private static final Map<Class<?>, MachineStateMigration.Profile> PROFILES = new HashMap<>();

    static {
        PROFILES.put(MTEBasicMachineWithRecipe.class, MachineStateMigration.Profile.BASIC);
        PROFILES.put(MTEHatchEnergy.class, MachineStateMigration.Profile.HATCH);
        PROFILES.put(MTEHatchDynamo.class, MachineStateMigration.Profile.HATCH);
        PROFILES.put(MTETransformer.class, MachineStateMigration.Profile.BASE);
        PROFILES.put(MTEWirelessEnergy.class, MachineStateMigration.Profile.HATCH);
        PROFILES.put(MTEHatchWirelessMulti.class, MachineStateMigration.Profile.WIRELESS_MULTI);
    }

    private MachineStateAdapter() {}

    public static boolean supports(Class<?> type) {
        return profile(type) != null;
    }

    private static MachineStateMigration.Profile profile(Class<?> type) {
        if (type == null) return null;
        MachineStateMigration.Profile profile = PROFILES.get(type);
        if (profile != null) return profile;
        Class<?> parent = type.getSuperclass();
        if (parent != null && WirelessHatchFamily.supportsMulti(type.getName(), parent.getName())) {
            return MachineStateMigration.Profile.WIRELESS_MULTI;
        }
        return null;
    }

    public static void validate(BaseMetaTileEntity base, ItemStack target, EntityPlayerMP player)
        throws UpgradeException {
        IMetaTileEntity old = base.getMetaTileEntity();
        int id = target.getItemDamage();
        IMetaTileEntity next = id > 0 && id < GregTechAPI.METATILEENTITIES.length ? GregTechAPI.METATILEENTITIES[id]
            : null;
        MachineStateMigration.Profile profile = old == null ? null : profile(old.getClass());
        // The reviewed NHU receiver inherits GT's saved state; its matching amperage may cross
        // to/from the native UXV model. Every other profile still requires the exact same class.
        if (old == null || next == null
            || profile == null
            || profile != profile(next.getClass())
            || old.getClass() != next.getClass() && profile != MachineStateMigration.Profile.WIRELESS_MULTI) {
            throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
        }
        NBTTagCompound state = save(base);
        boolean wireless = old.getClass() == MTEWirelessEnergy.class
            || profile == MachineStateMigration.Profile.WIRELESS_MULTI;
        if (wireless) WirelessHatchState.validateOwner(state.getString("mOwnerUuid"), base.getOwnerUuid());
        if (state.getBoolean("mLockUpgrade") && !player.getUniqueID()
            .equals(base.getOwnerUuid())) {
            throw new UpgradeException(UpgradeFailure.PERMISSION);
        }
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (base.hasCoverAtSide(side)) throw new UpgradeException(UpgradeFailure.COVERS);
        }
        for (ItemStack stack : old.getRealInventory()) {
            if (stack != null) throw new UpgradeException(UpgradeFailure.INVENTORY);
        }
        if (state.getLong("mStoredSteam") != 0 || state.hasKey("mFluid")
            || state.hasKey("mFluidOut")
            || state.hasKey("mOutputFluid")) throw new UpgradeException(UpgradeFailure.FLUID);
        if (state.getBoolean("mActive") || state.getInteger("mMaxProgresstime") != 0
            || state.getInteger("mProgresstime") != 0) throw new UpgradeException(UpgradeFailure.BUSY);
        if (old instanceof MTEBasicMachine) {
            for (ItemStack output : ((MTEBasicMachine) old).mOutputItems) {
                if (output != null) throw new UpgradeException(UpgradeFailure.INVENTORY);
            }
        }
        long energy = state.getLong("mStoredEnergy");
        int targetAmperes = 0;
        if (profile == MachineStateMigration.Profile.WIRELESS_MULTI) {
            MTEHatchWirelessMulti oldHatch = (MTEHatchWirelessMulti) old;
            MTEHatchWirelessMulti nextHatch = (MTEHatchWirelessMulti) next;
            int amperes = oldHatch.getAmperes();
            WirelessHatchState.validateAmperage(amperes, oldHatch.maxAmperes, nextHatch.maxAmperes);
            int savedAmperes = state.hasKey("amperes") ? state.getInteger("amperes") : oldHatch.maxAmperes;
            if (savedAmperes != amperes) throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
            if (nextHatch.actualTicksBetweenEnergyAddition <= 0) {
                throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
            }
            targetAmperes = amperes;
        }
        // Replacing a machine may discard excess local EU; this is not a prerequisite to discharge it.
        MachineStateMigration.retainedEnergy(energy, targetCapacity(next, targetAmperes));
        if (state.getByte("mOtherUpgrades") != 0 || ((MetaTileEntity) old).getProxy() != null
            || !old.isFacingValid(base.getFrontFacing())) {
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
    }

    public static NBTTagCompound save(TileEntity tile) {
        NBTTagCompound state = new NBTTagCompound();
        tile.writeToNBT(state);
        return state;
    }

    public static TileEntity create(World world, BlockPos p, ItemStack target, NBTTagCompound original)
        throws UpgradeException {
        int id = target.getItemDamage();
        IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[id];
        TileEntity tile = GregTechAPI.sBlockMachines.createTileEntity(world, prototype.getTileEntityBaseType());
        if (!(tile instanceof BaseMetaTileEntity)) throw new UpgradeException(UpgradeFailure.PLACEMENT);
        BaseMetaTileEntity base = (BaseMetaTileEntity) tile;
        base.setWorldObj(world);
        base.xCoord = p.x;
        base.yCoord = p.y;
        base.zCoord = p.z;
        base.setInitialValuesAsNBT(null, (short) id);
        // Basic initDefaultModes would overwrite facing/filter choices. All of its saved choices
        // are migrated below instead; other reviewed adapters have no additional default modes.
        // Begin with the NEW machine's defaults, then copy only reviewed, compatible settings.
        MachineStateMigration.Profile profile = profile(prototype.getClass());
        if (profile == null) throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
        int targetAmperes = profile == MachineStateMigration.Profile.WIRELESS_MULTI
            ? original.hasKey("amperes") ? original.getInteger("amperes")
                : ((MTEHatchWirelessMulti) prototype).maxAmperes
            : 0;
        NBTTagCompound migrated = MachineStateMigration
            .migrate(original, save(base), profile, targetCapacity(prototype, targetAmperes));
        base.readFromNBT(migrated);
        if (base.getMetaTileID() != id || base.getMetaTileEntity() == null
            || base.getMetaTileEntity()
                .getClass() != prototype.getClass()
            || !base.getMetaTileEntity()
                .isFacingValid(base.getFrontFacing())) {
            throw new UpgradeException(UpgradeFailure.PLACEMENT);
        }
        NBTTagCompound actual = save(base);
        // Compare with the planned capped EU, while every other setting still matches the source.
        MachineStateMigration.verify(migrated, actual, profile);
        if (profile == MachineStateMigration.Profile.WIRELESS_MULTI) {
            MTEHatchWirelessMulti hatch = (MTEHatchWirelessMulti) base.getMetaTileEntity();
            int amperes = original.hasKey("amperes") ? original.getInteger("amperes") : hatch.maxAmperes;
            if (hatch.getAmperes() != amperes || hatch.maxAmperes != ((MTEHatchWirelessMulti) prototype).maxAmperes) {
                throw new UpgradeException(UpgradeFailure.PLACEMENT);
            }
        }
        if (prototype.getClass() == MTEWirelessEnergy.class
            || profile == MachineStateMigration.Profile.WIRELESS_MULTI) {
            WirelessHatchState.validateOwner(actual.getString("mOwnerUuid"), base.getOwnerUuid());
        }
        long actualEnergy = actual.getLong("mStoredEnergy");
        if (MachineStateMigration.retainedEnergy(actualEnergy, ((MetaTileEntity) base.getMetaTileEntity()).maxEUStore())
            != actualEnergy) throw new UpgradeException(UpgradeFailure.PLACEMENT);
        // GT's normal first tick restores the wireless owner cache and registers the new hatch.
        // Never fetch energy or register an unplaced tile while validating a transaction.
        return base;
    }

    private static long targetCapacity(IMetaTileEntity target, int amperes) throws UpgradeException {
        if (profile(target.getClass()) == MachineStateMigration.Profile.WIRELESS_MULTI) {
            MTEHatchWirelessMulti hatch = (MTEHatchWirelessMulti) target;
            if (hatch.mTier < 0 || hatch.mTier >= GTValues.V.length) {
                throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
            }
            return WirelessHatchState
                .capacity(WirelessNetworkManager.totalStorage(GTValues.V[hatch.mTier]), hatch.overflowDivisor, amperes);
        }
        return ((MetaTileEntity) target).maxEUStore();
    }
}
