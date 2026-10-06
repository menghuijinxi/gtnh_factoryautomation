package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.HeldToolSession;
import dev.gtnh.factoryautomation.item.ToolSettings;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import dev.gtnh.factoryautomation.upgrade.UpgradeDirection;
import dev.gtnh.factoryautomation.upgrade.UpgradeFailure;
import dev.gtnh.factoryautomation.upgrade.UpgradePreview;
import dev.gtnh.factoryautomation.upgrade.UpgradeService;

/** Vanilla container packets synchronize preview icons, counts and buttons. No client-supplied coordinates/items. */
public final class ContainerUpgrade extends Container {

    public static final int CONFIRM = 0;
    public static final int SINGLE = 1;
    public static final int CONNECTED = 2;
    public static final int REFRESH = 3;
    public static final int CLOSE = 4;
    private final BlockPos origin;
    private final InventoryBasic icons = new InventoryBasic("Upgrade preview", false, 2);
    private final EntityPlayerMP owner;
    private final UpgradeService service;
    private final HeldToolSession tool;
    private UpgradePreview preview;
    private UpgradeFailure status = UpgradeFailure.UNSUPPORTED;
    private boolean connected = true;
    private UpgradeDirection direction = UpgradeDirection.UPGRADE;
    private boolean creative;
    private int count;
    private int available;
    private final int[] lastProperties = { -1, -1, -1, -1, -1, -1 };

    /** Client instance: all displayed data arrives from the server container. */
    public ContainerUpgrade(BlockPos origin) {
        this(null, null, origin);
    }

    public ContainerUpgrade(EntityPlayerMP owner, UpgradeService service, BlockPos origin) {
        this.origin = origin;
        this.owner = owner;
        this.service = service;
        tool = owner == null ? null : new HeldToolSession(owner.getHeldItem(), owner.inventory.currentItem);
        addSlotToContainer(new PreviewSlot(icons, 0, 20, 48));
        addSlotToContainer(new PreviewSlot(icons, 1, 186, 48));
        if (owner != null) {
            connected = ToolSettings.read(owner.getHeldItem())
                .connected();
            refresh();
        }
    }

    private void refresh() {
        direction = ToolSettings.read(owner.getHeldItem())
            .direction();
        preview = service.preview(owner, origin, connected, direction);
        icons.setInventorySlotContents(0, preview.source);
        icons.setInventorySlotContents(1, preview.target);
        creative = owner.capabilities.isCreativeMode;
        count = preview.positions.size();
        available = preview.available;
        status = preview.failure;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        if (owner != null && player != owner) return false;
        ItemStack held = player.getHeldItem();
        if (owner != null && !tool.matches(held, player.inventory.currentItem)) return false;
        double reach = player instanceof EntityPlayerMP
            ? ((EntityPlayerMP) player).theItemInWorldManager.getBlockReachDistance() + 1
            : 8;
        return held != null && held.getItem() == FactoryAutomation.commandItem
            && player.worldObj.blockExists(origin.x, origin.y, origin.z)
            && player.getDistanceSq(origin.x + 0.5, origin.y + 0.5, origin.z + 0.5) <= reach * reach;
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (owner == null || player != owner || !canInteractWith(player)) return false;
        switch (action) {
            case CONFIRM:
                if (status != UpgradeFailure.READY) return false;
                status = service.confirm(owner, preview);
                if (status == UpgradeFailure.SUCCESS) {
                    owner.addChatMessage(new ChatComponentTranslation(direction.completedKey(), count));
                    owner.closeScreen();
                    return true;
                }
                break;
            case SINGLE:
                connected = false;
                saveScope();
                refresh();
                break;
            case CONNECTED:
                connected = true;
                saveScope();
                refresh();
                break;
            case REFRESH:
                refresh();
                break;
            case CLOSE:
                owner.closeScreen();
                return true;
            default:
                return false;
        }
        detectAndSendChanges();
        return true;
    }

    private void saveScope() {
        ToolSettings.read(owner.getHeldItem())
            .withConnected(connected)
            .write(owner.getHeldItem());
        tool.acceptChange(owner.getHeldItem());
        owner.inventory.markDirty();
        owner.inventoryContainer.detectAndSendChanges();
    }

    @Override
    public void addCraftingToCrafters(ICrafting crafter) {
        super.addCraftingToCrafters(crafter);
        for (int i = 0; i < lastProperties.length; i++) crafter.sendProgressBarUpdate(this, i, property(i));
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        for (int i = 0; i < lastProperties.length; i++) {
            int value = property(i);
            if (lastProperties[i] == value) continue;
            for (Object crafter : crafters) ((ICrafting) crafter).sendProgressBarUpdate(this, i, value);
            lastProperties[i] = value;
        }
    }

    private int property(int id) {
        switch (id) {
            case 0:
                return status.ordinal();
            case 1:
                return connected ? 1 : 0;
            case 2:
                return creative ? 1 : 0;
            case 3:
                return count;
            case 4:
                return available;
            default:
                return direction.ordinal();
        }
    }

    @Override
    public void updateProgressBar(int id, int value) {
        switch (id) {
            case 0:
                status = UpgradeFailure.byId(value);
                break;
            case 1:
                connected = value != 0;
                break;
            case 2:
                creative = value != 0;
                break;
            case 3:
                count = value;
                break;
            case 4:
                available = value;
                break;
            case 5:
                direction = value == 1 ? UpgradeDirection.DOWNGRADE : UpgradeDirection.UPGRADE;
                break;
            default:
                break;
        }
    }

    @Override
    public ItemStack slotClick(int slot, int mouseButton, int mode, EntityPlayer player) {
        // Icons are copies for display. Block normal clicks, shift, number keys and creative cloning.
        return null;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int slot) {
        return null;
    }

    public ItemStack icon(int slot) {
        return icons.getStackInSlot(slot);
    }

    public UpgradeFailure status() {
        return status;
    }

    public boolean connected() {
        return connected;
    }

    public UpgradeDirection direction() {
        return direction;
    }

    public boolean creative() {
        return creative;
    }

    public int count() {
        return count;
    }

    public int available() {
        return available;
    }

    private static final class PreviewSlot extends Slot {

        PreviewSlot(InventoryBasic inventory, int slot, int x, int y) {
            super(inventory, slot, x, y);
        }

        @Override
        public boolean isItemValid(ItemStack stack) {
            return false;
        }

        @Override
        public boolean canTakeStack(EntityPlayer player) {
            return false;
        }
    }
}
