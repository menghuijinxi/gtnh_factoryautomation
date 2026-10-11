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
    public static final int RADIUS_DECREASE = 4;
    public static final int RADIUS_INCREASE = 5;
    public static final int ENERGY_AXIS = 6;
    public static final int PENETRATION_DECREASE = 7;
    public static final int PENETRATION_INCREASE = 8;
    private final EntityPlayerMP owner;
    private final HeldToolSession tool;
    private ToolSettings settings;
    private int lastFlags = -1;
    private int lastRadius = -1;
    private int lastPenetration = -1;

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
        ItemStack held = owner.getHeldItem();
        settings = ToolSettings.read(held);
        switch (action) {
            case CONFIRM:
                settings = settings.toggle(ToolSettings.CONFIRM);
                break;
            case PREVIEW:
                settings = settings.toggle(ToolSettings.PREVIEW);
                break;
            case MODE:
                settings = settings.toggle(ToolSettings.DOWNGRADE);
                break;
            case ENERGY_AXIS:
                settings = settings.cycleEnergyAxis();
                break;
            case RADIUS_DECREASE:
                settings = settings.withChainRadius(settings.chainRadius() - 1);
                break;
            case RADIUS_INCREASE:
                settings = settings.withChainRadius(settings.chainRadius() + 1);
                break;
            case PENETRATION_DECREASE:
                settings = settings.withPenetration(settings.penetration() - 1);
                break;
            case PENETRATION_INCREASE:
                settings = settings.withPenetration(settings.penetration() + 1);
                break;
            case CLOSE:
                owner.closeScreen();
                return true;
            default:
                return false;
        }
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
        crafter.sendProgressBarUpdate(this, 1, settings.chainRadius());
        crafter.sendProgressBarUpdate(this, 2, settings.penetration());
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (owner != null) settings = ToolSettings.read(owner.getHeldItem());
        for (Object crafter : crafters) {
            if (lastFlags != settings.flags()) ((ICrafting) crafter).sendProgressBarUpdate(this, 0, settings.flags());
            if (lastRadius != settings.chainRadius())
                ((ICrafting) crafter).sendProgressBarUpdate(this, 1, settings.chainRadius());
            if (lastPenetration != settings.penetration())
                ((ICrafting) crafter).sendProgressBarUpdate(this, 2, settings.penetration());
        }
        lastFlags = settings.flags();
        lastRadius = settings.chainRadius();
        lastPenetration = settings.penetration();
    }

    @Override
    public void updateProgressBar(int id, int value) {
        if (id == 0) settings = new ToolSettings(value, settings.chainRadius(), settings.penetration());
        if (id == 1) settings = settings.withChainRadius(value);
        if (id == 2) settings = settings.withPenetration(value);
    }

    @Override
    public ItemStack slotClick(int slot, int mouseButton, int mode, EntityPlayer player) {
        return null;
    }

    public ToolSettings settings() {
        return settings;
    }
}
