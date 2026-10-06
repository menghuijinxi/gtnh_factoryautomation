package dev.gtnh.factoryautomation.upgrade;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTETransformer;

/** Explicit state adapters, not a list of machine IDs. Unknown subclasses must not inherit an unsafe migration. */
public final class MachineStateAdapter {

    private static final Set<Class<?>> SUPPORTED = new HashSet<>(
        Arrays
            .asList(MTEBasicMachineWithRecipe.class, MTEHatchEnergy.class, MTEHatchDynamo.class, MTETransformer.class));
    private static final String[] BASE_SETTINGS = { "mFacing", "mOwnerName", "mOwnerUuid", "mLockUpgrade", "mColor",
        "mMuffler", "mWorks", "mInputDisabled", "mOutputDisabled", "mStoredEnergy" };
    private static final String[] BASIC_SETTINGS = { "mMainFacing", "mFluidTransfer", "mItemTransfer",
        "mAllowInputFromOutputSide", "mDisableFilter", "mDisableMultiStack" };
    private static final String[] HATCH_SETTINGS = { "texturePage", "textureIndex" };

    private MachineStateAdapter() {}

    public static boolean supports(Class<?> type) {
        return SUPPORTED.contains(type);
    }

    public static void validate(BaseMetaTileEntity base, ItemStack target, EntityPlayerMP player)
        throws UpgradeException {
        IMetaTileEntity old = base.getMetaTileEntity();
        int id = target.getItemDamage();
        IMetaTileEntity next = id > 0 && id < GregTechAPI.METATILEENTITIES.length ? GregTechAPI.METATILEENTITIES[id]
            : null;
        if (old == null || next == null || old.getClass() != next.getClass() || !SUPPORTED.contains(old.getClass())) {
            throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
        }
        NBTTagCompound state = save(base);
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
        if (energy > ((MetaTileEntity) next).maxEUStore()) {
            throw new UpgradeException(UpgradeFailure.ENERGY_CAPACITY);
        }
        if (state.getByte("mOtherUpgrades") != 0 || energy < 0
            || ((MetaTileEntity) old).getProxy() != null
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
        NBTTagCompound migrated = save(base);
        copySettings(original, migrated, BASE_SETTINGS);
        if (prototype.getClass() == MTEBasicMachineWithRecipe.class) {
            copySettings(original, migrated, BASIC_SETTINGS);
        } else if (prototype.getClass() == MTEHatchEnergy.class || prototype.getClass() == MTEHatchDynamo.class) {
            copySettings(original, migrated, HATCH_SETTINGS);
        }
        base.readFromNBT(migrated);
        if (base.getMetaTileID() != id || base.getMetaTileEntity() == null
            || !base.getMetaTileEntity()
                .isFacingValid(base.getFrontFacing())) {
            throw new UpgradeException(UpgradeFailure.PLACEMENT);
        }
        NBTTagCompound actual = save(base);
        verifySettings(original, actual, BASE_SETTINGS);
        if (prototype.getClass() == MTEBasicMachineWithRecipe.class) {
            verifySettings(original, actual, BASIC_SETTINGS);
        } else if (prototype.getClass() == MTEHatchEnergy.class || prototype.getClass() == MTEHatchDynamo.class) {
            verifySettings(original, actual, HATCH_SETTINGS);
        }
        return base;
    }

    private static void copySettings(NBTTagCompound source, NBTTagCompound target, String[] keys) {
        for (String key : keys) {
            if (source.hasKey(key)) target.setTag(
                key,
                source.getTag(key)
                    .copy());
        }
    }

    private static void verifySettings(NBTTagCompound source, NBTTagCompound target, String[] keys)
        throws UpgradeException {
        for (String key : keys) {
            if (source.hasKey(key) && !source.getTag(key)
                .equals(target.getTag(key))) {
                throw new UpgradeException(UpgradeFailure.PLACEMENT);
            }
        }
    }
}
