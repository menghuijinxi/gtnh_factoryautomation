package dev.gtnh.factoryautomation.ae.pattern;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.parts.IPatternTerminal;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.helpers.PatternEncodingHelper;
import appeng.parts.reporting.PartPatternTerminal;
import appeng.parts.reporting.PartPatternTerminalEx;
import appeng.tile.inventory.InvOperation;
import appeng.util.Platform;

/** Server-thread entry point shared by web and game callers. Caller must additionally authorize its entry device. */
public final class AutoPatternService {

    private AutoPatternService() {}

    public static final class Result {

        public final ItemStack pattern;
        public final net.minecraft.tileentity.TileEntity machine, destination;
        public final int slot;
        public int capacityCards;
        public final boolean existing, arcane;

        Result(ItemStack pattern, net.minecraft.tileentity.TileEntity machine,
            net.minecraft.tileentity.TileEntity destination, int slot, boolean existing, boolean arcane) {
            this.pattern = pattern;
            this.machine = machine;
            this.destination = destination;
            this.slot = slot;
            this.existing = existing;
            this.arcane = arcane;
        }
    }

    public static Result install(IGrid grid, EntityPlayer player, BaseActionSource source, PatternRecipe recipe)
        throws Exception {
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        if (security == null || !security.hasPermission(player, SecurityPermissions.BUILD)
            || !security.hasPermission(player, SecurityPermissions.EXTRACT)
            || !security.hasPermission(player, SecurityPermissions.INJECT))
            throw new PatternRecipe.Failure("forbidden");
        IStorageGrid storage = grid.getCache(IStorageGrid.class);
        IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
        IMEMonitor<IAEItemStack> inventory = storage.getItemInventory();
        List<IAEItemStack> stock = new ArrayList<>();
        for (IAEItemStack item : inventory.getStorageList()) if (item.getStackSize() > 0) stock.add(item);
        recipe.prepare(stock);
        if (recipe.kind == PatternRecipe.Kind.ARCANE) return ArcanePatterns.install(grid, player, recipe);
        ItemStack encoded = encode(recipe, player.worldObj, player.getCommandSenderName());
        PatternTargets.Search search = PatternTargets.search(grid, recipe);
        List<PatternTargets.Target> targets = search.targets;
        if (targets.isEmpty()) throw new PatternRecipe.Failure(search.failureCode());
        return installPrepared(targets, encoded, new Payment() {

            @Override
            public boolean takeBlank() {
                IAEItemStack blank = Platform
                    .poweredExtraction(energy, inventory, IPatternTerminal.createBlankPattern(), source);
                return blank != null && blank.getStackSize() == 1;
            }

            @Override
            public void returnBlank() {
                refund(IPatternTerminal.createBlankPattern());
            }

            @Override
            public ItemStack capacityCard() {
                return AEApi.instance()
                    .definitions()
                    .materials()
                    .cardPatternCapacity()
                    .maybeStack(1)
                    .orNull();
            }

            @Override
            public ItemStack takeCapacityCards(int amount) {
                IAEItemStack request = appeng.util.item.AEItemStack.create(capacityCard());
                if (request == null) return null;
                request.setStackSize(amount);
                IAEItemStack taken = Platform.poweredExtraction(energy, inventory, request, source);
                return taken == null ? null : taken.getItemStack();
            }

            @Override
            public void returnCapacityCards(ItemStack cards) {
                if (cards != null) refund(appeng.util.item.AEItemStack.create(cards));
            }

            private void refund(IAEItemStack item) {
                IAEItemStack remainder = inventory.injectItems(item, appeng.api.config.Actionable.MODULATE, source);
                if (remainder != null && remainder.getStackSize() > 0) {
                    // A full network must not destroy the refunded item, including while a web account is offline.
                    PatternTargets.Target target = targets.get(0);
                    net.minecraft.tileentity.TileEntity tile = target.provider.getTileEntity();
                    net.minecraft.entity.item.EntityItem drop = new net.minecraft.entity.item.EntityItem(
                        tile.getWorldObj(),
                        tile.xCoord + .5,
                        tile.yCoord + .5,
                        tile.zCoord + .5,
                        remainder.getItemStack());
                    drop.delayBeforeCanPickup = 20;
                    tile.getWorldObj()
                        .spawnEntityInWorld(drop);
                }
            }
        });
    }

    interface Payment {

        boolean takeBlank();

        void returnBlank();

        default ItemStack capacityCard() {
            return null;
        }

        default ItemStack takeCapacityCards(int amount) {
            return null;
        }

        default void returnCapacityCards(ItemStack cards) {}
    }

    /** Main-thread transaction, also used by native inventory regression tests. */
    static Result installPrepared(List<PatternTargets.Target> targets, ItemStack encoded, Payment payment) {
        // A retry searches all compatible providers before consuming another blank pattern.
        for (PatternTargets.Target target : targets) {
            int size = Math.min(target.provider.numSlots(), target.inventory.getSizeInventory());
            for (int i = 0; i < size; i++) if (samePattern(encoded, target.inventory.getStackInSlot(i))) {
                target.validate();
                return result(target, i, target.inventory.getStackInSlot(i), true);
            }
        }
        PatternTargets.Target target = targets.stream()
            .filter(t -> t.slot >= 0 && t.inventory.isItemValidForSlot(t.slot, encoded))
            .findFirst()
            .orElse(null);
        PatternCapacity expansion = target == null ? PatternCapacity.find(targets, payment.capacityCard(), encoded)
            : null;
        if (target == null) {
            if (expansion == null) throw new PatternRecipe.Failure("pattern_interfaces_full");
            target = expansion.target;
        }
        int slot = expansion == null ? target.slot : expansion.patternSlot;
        target.validate();
        // Native powered extraction consumes exactly one blank only after encoding and destination validation.
        if (!payment.takeBlank()) throw new PatternRecipe.Failure("invalid_or_missing_pattern");
        ItemStack cards = null;
        boolean patternWriteAttempted = false;
        try {
            if (expansion != null) {
                cards = payment.takeCapacityCards(expansion.slots.size());
                expansion.install(cards);
            }
            if (target.provider.getTileEntity()
                .isInvalid() || target.inventory.getStackInSlot(slot) != null)
                throw new PatternRecipe.Failure("slot_changed");
            target.validate();
            patternWriteAttempted = true;
            target.inventory.setInventorySlotContents(slot, encoded.copy());
            if (!samePattern(encoded, target.inventory.getStackInSlot(slot)))
                throw new PatternRecipe.Failure("interface_write_failed");
        } catch (RuntimeException failed) {
            // Remove only our own attempted write, never someone else's stack, before returning the paid blank.
            try {
                if (patternWriteAttempted && samePattern(encoded, target.inventory.getStackInSlot(slot)))
                    target.inventory.setInventorySlotContents(slot, null);
            } catch (RuntimeException cleanup) {
                failed.addSuppressed(cleanup);
            }
            // A provider that refuses rollback keeps its paid pattern/cards; refunding those would duplicate items.
            if (!patternWriteAttempted || !samePattern(encoded, target.inventory.getStackInSlot(slot))) {
                try {
                    if (expansion != null) payment.returnCapacityCards(expansion.rollback(cards, failed));
                } finally {
                    payment.returnBlank();
                }
            }
            throw failed;
        }
        target.inventory.markDirty();
        target.provider.getTileEntity()
            .markDirty();
        Result result = result(target, slot, encoded, false);
        result.capacityCards = expansion == null ? 0 : expansion.slots.size();
        return result;
    }

    private static Result result(PatternTargets.Target target, int slot, ItemStack pattern, boolean existing) {
        return new Result(pattern, target.machine, target.provider.getTileEntity(), slot, existing, false);
    }

    static ItemStack encode(PatternRecipe recipe, World world, String author) {
        boolean crafting = recipe.kind == PatternRecipe.Kind.CRAFTING;
        boolean inverted = !crafting && recipe.outputs.length > 8;
        int inputLimit = crafting ? 9 : inverted ? 8 : 32;
        int outputLimit = crafting ? 1 : inverted ? 32 : 8;
        if (recipe.inputs.length > inputLimit || recipe.outputs.length > outputLimit)
            throw new PatternRecipe.Failure("invalid_pattern");
        ItemStack icon = AEApi.instance()
            .definitions()
            .items()
            .encodedPattern()
            .maybeStack(1)
            .orNull();
        PartPatternTerminal terminal;
        if (crafting) terminal = new PartPatternTerminal(icon) {

            @Override
            public void saveAEStackInv() {}

            @Override
            public void onChangeInventory(IInventory inv, int slot, InvOperation op, ItemStack removed,
                ItemStack added) {}
        };
        else terminal = new PartPatternTerminalEx(icon) {

            @Override
            public void saveAEStackInv() {}

            @Override
            public void onChangeInventory(IInventory inv, int slot, InvOperation op, ItemStack removed,
                ItemStack added) {}
        };
        if (!crafting) ((PartPatternTerminalEx) terminal).setInverted(inverted);
        terminal.setCraftingRecipe(crafting);
        terminal.setSubstitution(recipe.substitute);
        terminal.setCanBeSubstitution(recipe.beSubstitute);
        put(terminal, StorageName.CRAFTING_INPUT, recipe.inputs);
        put(terminal, StorageName.CRAFTING_OUTPUT, recipe.outputs);
        // Validate in a detached native terminal with a virtual blank. Real extraction happens only when installing.
        terminal.getInventoryByName("pattern")
            .setInventorySlotContents(
                0,
                IPatternTerminal.createBlankPattern()
                    .getItemStack());
        if (!PatternEncodingHelper.encode(terminal, null, null, null, author, world))
            throw new PatternRecipe.Failure("invalid_pattern");
        ItemStack encoded = terminal.getInventoryByName("pattern")
            .getStackInSlot(1);
        if (encoded == null || !(encoded.getItem() instanceof ICraftingPatternItem item))
            throw new PatternRecipe.Failure("invalid_pattern");
        appeng.api.networking.crafting.ICraftingPatternDetails details = item.getPatternForItem(encoded, world);
        if (details == null || java.util.Arrays.stream(details.getCondensedAEOutputs())
            .noneMatch(recipe::isCompletionOutput)) throw new PatternRecipe.Failure("recipe_output_changed");
        if (!crafting && recipe.terminalReference != null) encoded.getTagCompound()
            .setTag("faRecipe", recipe.terminalReference.copy());
        return encoded;
    }

    private static void put(PartPatternTerminal terminal, StorageName name, IAEStack<?>[] values) {
        appeng.tile.inventory.IAEStackInventory inventory = terminal.getAEInventoryByName(name);
        for (int i = 0; i < values.length; i++)
            inventory.putAEStackInSlot(i, values[i] == null ? null : values[i].copy());
    }

    static boolean samePattern(ItemStack a, ItemStack b) {
        if (a == null || b == null
            || a.getItem() != b.getItem()
            || a.getItemDamage() != b.getItemDamage()
            || !a.hasTagCompound()
            || !b.hasTagCompound()) return false;
        NBTTagCompound left = (NBTTagCompound) a.getTagCompound()
            .copy(),
            right = (NBTTagCompound) b.getTagCompound()
                .copy();
        left.removeTag("author");
        right.removeTag("author");
        left.removeTag("faRecipe");
        right.removeTag("faRecipe");
        return left.equals(right);
    }
}
