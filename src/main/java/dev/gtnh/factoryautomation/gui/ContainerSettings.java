package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.item.ItemStack;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.HeldToolSession;
import dev.gtnh.factoryautomation.item.ToolSettings;

/** No item slots. Only the server can change the held tool bound to this screen. */
public final class ContainerSettings extends Container {

    public static final int CONFIRM = 0;
    public static final int PREVIEW = 1;
    public static final int MODE = 2;
    public static final int CLOSE = 3;
    private final EntityPlayerMP owner;
    private final HeldToolSession tool;
    private ToolSettings settings;
    private int lastFlags = -1;

    public ContainerSettings() {
        this(null);
    }

    public ContainerSettings(EntityPlayerMP owner) {
        this.owner = owner;
        tool = owner == null ? null : new HeldToolSession(owner.getHeldItem(), owner.inventory.currentItem);
        settings = ToolSettings.read(owner == null ? null : owner.getHeldItem());
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        ItemStack held = player.getHeldItem();
        return held != null && held.getItem() == FactoryAutomation.commandItem
            && (owner == null || player == owner && tool.matches(held, player.inventory.currentItem));
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (owner == null || player != owner || !canInteractWith(player)) return false;
        int option;
        switch (action) {
            case CONFIRM:
                option = ToolSettings.CONFIRM;
                break;
            case PREVIEW:
                option = ToolSettings.PREVIEW;
                break;
            case MODE:
                option = ToolSettings.DOWNGRADE;
                break;
            case CLOSE:
                owner.closeScreen();
                return true;
            default:
                return false;
        }
        ItemStack held = owner.getHeldItem();
        settings = ToolSettings.read(held)
            .toggle(option);
        settings.write(held);
        tool.acceptChange(held);
        owner.inventory.markDirty();
        owner.inventoryContainer.detectAndSendChanges();
        detectAndSendChanges();
        return true;
    }

    @Override
    public void addCraftingToCrafters(ICrafting crafter) {
        super.addCraftingToCrafters(crafter);
        crafter.sendProgressBarUpdate(this, 0, settings.flags());
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (owner != null) settings = ToolSettings.read(owner.getHeldItem());
        if (lastFlags == settings.flags()) return;
        for (Object crafter : crafters) ((ICrafting) crafter).sendProgressBarUpdate(this, 0, settings.flags());
        lastFlags = settings.flags();
    }

    @Override
    public void updateProgressBar(int id, int value) {
        if (id == 0) settings = new ToolSettings(value);
    }

    @Override
    public ItemStack slotClick(int slot, int mouseButton, int mode, EntityPlayer player) {
        return null;
    }

    public ToolSettings settings() {
        return settings;
    }
}
