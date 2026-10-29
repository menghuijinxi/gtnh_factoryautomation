package dev.gtnh.factoryautomation.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.blueprint.BlueprintCapture;
import dev.gtnh.factoryautomation.blueprint.BlueprintCrafting;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import dev.gtnh.factoryautomation.blueprint.BlueprintOperation;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlacement;
import dev.gtnh.factoryautomation.blueprint.BlueprintPlan;
import dev.gtnh.factoryautomation.blueprint.BlueprintRemoval;
import dev.gtnh.factoryautomation.blueprint.BlueprintSelection;
import dev.gtnh.factoryautomation.blueprint.BlueprintSummary;
import dev.gtnh.factoryautomation.blueprint.BlueprintTool;
import dev.gtnh.factoryautomation.item.HeldToolSession;
import dev.gtnh.factoryautomation.network.BlueprintNetwork;
import dev.gtnh.factoryautomation.upgrade.BlockPos;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;

public final class ContainerBlueprint extends Container {

    public static final int UPDATE_BLUEPRINT = 8;
    public static final int FOLLOW_ROTATION = 16;
    public static final int CONFIRM_PLACEMENT = 17;

    public final boolean settings;
    public NBTTagCompound summary = new NBTTagCompound();
    private final EntityPlayerMP owner;
    private final HeldToolSession tool;
    private final BlockPos origin;
    private final int dimension;
    private BlueprintPlan approved;
    private int ticks;
    private Integer projectionRotation;
    private String craftFailure = "";
    private NBTTagCompound buildFailure;
    private BlueprintSelection selection;
    private BlueprintData removalData;
    private BlueprintOperation operation = BlueprintOperation.COPY;
    private BlockPos updateSource;
    private BaseMetaTileEntity updateController;

    public ContainerBlueprint(boolean settings, EntityPlayerMP owner, BlockPos origin) {
        this.settings = settings;
        this.owner = owner;
        this.origin = origin;
        dimension = owner == null ? 0 : owner.dimension;
        if (owner != null) BlueprintTool.initializeTranslation(owner, owner.getHeldItem());
        tool = owner == null ? null : new HeldToolSession(owner.getHeldItem(), owner.inventory.currentItem);
        if (owner != null && !settings) {
            BlueprintData data = BlueprintTool.read(owner.getHeldItem());
            if (data != null) projectionRotation = BlueprintTool.projectionRotation(owner, owner.getHeldItem(), data);
        }
    }

    public ContainerBlueprint(EntityPlayerMP owner, BlueprintData data, BlockPos origin, BlueprintOperation operation) {
        this(false, owner, origin);
        if (operation == BlueprintOperation.COPY) throw new IllegalArgumentException("Invalid removal operation");
        this.operation = operation;
        removalData = data;
        projectionRotation = 0;
    }

    public BlockPos projectionAnchor() {
        return settings || removalData != null ? null : origin;
    }

    /** Remember the clicked controller, which can be far from the projection's build anchor. */
    public void offerBlueprintUpdate(BlockPos source) {
        if (owner == null || settings || removalData != null || owner.openContainer != this || !canInteractWith(owner))
            return;
        if (owner.worldObj.getTileEntity(source.x, source.y, source.z) instanceof BaseMetaTileEntity base
            && base.getMetaTileEntity() instanceof MTEEnhancedMultiBlockBase<?>) {
            updateSource = source;
            updateController = base;
            refresh();
        }
    }

    private boolean canUpdateBlueprint() {
        return updateSource != null && owner != null
            && !settings
            && removalData == null
            && owner.worldObj.blockExists(updateSource.x, updateSource.y, updateSource.z)
            && owner.worldObj.getTileEntity(updateSource.x, updateSource.y, updateSource.z) == updateController
            && updateController.getMetaTileEntity() instanceof MTEEnhancedMultiBlockBase<?>;
    }

    public void lockProjectionRotation(int rotation) {
        projectionRotation = dev.gtnh.factoryautomation.blueprint.BlueprintRotation.normalize(rotation);
        refresh();
    }

    public void restoreSelection(BlueprintSelection selected) {
        selection = selected.copy();
        refresh();
    }

    public boolean select(EntityPlayer player, int group, int category, boolean checked) {
        if (owner == null || player != owner
            || settings
            || player.openContainer != this
            || !canInteractWith(player)
            || selection == null
            || category < -1
            || category > 3) return false;
        if (group == BlueprintSelection.INVERT_CATEGORY) selection.invert(category);
        else if (group == -1) selection.setAll(category, checked);
        else if (!selection.set(group, checked)) return false;
        craftFailure = "";
        buildFailure = null;
        refresh();
        return true;
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return BlueprintTool.isTool(player.getHeldItem())
            && (owner == null || player == owner && player.dimension == dimension
                && tool.matches(player.getHeldItem(), player.inventory.currentItem));
    }

    @Override
    public void addCraftingToCrafters(ICrafting crafter) {
        super.addCraftingToCrafters(crafter);
        refresh();
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (owner != null && canInteractWith(owner) && ++ticks % 20 == 0) refresh();
    }

    private void refresh() {
        if (owner == null) return;
        if (settings) {
            summary = new NBTTagCompound();
            summary.setInteger("window", windowId);
            summary.setBoolean("settings", true);
            summary.setBoolean("region", BlueprintTool.regionMode(owner.getHeldItem()));
            summary.setBoolean("followRotation", BlueprintTool.followsRotation(owner.getHeldItem()));
            summary.setBoolean("confirmPlacement", BlueprintTool.confirmsPlacement(owner.getHeldItem()));
            summary.setString(
                "operation",
                BlueprintTool.operation(owner.getHeldItem())
                    .key());
            summary.setBoolean("focus", BlueprintTool.focusEnabled(owner.getHeldItem()));
            summary.setBoolean("fixed", BlueprintTool.fixed(owner, owner.getHeldItem()));
            summary.setBoolean(
                "saved",
                BlueprintTool.tag(owner.getHeldItem())
                    .hasKey("data"));
        } else {
            try {
                BlueprintData data = removalData == null ? BlueprintTool.read(owner.getHeldItem()) : removalData;
                if (data == null) throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
                if (projectionRotation == null)
                    projectionRotation = BlueprintTool.projectionRotation(owner, owner.getHeldItem(), data);
                if (selection == null) selection = new BlueprintSelection(
                    owner.worldObj,
                    data,
                    origin,
                    projectionRotation,
                    removalData != null);
                approved = new BlueprintPlan(owner, data, origin, projectionRotation, selection, operation);
                approved.query(owner);
                summary = BlueprintSummary.create(approved, windowId, "");
            } catch (RuntimeException exception) {
                approved = null;
                summary = BlueprintSummary.error(windowId, exception);
                if (selection != null) {
                    net.minecraft.nbt.NBTTagList rows = new net.minecraft.nbt.NBTTagList();
                    BlueprintSummary.appendSelection(rows, selection, null);
                    summary.setTag("rows", rows);
                }
            }
        }
        if (!settings && removalData != null) summary.setString("operation", operation.key());
        if (!settings && buildFailure != null) {
            for (String key : new String[] { "status", "position", "failure" })
                if (buildFailure.hasKey(key)) summary.setTag(
                    key,
                    buildFailure.getTag(key)
                        .copy());
        }
        if (!craftFailure.isEmpty()) summary.setString("craftStatus", craftFailure);
        if (!settings) summary.setBoolean("canUpdateBlueprint", canUpdateBlueprint());
        BlueprintNetwork.send(owner, summary);
    }

    @Override
    public boolean enchantItem(EntityPlayer player, int action) {
        if (owner == null || player != owner || !canInteractWith(player)) return false;
        if (action == 3) {
            owner.closeScreen();
            return true;
        }
        if (settings) {
            ItemStack held = owner.getHeldItem();
            if (action == 0) {
                NBTTagCompound tag = BlueprintTool.tag(held);
                tag.setBoolean("region", !tag.getBoolean("region"));
                tag.removeTag("start");
                BlueprintTool.write(held, tag);
                BlueprintTool.initializeTranslation(owner, held);
            } else if (action == 1) BlueprintTool.adjust(held, 6);
            else if (action == 9) BlueprintTool.cycleOperation(held);
            else if (action == 7) BlueprintTool.clear(held);
            else if (action == 8) BlueprintTool.toggleFixed(owner, held);
            else if (action == FOLLOW_ROTATION) BlueprintTool.toggleRotationFollow(owner, held);
            else if (action == CONFIRM_PLACEMENT) BlueprintTool.togglePlacementConfirmation(held);
            else if (action == 5) {
                NBTTagCompound tag = BlueprintTool.tag(held);
                tag.setBoolean("disableFocus", !tag.getBoolean("disableFocus"));
                BlueprintTool.write(held, tag);
            } else if (action == 4 && BlueprintTool.tag(held)
                .hasKey("data")) {
                    NBTTagCompound tag = BlueprintTool.tag(held);
                    tag.setInteger("operation", BlueprintOperation.COPY.ordinal());
                    tag.removeTag("start");
                    BlueprintTool.write(held, tag);
                    owner.inventory.markDirty();
                    owner.inventoryContainer.detectAndSendChanges();
                    owner.closeScreen();
                    BlueprintPlacement.use(owner, null);
                    return true;
                } else return false;
            tool.acceptChange(held);
            owner.inventory.markDirty();
            owner.inventoryContainer.detectAndSendChanges();
            refresh();
        } else if (action == UPDATE_BLUEPRINT) {
            if (owner.openContainer != this || !canUpdateBlueprint()) return false;
            try {
                BlueprintData data = BlueprintCapture.machine(owner, updateSource);
                BlueprintTool.save(owner.getHeldItem(), data, owner, updateSource);
                tool.acceptChange(owner.getHeldItem());
                owner.inventory.markDirty();
                owner.inventoryContainer.detectAndSendChanges();
                owner.addChatMessage(
                    new net.minecraft.util.ChatComponentTranslation(
                        "factoryautomation.blueprint.updated",
                        data.cells.size()));
                owner.closeScreen();
            } catch (RuntimeException failure) {
                buildFailure = BlueprintSummary.error(windowId, failure);
                craftFailure = "";
                refresh();
                for (net.minecraft.util.IChatComponent message : BlueprintSummary.chatMessages(failure))
                    owner.addChatMessage(message);
                FactoryAutomation.LOG.warn("Blueprint update rejected at {}", updateSource, failure);
            }
        } else if (action == 6 && approved != null && !approved.removing()) {
            craftFailure = "";
            refresh();
            if (approved != null) {
                try {
                    BlueprintCrafting.start(owner, approved);
                    if (owner.openContainer == this) refresh();
                } catch (RuntimeException failure) {
                    String message = failure.getMessage();
                    craftFailure = message != null && message.startsWith("factoryautomation.blueprint.craft_")
                        ? message.substring("factoryautomation.blueprint.craft_".length())
                        : "calculation";
                    summary.setString("craftStatus", craftFailure);
                    BlueprintNetwork.send(owner, summary);
                }
            }
        } else if (action == 2 && approved != null && summary.getBoolean("ready")) {
            buildFailure = null;
            try {
                BlueprintPlacement.Result result = approved.removing()
                    ? BlueprintRemoval.execute(owner, owner.getHeldItem(), approved)
                    : BlueprintPlacement.execute(owner, approved);
                if (result.complete) {
                    owner.addChatMessage(
                        new net.minecraft.util.ChatComponentTranslation(
                            "factoryautomation.blueprint."
                                + (approved.removing() ? operation.key() + "_complete" : "complete")));
                    owner.closeScreen();
                } else {
                    owner.addChatMessage(
                        new net.minecraft.util.ChatComponentTranslation(
                            "factoryautomation.blueprint.partial",
                            result.placed));
                    craftFailure = "";
                    refresh();
                }
            } catch (RuntimeException failure) {
                approved = null;
                summary = BlueprintSummary.error(windowId, failure);
                buildFailure = (NBTTagCompound) summary.copy();
                for (net.minecraft.util.IChatComponent message : BlueprintSummary.chatMessages(failure))
                    owner.addChatMessage(message);
                if (removalData != null) summary.setString("operation", operation.key());
                BlueprintNetwork.send(owner, summary);
                ticks = 0;
            }
        } else return false;
        return true;
    }

    @Override
    public ItemStack slotClick(int slot, int button, int mode, EntityPlayer player) {
        return null;
    }
}
