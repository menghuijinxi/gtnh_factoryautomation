package dev.gtnh.research;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import dev.gtnh.factoryautomation.blueprint.BlueprintCapture;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintFailure;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlacementTest;
import dev.gtnh.factoryautomation.blueprint.BlueprintState;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.structure.error.StructureError;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleAssembler.TileEntityModuleAssemblerT1;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleBase;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModuleMiner.TileEntityModuleMinerT1;
import gtnhintergalactic.tile.multi.elevatormodules.TileEntityModulePump.TileEntityModulePumpT1;
import tectech.thing.metaTileEntity.multi.base.parameter.IParametrized;
import tectech.thing.metaTileEntity.multi.base.parameter.IntegerParameter;

/** Research only: native GT classes and existing in-memory blueprint fixture; no game instance is opened. */
public final class ElevatorBlueprintAudit {
    private static Field field(Class<?> type, String name) throws Exception {
        for (Class<?> cursor = type; cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Field singleton = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        return type.cast(((sun.misc.Unsafe) singleton.get(null)).allocateInstance(type));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static AuditTile attach(World world, BlockPos position, Block machine, MetaTileEntity meta) throws Exception {
        AuditTile tile = allocate(AuditTile.class);
        tile.setMetaTileID((short) 1900);
        field(BaseMetaTileEntity.class, "mMetaTileEntity").set(tile, meta);
        meta.setBaseMetaTileEntity(tile);
        world.setBlock(position.x, position.y, position.z, machine, 0, 2);
        world.setTileEntity(position.x, position.y, position.z, tile);
        return tile;
    }

    public static void main(String[] args) throws Exception {
        Thread.currentThread().setName("Server thread");
        BlueprintPlacementTest.setup();
        Block previousMachines = GregTechAPI.sBlockMachines;
        Block previousCasings = GregTechAPI.sBlockCasingsSE;
        Block previousCable = GregTechAPI.sSpaceElevatorCable;
        Object previousHint = field(com.gtnewhorizon.structurelib.StructureLib.class, "blockHint").get(null);
        try {
            Class<?> fixtureType = Class.forName(BlueprintPlacementTest.class.getName() + "$Fixture");
            Constructor<?> fixtureConstructor = fixtureType.getDeclaredConstructor();
            fixtureConstructor.setAccessible(true);
            Object fixture = fixtureConstructor.newInstance();
            World world = (World) field(fixtureType, "world").get(fixture);
            EntityPlayerMP player = (EntityPlayerMP) field(fixtureType, "player").get(fixture);
            Block casing = (Block) field(BlueprintPlacementTest.class, "casing").get(null);
            Block machine = (Block) field(BlueprintPlacementTest.class, "other").get(null);
            GregTechAPI.sBlockMachines = machine;
            GregTechAPI.sBlockCasingsSE = casing;
            field(com.gtnewhorizon.structurelib.StructureLib.class, "blockHint").set(null, casing);
            TileEntityModuleBase[] modules = {
                new AuditAssembler(), new TileEntityModuleMinerT1("audit_miner"), new TileEntityModulePumpT1("audit_pump")
            };
            BlockPos origin = new BlockPos(20, 80, 20);
            for (TileEntityModuleBase module : modules) {
                AuditTile tile = allocate(AuditTile.class);
                tile.setMetaTileID((short) 1900);
                field(BaseMetaTileEntity.class, "mMetaTileEntity").set(tile, module);
                module.setBaseMetaTileEntity(tile);
                List<BlockPos> shell = new ArrayList<>();
                module.getStructureDefinition().iterate("main", world, module.getExtendedFacing(),
                    origin.x, origin.y, origin.z, 0, 1, 0,
                    com.gtnewhorizon.structurelib.structure.IStructureWalker.ignoreBlockUnloaded(
                        (element, walkedWorld, x, y, z, a, b, c) -> {
                            walkedWorld.setBlock(x, y, z, casing, 0, 2);
                            shell.add(new BlockPos(x, y, z));
                            return true;
                        }));
                world.setBlock(origin.x, origin.y, origin.z, machine, 0, 2);
                world.setTileEntity(origin.x, origin.y, origin.z, tile);
                if (module instanceof AuditAssembler) {
                    attach(world, shell.get(0), machine, new MTEHatchInputBus("audit_input", 1, new String[0], null));
                    attach(world, shell.get(1), machine, new MTEHatchOutputBus("audit_output", 1, new String[0], null));
                }
                ((IntegerParameter) ((IParametrized) module).getParameters().get(0)).setValue(2);
                if (module instanceof TileEntityModuleMinerT1) {
                    TileEntityModuleMinerT1 miner = (TileEntityModuleMinerT1) module;
                    miner.isWhitelisted = true;
                    miner.filterInventory.setStackInSlot(0, new ItemStack(casing));
                }
                NBTTagCompound nativeSave = new NBTTagCompound();
                module.saveNBTData(nativeSave);
                BlueprintData.Cell captured = BlueprintState.capture(world, origin, origin, player);
                NBTTagCompound config = captured.settings.getCompoundTag("config");
                require(nativeSave.hasKey("parameters"), "Native module must save modern parameters");
                require(config.hasKey("parameters"), "Blueprint must preserve modern player parameters");
                require(!config.getCompoundTag("parameters").hasKey("cycleDistance"), "Blueprint must omit the scan cursor");
                System.out.println("PARAMETERS " + module.getClass().getSimpleName()
                    + " native=" + nativeSave.getCompoundTag("parameters")
                    + " blueprintHasModernParameters=" + config.hasKey("parameters"));
                if (module instanceof TileEntityModuleMinerT1) {
                    require(nativeSave.hasKey("whitelist") && nativeSave.hasKey("filter")
                        && nativeSave.getBoolean("isWhitelisted"), "Native miner filter keys");
                    require(config.hasKey("whitelist") && config.hasKey("filter")
                        && config.getBoolean("isWhitelisted"), "Blueprint must preserve miner filters");
                    System.out.println("FILTER miner native whitelist/filter/isWhitelisted preserved");
                }
                if (module instanceof AuditAssembler) {
                    BlueprintData data = BlueprintCapture.machine(player, origin);
                    require(data.cells.size() == 10, "Module capture should include controller plus nine shell/hatch cells");
                    require(!module.isConnected(), "Detached module must remain detached during capture");
                    System.out.println("GEOMETRY native assembler capture cells=" + data.cells.size() + " connected=" + module.isConnected());
                }
                TileEntityModuleBase restored = (TileEntityModuleBase) module.newMetaEntity(tile);
                restored.setBaseMetaTileEntity(tile);
                // BlueprintState.apply merges the captured config over the destination's native save.
                NBTTagCompound merged = new NBTTagCompound();
                restored.saveNBTData(merged);
                for (Object key : config.func_150296_c()) {
                    String name = (String) key;
                    merged.setTag(name, config.getTag(name).copy());
                }
                restored.loadNBTData(merged);
                NBTTagCompound after = new NBTTagCompound();
                restored.saveNBTData(after);
                NBTTagCompound beforeParameters = nativeSave.getCompoundTag("parameters");
                NBTTagCompound afterParameters = after.getCompoundTag("parameters");
                beforeParameters.removeTag("cycleDistance");
                afterParameters.removeTag("cycleDistance");
                require(beforeParameters.equals(afterParameters), "Native player parameters must survive restoration");
                if (restored instanceof TileEntityModuleMinerT1) {
                    TileEntityModuleMinerT1 miner = (TileEntityModuleMinerT1) restored;
                    require(miner.isWhitelisted && miner.filterInventory.getStackInSlot(0) != null,
                        "Restored miner must retain whitelist mode and the configured filter");
                    System.out.println("RESTORE_FILTER miner whitelist=true configuredSlotEmpty=false");
                }
                System.out.println("RESTORE " + module.getClass().getSimpleName() + " parameters=" + after.getCompoundTag("parameters"));
            }
            TileEntity cable = (TileEntity) allocate(Class.forName("gtnhintergalactic.tile.TileEntitySpaceElevatorCable"));
            GregTechAPI.sSpaceElevatorCable = casing;
            world.setBlock(origin.x, origin.y, origin.z, casing, 0, 2);
            world.setTileEntity(origin.x, origin.y, origin.z, cable);
            field(cable.getClass(), "currentHeight").setFloat(cable, 123f);
            BlueprintData.Cell cableCell = BlueprintState.capture(world, origin, origin, player);
            require("elevatorCable".equals(cableCell.settings.getString("adapter")), "Native cable must be supported");
            NBTTagCompound cableSettings = (NBTTagCompound) cableCell.settings.copy();
            cableSettings.removeTag("inventories");
            require(cableSettings.func_150296_c().size() == 1, "Cable runtime must not enter the blueprint");
            GregTechAPI.sSpaceElevatorCable = machine;
            try {
                BlueprintState.capture(world, origin, origin, player);
                throw new AssertionError("Cable adapter must reject a mismatched block identity");
            } catch (BlueprintFailure rejected) {
                require(rejected.details().getString("reason").endsWith("reason.tile"), "Unknown cable tile failure reason");
                System.out.println("CABLE mismatched block rejected=" + rejected.details().getString("reason"));
            }
            System.out.println("PASS: native modules preserved; cable accepted without runtime, mismatched block rejected");
        } finally {
            GregTechAPI.sBlockMachines = previousMachines;
            GregTechAPI.sBlockCasingsSE = previousCasings;
            GregTechAPI.sSpaceElevatorCable = previousCable;
            field(com.gtnewhorizon.structurelib.StructureLib.class, "blockHint").set(null, previousHint);
            BlueprintPlacementTest.cleanup();
        }
    }

    public static final class AuditAssembler extends TileEntityModuleAssemblerT1 {
        public AuditAssembler() { super("audit_assembler"); }

        @Override
        public boolean checkStructure(boolean force, IGregTechTileEntity tile) {
            // Plain JVM does not run Mixins. Wrap the one native module check with the same capture callbacks.
            List<StructureError> errors = new ArrayList<>();
            BlueprintCapture.begin(this, "main", 0, 1, 0, errors);
            checkMachine(tile, null, errors);
            BlueprintCapture.finish(this, errors.isEmpty());
            return errors.isEmpty();
        }
    }

    public static final class AuditTile extends BaseMetaTileEntity {
        @Override public boolean privateAccess() { return false; }
        @Override public int getSizeInventory() { return 0; }
        @Override public ItemStack getCoverItemAtSide(ForgeDirection side) { return null; }
        @Override public ForgeDirection getFrontFacing() { return ForgeDirection.NORTH; }
        @Override public void writeToNBT(NBTTagCompound tag) { getMetaTileEntity().saveNBTData(tag); }
    }
}
