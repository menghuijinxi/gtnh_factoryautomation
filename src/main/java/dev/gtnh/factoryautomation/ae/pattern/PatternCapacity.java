package dev.gtnh.factoryautomation.ae.pattern;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import appeng.api.config.Upgrades;
import appeng.helpers.IInterfaceHost;
import appeng.util.inv.IUpgradeInventory;

/** Plans the minimum native interface expansion without changing inventories or replacing installed upgrades. */
final class PatternCapacity {

    final PatternTargets.Target target;
    final IInventory upgrades;
    final List<Integer> slots;
    final int patternSlot;
    private final ItemStack card;
    private final List<Integer> attempted = new ArrayList<>();

    private PatternCapacity(PatternTargets.Target target, IInventory upgrades, List<Integer> slots, int patternSlot,
        ItemStack card) {
        this.target = target;
        this.upgrades = upgrades;
        this.slots = slots;
        this.patternSlot = patternSlot;
        this.card = card;
    }

    static PatternCapacity find(List<PatternTargets.Target> targets, ItemStack card, ItemStack pattern) {
        if (card == null) return null;
        PatternCapacity best = null;
        for (PatternTargets.Target target : targets) {
            if (!(target.provider instanceof IInterfaceHost host) || host.rowSize() <= 0) continue;
            IInventory upgrades = host.getInventoryByName("upgrades");
            if (!(upgrades instanceof IUpgradeInventory limits)) continue;
            int maximum = limits.getMaxInstalled(Upgrades.PATTERN_CAPACITY)
                - host.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY);
            List<Integer> slots = new ArrayList<>();
            for (int i = 0; i < upgrades.getSizeInventory(); i++)
                if (upgrades.getStackInSlot(i) == null && upgrades.isItemValidForSlot(i, card)) slots.add(i);
            maximum = Math.min(maximum, slots.size());
            int active = Math.min(host.numSlots(), target.inventory.getSizeInventory());
            for (int i = active; i < target.inventory.getSizeInventory(); i++) {
                int needed = (i - active) / host.rowSize() + 1;
                if (needed > maximum) break;
                if (target.inventory.getStackInSlot(i) != null || !target.inventory.isItemValidForSlot(i, pattern))
                    continue;
                if (best == null || needed < best.slots.size())
                    best = new PatternCapacity(target, upgrades, new ArrayList<>(slots.subList(0, needed)), i, card);
                break;
            }
        }
        return best;
    }

    void install(ItemStack paid) {
        if (paid == null || paid.stackSize != slots.size() || !PatternRecipe.same(card, paid))
            throw new PatternRecipe.Failure("pattern_capacity_card_missing");
        for (int slot : slots) {
            if (target.provider.getTileEntity()
                .isInvalid() || upgrades.getStackInSlot(slot) != null || !upgrades.isItemValidForSlot(slot, card))
                throw new PatternRecipe.Failure("slot_changed");
            ItemStack single = paid.copy();
            single.stackSize = 1;
            attempted.add(slot);
            upgrades.setInventorySlotContents(slot, single);
            if (!PatternRecipe.same(single, upgrades.getStackInSlot(slot)))
                throw new PatternRecipe.Failure("pattern_capacity_install_failed");
        }
        upgrades.markDirty();
        if (target.provider.numSlots() <= patternSlot)
            throw new PatternRecipe.Failure("pattern_capacity_install_failed");
    }

    /** Returns only cards no longer present in the interface, including after a rejected/partial write. */
    ItemStack rollback(ItemStack paid, RuntimeException failure) {
        if (paid == null) return null;
        int refund = paid.stackSize;
        for (int slot : attempted) {
            if (!PatternRecipe.same(paid, upgrades.getStackInSlot(slot))) continue;
            try {
                upgrades.setInventorySlotContents(slot, null);
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                if (PatternRecipe.same(paid, upgrades.getStackInSlot(slot))) refund--;
            }
        }
        try {
            upgrades.markDirty();
        } catch (RuntimeException cleanup) {
            failure.addSuppressed(cleanup);
        }
        if (refund <= 0) return null;
        ItemStack result = paid.copy();
        result.stackSize = refund;
        return result;
    }
}
