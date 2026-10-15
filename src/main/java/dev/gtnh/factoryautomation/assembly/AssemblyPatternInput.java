package dev.gtnh.factoryautomation.assembly;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import dev.gtnh.factoryautomation.ae.wireless.WirelessCraftingInput;
import dev.gtnh.factoryautomation.mixin.AccessorAssemblyPatternBuffer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.common.tileentities.machines.IDualInputInventory;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;

/** Native wireless pattern reception, with cache access confined to the dispatch controller. */
public final class AssemblyPatternInput extends WirelessCraftingInput {

    private UUID identity = UUID.randomUUID();
    private final UUID[] revisions = new UUID[36];
    private final UUID[] origins = new UUID[36];
    private AssemblyDispatchController controller;

    public AssemblyPatternInput(int id, String name, String displayName) {
        super(id, name, displayName, true);
    }

    public AssemblyPatternInput(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, tier, description, textures, true);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity base) {
        return new AssemblyPatternInput(mName, mTier, mDescriptionArray, mTextures);
    }

    public UUID identity() {
        return identity;
    }

    public UUID revision(int slot) {
        if (revisions[slot] == null) revisions[slot] = UUID.randomUUID();
        return revisions[slot];
    }

    public UUID origin(int slot) {
        return origins[slot] == null ? wirelessBinding().network() : origins[slot];
    }

    public void attach(AssemblyDispatchController master) {
        controller = master;
    }

    public AssemblyDispatchController controller() {
        return controller;
    }

    public PatternSlot<MTEHatchCraftingInputME>[] dispatchSlots() {
        return ((AccessorAssemblyPatternBuffer) (Object) this).factoryautomation$patternSlots();
    }

    // Generic dual-input consumers, including input mirrors, never receive our material inventory.
    @Override
    public Iterator<PatternSlot<MTEHatchCraftingInputME>> inventories() {
        return Collections.emptyIterator();
    }

    @Override
    public Iterator<PatternSlot<MTEHatchCraftingInputME>> inventoriesReversed() {
        return Collections.emptyIterator();
    }

    @Override
    public Optional<IDualInputInventory> getFirstNonEmptyInventory() {
        return Optional.empty();
    }

    @Override
    public ItemStack[] getSharedItems() {
        return new ItemStack[0];
    }

    @Override
    public boolean pushPattern(ICraftingPatternDetails details, InventoryCrafting table) {
        if (controller == null || !controller.operational() || !controller.loaded()) return false;
        int current = -1;
        PatternSlot<MTEHatchCraftingInputME>[] slots = dispatchSlots();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null && details.equals(slots[i].getPatternDetails())) {
                current = i;
                break;
            }
        }
        if (current < 0 || wirelessBinding().network() == null || !AssemblyRuntime.online(this)) return false;
        if (!slots[current].isEmpty() && !wirelessBinding().network()
            .equals(origin(current))) return false;
        for (AssemblyLedger.Ticket ticket : AssemblyDispatchData.get().ledger.tickets()) {
            if (ticket.source.equals(identity) && ticket.pattern.equals(revision(current))
                && !ticket.network.equals(wirelessBinding().network())) return false;
        }
        // Native lookup may still point at a removed slot, or a different copy of an identical pattern.
        ((AccessorAssemblyPatternBuffer) (Object) this).factoryautomation$patternMap()
            .put(details, slots[current]);
        boolean accepted = super.pushPattern(details, table);
        if (accepted) {
            origins[current] = wirelessBinding().network();
            getBaseMetaTileEntity().markDirty();
        }
        return accepted;
    }

    @Override
    public void onPatternChange(int index, ItemStack newPattern) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base == null || !base.isServerSide()) return;
        PatternSlot<MTEHatchCraftingInputME> old = dispatchSlots()[index];
        if (old != null && old.hasChanged(newPattern, base.getWorld())) {
            retire(index, old);
            revisions[index] = UUID.randomUUID();
            origins[index] = null;
        }
        super.onPatternChange(index, newPattern);
        AssemblyRuntime.refund(this);
        base.markDirty();
    }

    private void retire(int index, PatternSlot<MTEHatchCraftingInputME> slot) {
        AssemblyDispatchData data = AssemblyDispatchData.get();
        data.ledger.cancelPattern(identity, revision(index));
        AssemblyStacks cache = new AssemblyStacks();
        for (ItemStack item : slot.getItemInputs()) {
            cache.add(item);
            item.stackSize = 0;
        }
        for (net.minecraftforge.fluids.FluidStack fluid : slot.getFluidInputs()) {
            cache.add(fluid);
            fluid.amount = 0;
        }
        if (!cache.empty()) {
            UUID network = origin(index);
            // A received cache always originated on a bound network. Refuse an unbound destructive operation.
            if (network == null) throw new IllegalStateException("Assembly cache lost its refund network");
            data.ledger.refund(network, cache);
        }
        data.markDirty();
    }

    @Override
    public void refundAll(boolean shouldDrop) {
        if (getBaseMetaTileEntity() == null || !getBaseMetaTileEntity().isServerSide()) return;
        PatternSlot<MTEHatchCraftingInputME>[] slots = dispatchSlots();
        for (int i = 0; i < slots.length; i++) if (slots[i] != null) retire(i, slots[i]);
        AssemblyRuntime.refund(this);
    }

    @Override
    public void onBlockDestroyed() {
        returnCustody();
        super.onBlockDestroyed();
    }

    @Override
    public void onRemoval() {
        returnCustody();
        controller = null;
        super.onRemoval();
    }

    @Override
    public void onExplosion() {
        returnCustody();
        super.onExplosion();
    }

    private void returnCustody() {
        if (getBaseMetaTileEntity() == null || !getBaseMetaTileEntity().isServerSide()) return;
        refundAll(false);
        AssemblyDispatchData data = AssemblyDispatchData.get();
        data.ledger.abortSource(identity);
        data.markDirty();
        AssemblyRuntime.refund(this);
    }

    @Override
    public void getWailaNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        super.getWailaNBTData(player, tile, tag, world, x, y, z);
        // The native inventory iterator deliberately excludes generic machine consumers, including Waila's scan.
        tag.removeTag("inventory");
        tag.setTag(AssemblyWaila.TAG, AssemblyWaila.source(this));
    }

    @Override
    public void getWailaBody(ItemStack stack, List<String> lines, IWailaDataAccessor accessor,
        IWailaConfigHandler config) {
        super.getWailaBody(stack, lines, accessor, config);
        AssemblyWaila.append(
            lines,
            accessor.getNBTData(),
            accessor.getPlayer() != null && accessor.getPlayer()
                .isSneaking());
    }

    @Override
    public void onPostTick(IGregTechTileEntity base, long tick) {
        super.onPostTick(base, tick);
        if (base.isServerSide() && tick % 20 == 0) AssemblyRuntime.refund(this);
    }

    @Override
    public String[] getDescription() {
        return new String[] {
            "§b" + net.minecraft.util.StatCollector
                .translateToLocal("gt.blockmachines.factoryautomation.assembly_pattern_input.name"),
            "§7" + net.minecraft.util.StatCollector.translateToLocal("factoryautomation.assembly.pattern_hint") };
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        tag.setString("assemblySource", identity.toString());
        for (int i = 0; i < revisions.length; i++)
            if (revisions[i] != null) tag.setString("assemblyPattern" + i, revisions[i].toString());
        for (int i = 0; i < origins.length; i++)
            if (origins[i] != null) tag.setString("assemblyOrigin" + i, origins[i].toString());
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        if (tag.hasKey("assemblySource")) identity = UUID.fromString(tag.getString("assemblySource"));
        for (int i = 0; i < revisions.length; i++)
            if (tag.hasKey("assemblyPattern" + i)) revisions[i] = UUID.fromString(tag.getString("assemblyPattern" + i));
        for (int i = 0; i < origins.length; i++)
            if (tag.hasKey("assemblyOrigin" + i)) origins[i] = UUID.fromString(tag.getString("assemblyOrigin" + i));
    }
}
