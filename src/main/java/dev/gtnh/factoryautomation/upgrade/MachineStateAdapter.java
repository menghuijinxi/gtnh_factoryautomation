package dev.gtnh.factoryautomation.upgrade;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import dev.gtnh.factoryautomation.item.ToolSettings;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchMuffler;
import gregtech.api.metatileentity.implementations.MTETransformer;
import gregtech.api.metatileentity.implementations.MTEWirelessEnergy;
import gregtech.common.misc.WirelessNetworkManager;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchMufflerAdvanced;
import tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti;
import tectech.thing.metaTileEntity.hatch.MTEHatchEnergyTunnel;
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
        PROFILES.put(MTEHatchEnergyMulti.class, MachineStateMigration.Profile.ENERGY_MULTI);
        PROFILES.put(MTEHatchEnergyTunnel.class, MachineStateMigration.Profile.LASER);
        PROFILES.put(MTEHatchMuffler.class, MachineStateMigration.Profile.MUFFLER);
        PROFILES.put(MTEHatchMufflerAdvanced.class, MachineStateMigration.Profile.MUFFLER);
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
        boolean energyPair = old != null && next != null
            && EnergyHatchFamily.canMigrate(energyKind(old).orElse(null), energyKind(next).orElse(null));
        if (energyPair && !energyKind(old).equals(energyKind(next))
            && ToolSettings.read(player.getHeldItem())
                .energyAxis() != EnergyUpgradeAxis.CONNECTION)
            throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
        // Only reviewed receivers can cross implementation and wired/wireless connection boundaries.
        if (old == null || next == null
            || profile == null
            || profile(next.getClass()) == null
            || !energyPair && (profile != profile(next.getClass()) || old.getClass() != next.getClass())) {
            throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
        }
        NBTTagCompound state = save(base);
        boolean wireless = energyKind(old).orElse(null) == EnergyHatchFamily.Kind.WIRELESS
            || energyKind(next).orElse(null) == EnergyHatchFamily.Kind.WIRELESS;
        if (wireless) WirelessHatchState.validateOwner(state.getString("mOwnerUuid"), base.getOwnerUuid());
        if (state.getBoolean("mLockUpgrade") && !player.getUniqueID()
            .equals(base.getOwnerUuid())) {
            throw new UpgradeException(UpgradeFailure.PERMISSION);
        }
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (base.hasCoverAtSide(side)) throw new UpgradeException(UpgradeFailure.COVERS);
        }
        if (profile == MachineStateMigration.Profile.MUFFLER) {
            validateMufflerInventory(old, next);
        } else {
            for (ItemStack stack : old.getRealInventory()) {
                if (stack != null) throw new UpgradeException(UpgradeFailure.INVENTORY);
            }
        }
        if (state.getLong("mStoredSteam") != 0 || state.hasKey("mFluid")
            || state.hasKey("mFluidOut")
            || state.hasKey("mOutputFluid")) throw new UpgradeException(UpgradeFailure.FLUID);
        // A muffler's active bit is the controller's exhaust/particle signal, not a running recipe.
        if (profile != MachineStateMigration.Profile.MUFFLER && state.getBoolean("mActive")
            || state.getInteger("mMaxProgresstime") != 0
            || state.getInteger("mProgresstime") != 0) throw new UpgradeException(UpgradeFailure.BUSY);
        if (old instanceof MTEBasicMachine) {
            for (ItemStack output : ((MTEBasicMachine) old).mOutputItems) {
                if (output != null) throw new UpgradeException(UpgradeFailure.INVENTORY);
            }
        }
        long energy = state.getLong("mStoredEnergy");
        int targetAmperes = energyPair ? plannedAmperes(old, next, state) : 0;
        if (energyPair && old instanceof MTEHatchEnergyMulti) {
            int savedAmperes = state.hasKey("amperes") ? state.getInteger("amperes") : ratedAmperes(old);
            if (savedAmperes != ((MTEHatchEnergyMulti) old).getAmperes())
                throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        }
        // Replacing a machine may discard excess local EU; this is not a prerequisite to discharge it.
        MachineStateMigration.retainedEnergy(energy, targetCapacity(next, targetAmperes), profile);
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
        int oldId = original.getInteger("mID");
        IMetaTileEntity oldPrototype = oldId > 0 && oldId < GregTechAPI.METATILEENTITIES.length
            ? GregTechAPI.METATILEENTITIES[oldId]
            : null;
        boolean energy = energyKind(prototype).isPresent();
        int targetAmperes = energy ? plannedAmperes(oldPrototype, prototype, original) : 0;
        NBTTagCompound migrated = MachineStateMigration
            .migrate(original, save(base), profile, targetCapacity(prototype, targetAmperes));
        if (energy) EnergyHatchState.writeAmperes(
            migrated,
            targetAmperes,
            ratedAmperes(prototype),
            MachineStateMigration.configuredAmperes(profile));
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
        if (energy && base.getMetaTileEntity() instanceof MTEHatchEnergyMulti) {
            MTEHatchEnergyMulti hatch = (MTEHatchEnergyMulti) base.getMetaTileEntity();
            if (hatch.getAmperes() != targetAmperes || hatch.maxAmperes != ratedAmperes(prototype)) {
                throw new UpgradeException(UpgradeFailure.PLACEMENT);
            }
        }
        if (prototype.getClass() == MTEWirelessEnergy.class
            || profile == MachineStateMigration.Profile.WIRELESS_MULTI) {
            WirelessHatchState.validateOwner(actual.getString("mOwnerUuid"), base.getOwnerUuid());
        }
        long actualEnergy = actual.getLong("mStoredEnergy");
        if (MachineStateMigration
            .retainedEnergy(actualEnergy, ((MetaTileEntity) base.getMetaTileEntity()).maxEUStore(), profile)
            != actualEnergy) throw new UpgradeException(UpgradeFailure.PLACEMENT);
        // GT's normal first tick restores the wireless owner cache and registers the new hatch.
        // Never fetch energy or register an unplaced tile while validating a transaction.
        return base;
    }

    private static void validateMufflerInventory(IMetaTileEntity old, IMetaTileEntity next) throws UpgradeException {
        ItemStack[] inventory = old.getRealInventory();
        if (inventory.length != next.getRealInventory().length) throw new UpgradeException(UpgradeFailure.INVENTORY);
        for (int slot = 0; slot < inventory.length; slot++) {
            ItemStack stack = inventory[slot];
            if (stack == null) continue;
            // Advanced mufflers have exactly one reviewed filter slot; preserve its complete NBT and wear.
            if (slot != 0 || !(next instanceof MTEHatchMufflerAdvanced)
                || stack.stackSize <= 0
                || !((MTEHatchMufflerAdvanced) next).isAirFilter(stack))
                throw new UpgradeException(UpgradeFailure.INVENTORY);
        }
    }

    private static long targetCapacity(IMetaTileEntity target, int amperes) throws UpgradeException {
        if (target instanceof MTEHatchEnergyMulti) {
            MTEHatchEnergyMulti hatch = (MTEHatchEnergyMulti) target;
            if (hatch.mTier < 0 || hatch.mTier >= GTValues.V.length || amperes <= 0)
                throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
            if (profile(target.getClass()) == MachineStateMigration.Profile.LASER)
                return EnergyHatchState.laserCapacity(GTValues.V[hatch.mTier], amperes);
            if (profile(target.getClass()) == MachineStateMigration.Profile.ENERGY_MULTI)
                return EnergyHatchState.wiredCapacity(GTValues.V[hatch.mTier], amperes);
        }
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

    private static Optional<EnergyHatchFamily.Kind> energyKind(IMetaTileEntity target) {
        return target == null ? Optional.empty()
            : EnergyHatchFamily.kind(
                target.getClass()
                    .getName(),
                target.getClass()
                    .getSuperclass()
                    .getName());
    }

    private static int ratedAmperes(IMetaTileEntity target) {
        return target instanceof MTEHatchEnergyMulti ? ((MTEHatchEnergyMulti) target).maxAmperes
            : (int) ((MetaTileEntity) target).maxAmperesIn();
    }

    private static int plannedAmperes(IMetaTileEntity old, IMetaTileEntity target, NBTTagCompound original)
        throws UpgradeException {
        if (!EnergyHatchFamily.canMigrate(energyKind(old).orElse(null), energyKind(target).orElse(null)))
            throw new UpgradeException(UpgradeFailure.MACHINE_ADAPTER);
        int oldMaximum = ratedAmperes(old);
        int configured = original.hasKey("amperes") ? original.getInteger("amperes") : oldMaximum;
        int planned = EnergyHatchState.targetAmperes(configured, oldMaximum, ratedAmperes(target));
        if (!MachineStateMigration.configuredAmperes(profile(target.getClass()))) planned = ratedAmperes(target);
        if (target instanceof MTEHatchWirelessMulti
            && ((MTEHatchWirelessMulti) target).actualTicksBetweenEnergyAddition <= 0)
            throw new UpgradeException(UpgradeFailure.SPECIAL_STATE);
        return planned;
    }
}
