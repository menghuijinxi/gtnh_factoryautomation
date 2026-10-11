package dev.gtnh.factoryautomation.gui;

import java.util.List;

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
import dev.gtnh.factoryautomation.upgrade.EnergyUpgradeAxis;
import dev.gtnh.factoryautomation.upgrade.PenetratingTarget;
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
    public static final int MAX_MATERIAL_TYPES = 32;
    private static final int RADIUS_PROPERTY = 8 + MAX_MATERIAL_TYPES;
    private static final int AXIS_PROPERTY = RADIUS_PROPERTY + 1;
    private final InventoryBasic icons = new InventoryBasic("Upgrade preview", false, 2 + MAX_MATERIAL_TYPES);
    private final EntityPlayerMP owner;
    private final UpgradeService service;
    private final HeldToolSession tool;
    private UpgradePreview preview;
    private UpgradeFailure status = UpgradeFailure.UNSUPPORTED;
    private boolean connected = true;
    private int chainRadius = 1;
    private int lastRadius = -1;
    private EnergyUpgradeAxis energyAxis;
    private int lastAxis = -2;
    private UpgradeDirection direction = UpgradeDirection.UPGRADE;
    private boolean creative;
    private int count;
    private int available;
    private int materialTypes;
    private boolean glass;
    private final int[] materialCounts = new int[MAX_MATERIAL_TYPES];
    private final int[] lastMaterialCounts = new int[MAX_MATERIAL_TYPES];
    private final int[] lastProperties = { -1, -1, -1, -1, -1, -1, -1, -1 };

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
        // Read-only, off-screen slots synchronize the actual material list for the target tooltip.
        for (int i = 0; i < MAX_MATERIAL_TYPES; i++) addSlotToContainer(new PreviewSlot(icons, i + 2, -1000, -1000));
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
        chainRadius = preview.chainRadius;
        energyAxis = preview.energyHatch() ? preview.energyAxis : null;
        icons.setInventorySlotContents(0, preview.source);
        icons.setInventorySlotContents(1, preview.target);
        List<ItemStack> summary = preview.materials.summary();
        materialTypes = summary.size();
        glass = preview.detection.getSource() != null && "glass:grade".equals(
            preview.detection.getSource()
                .getFamily());
        for (int i = 0; i < MAX_MATERIAL_TYPES; i++) {
            ItemStack unit = i < summary.size() ? summary.get(i)
                .copy() : null;
            materialCounts[i] = unit == null ? 0 : unit.stackSize;
            if (unit != null) unit.stackSize = 1;
            icons.setInventorySlotContents(i + 2, unit);
        }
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
            ? PenetratingTarget
                .reach(
                    ((EntityPlayerMP) player).theItemInWorldManager.getBlockReachDistance(),
                    ToolSettings.read(held)
                        .penetration())
                + 1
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
                    owner.addChatMessage(new ChatComponentTranslation(preview.completedKey(), count));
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
        for (int i = 0; i < MAX_MATERIAL_TYPES; i++) crafter.sendProgressBarUpdate(this, 8 + i, materialCounts[i]);
        crafter.sendProgressBarUpdate(this, RADIUS_PROPERTY, chainRadius);
        crafter.sendProgressBarUpdate(this, AXIS_PROPERTY, axisProperty());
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
        for (int i = 0; i < MAX_MATERIAL_TYPES; i++) {
            if (lastMaterialCounts[i] == materialCounts[i]) continue;
            for (Object crafter : crafters) ((ICrafting) crafter).sendProgressBarUpdate(this, 8 + i, materialCounts[i]);
            lastMaterialCounts[i] = materialCounts[i];
        }
        if (lastRadius != chainRadius) {
            for (Object crafter : crafters)
                ((ICrafting) crafter).sendProgressBarUpdate(this, RADIUS_PROPERTY, chainRadius);
            lastRadius = chainRadius;
        }
        if (lastAxis != axisProperty()) {
            for (Object crafter : crafters)
                ((ICrafting) crafter).sendProgressBarUpdate(this, AXIS_PROPERTY, axisProperty());
            lastAxis = axisProperty();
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
            case 5:
                return direction.ordinal();
            case 6:
                return materialTypes;
            default:
                return glass ? 1 : 0;
        }
    }

    @Override
    public void updateProgressBar(int id, int value) {
        if (id == AXIS_PROPERTY) {
            energyAxis = value >= 0 && value < EnergyUpgradeAxis.values().length ? EnergyUpgradeAxis.values()[value]
                : null;
            return;
        }
        if (id == RADIUS_PROPERTY) {
            chainRadius = value;
            return;
        }
        if (id >= 8 && id < 8 + MAX_MATERIAL_TYPES) {
            materialCounts[id - 8] = value;
            return;
        }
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
            case 6:
                materialTypes = value;
                break;
            case 7:
                glass = value != 0;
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

    public int chainRadius() {
        return chainRadius;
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

    public int materialTypes() {
        return materialTypes;
    }

    public boolean glass() {
        return glass;
    }

    private int axisProperty() {
        return energyAxis == null ? -1 : energyAxis.ordinal();
    }

    public EnergyUpgradeAxis energyAxis() {
        return energyAxis;
    }

    public int materialCount(int index) {
        return materialCounts[index];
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
