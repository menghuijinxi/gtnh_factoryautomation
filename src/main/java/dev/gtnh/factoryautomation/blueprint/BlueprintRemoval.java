package dev.gtnh.factoryautomation.blueprint;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.gui.ContainerBlueprint;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

/** A server-captured selection lives only in its confirmation session, never in a client request. */
public final class BlueprintRemoval {

    private static final ThreadLocal<Opening> OPENING = new ThreadLocal<>();

    private BlueprintRemoval() {}

    public static void open(EntityPlayerMP player, BlueprintData data, BlockPos origin, BlueprintOperation operation) {
        if (operation == BlueprintOperation.COPY || OPENING.get() != null)
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        OPENING.set(new Opening(player, data, origin, operation));
        try {
            player.openGui(FactoryAutomation.instance, 6, player.worldObj, origin.x, origin.y, origin.z);
        } finally {
            OPENING.remove();
        }
    }

    public static ContainerBlueprint container(EntityPlayerMP player, BlockPos origin) {
        Opening opening = OPENING.get();
        return opening != null && opening.player == player && opening.origin.equals(origin)
            ? new ContainerBlueprint(player, opening.data, origin, opening.operation)
            : new ContainerBlueprint(false, player, origin);
    }

    public static BlueprintPlacement.Result execute(EntityPlayerMP player, ItemStack tool, BlueprintPlan approved) {
        if (!approved.removing() || !BlueprintTool.isTool(tool) || player.getHeldItem() != tool)
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
        // Finish capture and compression before touching the world. Failed cuts must retain the previous blueprint.
        ItemStack prepared = null;
        if (approved.operation == BlueprintOperation.CUT) {
            List<BlueprintData.Cell> cells = new ArrayList<>();
            if (approved.selection.allSelected())
                for (BlueprintData.Cell source : approved.data.cells) if (source.air()) cells.add(source);
            for (BlueprintPlan.Change change : approved.changes) {
                NBTTagCompound settings = (NBTTagCompound) change.old.settings.copy();
                BlueprintData.Cell source = approved.data.cellAt(change.target.relative);
                if (source.settings.getBoolean("mainController")) settings.setBoolean("mainController", true);
                cells.add(
                    new BlueprintData.Cell(
                        change.target.relative,
                        change.old.block,
                        change.old.meta,
                        change.old.material,
                        settings));
            }
            BlueprintInputMirror.captureReferences(cells, approved.origin);
            BlueprintData captured = new BlueprintData(
                approved.data.name,
                cells,
                approved.data.machineCapture && approved.selection.allSelected(),
                approved.data.frontFacing);
            prepared = tool.copy();
            BlueprintTool.save(prepared, captured);
            BlueprintTool.adjust(prepared, 6);
            NBTTagCompound tag = BlueprintTool.tag(prepared);
            tag.setInteger("operation", BlueprintOperation.COPY.ordinal());
            BlueprintTool.write(prepared, tag);
        }
        BlueprintPlacement.Result result = BlueprintPlacement.execute(player, approved);
        if (result.complete && prepared != null) tool.setTagCompound(prepared.getTagCompound());
        if (result.complete) BlueprintTool.cancelSelection(tool);
        player.inventory.markDirty();
        player.inventoryContainer.detectAndSendChanges();
        return result;
    }

    private static final class Opening {

        final EntityPlayerMP player;
        final BlueprintData data;
        final BlockPos origin;
        final BlueprintOperation operation;

        Opening(EntityPlayerMP player, BlueprintData data, BlockPos origin, BlueprintOperation operation) {
            this.player = player;
            this.data = data;
            this.origin = origin;
            this.operation = operation;
        }
    }
}
