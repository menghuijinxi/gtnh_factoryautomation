package dev.gtnh.factoryautomation.assembly;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.ICasingTextureProvider;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEExtendedPowerMultiBlockBase;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrors;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;

/** Hollow 3x3x3 material custodian, using existing steel casings and our two specialized attachments. */
public final class AssemblyDispatchController extends MTEExtendedPowerMultiBlockBase<AssemblyDispatchController>
    implements ISurvivalConstructable, ICasingTextureProvider {

    private static IStructureDefinition<AssemblyDispatchController> structure;
    private final List<AssemblyPatternInput> sources = new ArrayList<>();
    private AssemblyDispatchPort port;
    private int casings;
    private UUID identity = UUID.randomUUID();

    public AssemblyDispatchController(int id, String name, String displayName) {
        super(id, name, displayName);
    }

    public AssemblyDispatchController(String name) {
        super(name);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new AssemblyDispatchController(mName);
    }

    public UUID identity() {
        return identity;
    }

    public AssemblyDispatchPort port() {
        return port;
    }

    public List<AssemblyPatternInput> sources() {
        return new ArrayList<>(sources);
    }

    public boolean operational() {
        return mMachine && getBaseMetaTileEntity() != null
            && getBaseMetaTileEntity().isAllowedToWork()
            && port != null
            && AssemblyRuntime.online(port)
            && !sources.isEmpty();
    }

    public boolean loaded() {
        return getBaseMetaTileEntity() != null
            && dev.gtnh.factoryautomation.ae.wireless.WirelessRuntime
                .loaded((net.minecraft.tileentity.TileEntity) getBaseMetaTileEntity())
            && getBaseMetaTileEntity().getMetaTileEntity() == this;
    }

    public boolean addDispatchPart(IGregTechTileEntity base, int texture) {
        if (base == null) return false;
        if (base.getMetaTileEntity() instanceof AssemblyPatternInput input) {
            input.updateTexture(texture);
            input.attach(this);
            sources.add(input);
            return true;
        }
        if (base.getMetaTileEntity() instanceof AssemblyDispatchPort output && port == null) {
            output.updateTexture(texture);
            port = output;
            return true;
        }
        return false;
    }

    @Override
    public IStructureDefinition<AssemblyDispatchController> getStructureDefinition() {
        if (structure == null) structure = StructureDefinition.<AssemblyDispatchController>builder()
            .addShape(
                "main",
                transpose(new String[][] { { "CCC", "CCC", "CCC" }, { "C~C", "C-C", "CCC" }, { "CCC", "CCC", "CCC" } }))
            .addElement(
                'C',
                ofChain(
                    GTStructureUtility.ofHatchAdder(AssemblyDispatchController::addDispatchPart, 16, 1),
                    onElementPass(c -> c.casings++, ofBlock(GregTechAPI.sBlockCasings2, 0))))
            .build();
        return structure;
    }

    @Override
    public void clearHatches() {
        for (AssemblyPatternInput source : sources) if (source.controller() == this) source.attach(null);
        sources.clear();
        port = null;
        super.clearHatches();
    }

    @Override
    public void checkMachine(IGregTechTileEntity base, ItemStack stack, List<StructureError> errors) {
        casings = 0;
        if (!checkPiece("main", 1, 1, 0, errors)) return;
        checkCasingMin(errors, casings, 8);
        if (sources.isEmpty() || port == null)
            errors.add((StructureError) (Object) StructureErrors.of("factoryautomation.assembly.missing_parts"));
    }

    @Override
    public void onFirstTick(IGregTechTileEntity base) {
        super.onFirstTick(base);
        if (base.isServerSide()) AssemblyRuntime.register(this);
    }

    @Override
    public void onPostTick(IGregTechTileEntity base, long tick) {
        super.onPostTick(base, tick);
        if (base.isServerSide()) base.setActive(operational());
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        return CheckRecipeResultRegistry.NO_RECIPE;
    }

    @Override
    public void checkMaintenance() {
        mWrench = mScrewdriver = mSoftMallet = mHardHammer = mSolderingTool = mCrowbar = true;
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        return new MultiblockTooltipBuilder()
            .addMachineType(
                net.minecraft.util.StatCollector
                    .translateToLocal("gt.blockmachines.factoryautomation.assembly_controller.name"))
            .addInfo(net.minecraft.util.StatCollector.translateToLocal("factoryautomation.assembly.controller_hint"))
            .beginStructureBlock(3, 3, 3, true)
            .addController(
                net.minecraft.util.StatCollector.translateToLocal("gt.mbtt.structure.front_center_2nd_layer"))
            .addCasing("8+", gregtech.api.casing.Casings.SolidSteelMachineCasing.getLocalizedName(), false)
            .addInputBus(
                "1+",
                net.minecraft.util.StatCollector
                    .translateToLocal("gt.blockmachines.factoryautomation.assembly_pattern_input.name"),
                1)
            .addOutputBus(
                "1",
                net.minecraft.util.StatCollector
                    .translateToLocal("gt.blockmachines.factoryautomation.assembly_dispatch_port.name"),
                1)
            .addAir(net.minecraft.util.StatCollector.translateToLocal("gt.mbtt.structure.interior"))
            .toolTipFinisher();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity base, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        return Textures.BlockIcons.createTextureWithCasing(
            this,
            side,
            facing,
            active,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE_GLOW,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE_ACTIVE,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE_ACTIVE_GLOW);
    }

    @Override
    public ITexture getCasingTexture() {
        return Textures.BlockIcons.casingTexturePages[0][16];
    }

    @Override
    public void construct(ItemStack stack, boolean hints) {
        buildPiece("main", stack, hints, 1, 1, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        return mMachine ? -1 : survivalBuildPiece("main", stack, 1, 1, 0, budget, env, false, true);
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        tag.setString("assemblyMaster", identity.toString());
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        if (tag.hasKey("assemblyMaster")) identity = UUID.fromString(tag.getString("assemblyMaster"));
    }

    @Override
    public void setItemNBT(NBTTagCompound tag) {
        super.setItemNBT(tag);
        // Preserve controller identity without reviving batches terminated when this controller was removed.
        tag.setString("assemblyMaster", identity.toString());
    }

    @Override
    public void onBlockDestroyed() {
        returnCustody();
        super.onBlockDestroyed();
    }

    @Override
    public void onRemoval() {
        returnCustody();
        super.onRemoval();
    }

    @Override
    public void onExplosion() {
        returnCustody();
        super.onExplosion();
    }

    private void returnCustody() {
        if (getBaseMetaTileEntity() == null || !getBaseMetaTileEntity().isServerSide()) return;
        AssemblyDispatchData data = AssemblyDispatchData.get();
        data.ledger.abortMaster(identity);
        for (AssemblyPatternInput source : sources()) {
            if (source.controller() != this) continue;
            source.refundAll(false);
            AssemblyRuntime.refund(source);
        }
        data.markDirty();
    }

    @Override
    public void getExtraWailaNBT(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        tag.setTag(AssemblyWaila.TAG, AssemblyWaila.controller(this));
    }

    @Override
    public void getWailaBody(ItemStack stack, List<String> lines, IWailaDataAccessor accessor,
        IWailaConfigHandler config) {
        // This controller dispatches materials; a native recipe progress bar would always read 0t / 0t.
        getMTEWailaBody(stack, lines, accessor, config);
        AssemblyWaila.append(
            lines,
            accessor.getNBTData(),
            accessor.getPlayer() != null && accessor.getPlayer()
                .isSneaking());
    }

    @Override
    public String[] getInfoData() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add(
            net.minecraft.util.StatCollector.translateToLocal(
                operational() ? "factoryautomation.assembly.ready" : "factoryautomation.assembly.waiting"));
        if (getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isServerSide()) {
            int pending = 0, started = 0;
            for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets())
                if (ticket.master.equals(identity)) {
                    if (ticket.started()) started++;
                    else pending++;
                }
            lines.add(
                net.minecraft.util.StatCollector
                    .translateToLocalFormatted("factoryautomation.assembly.counts", sources.size(), pending, started));
        }
        return lines.toArray(new String[0]);
    }
}
