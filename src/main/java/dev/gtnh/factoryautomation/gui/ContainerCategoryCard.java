package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.item.ItemStack;

import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.CategoryCards;
import dev.gtnh.factoryautomation.ae.ItemCategory;
import dev.gtnh.factoryautomation.item.HeldToolSession;

public final class ContainerCategoryCard extends Container {

    public static final int CLEAR = 102;
    public static final int CLOSE = 103;
    private final EntityPlayerMP owner;
    private final HeldToolSession card;
    private int mask;
    private int lastMask = -1;

    public ContainerCategoryCard() {
        this(null);
    }

    public ContainerCategoryCard(EntityPlayerMP owner) {
        this.owner = owner;
        card = owner == null ? null : new HeldToolSession(owner.getHeldItem(), owner.inventory.currentItem);
        mask = CategoryCardSettings.read(owner == null ? null : owner.getHeldItem());
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return CategoryCards.isCard(player.getHeldItem())
            && (owner == null || player == owner && card.matches(player.getHeldItem(), player.inventory.currentItem));
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (owner == null || player != owner || !canInteractWith(player)) return false;
        if (action >= 0 && action < ItemCategory.values().length && ItemCategory.values()[action].isSelectable())
            mask ^= ItemCategory.values()[action].bit();
        else if (action == CLEAR) mask = 0;
        else if (action == CLOSE) {
            owner.closeScreen();
            return true;
        } else return false;
        ItemStack held = owner.getHeldItem();
        CategoryCardSettings.write(held, mask);
        card.acceptChange(held);
        owner.inventory.markDirty();
        owner.inventoryContainer.detectAndSendChanges();
        detectAndSendChanges();
        return true;
    }

    private void sync(ICrafting crafter) {
        // Vanilla progress packets carry signed 16-bit values.
        crafter.sendProgressBarUpdate(this, 0, mask & 0xFFFF);
        crafter.sendProgressBarUpdate(this, 1, mask >>> 16);
    }

    @Override
    public void addCraftingToCrafters(ICrafting crafter) {
        super.addCraftingToCrafters(crafter);
        sync(crafter);
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (owner != null && canInteractWith(owner)) mask = CategoryCardSettings.read(owner.getHeldItem());
        if (mask == lastMask) return;
        for (Object crafter : crafters) sync((ICrafting) crafter);
        lastMask = mask;
    }

    @Override
    public void updateProgressBar(int id, int value) {
        if (id == 0) mask = (mask & 0xFFFF0000) | (value & 0xFFFF);
        if (id == 1) mask = (mask & 0xFFFF) | ((value & 0xFFFF) << 16);
        mask = CategoryCardSettings.sanitize(mask);
    }

    @Override
    public ItemStack slotClick(int slot, int mouseButton, int mode, EntityPlayer player) {
        return null;
    }

    public int selected() {
        return mask;
    }
}
