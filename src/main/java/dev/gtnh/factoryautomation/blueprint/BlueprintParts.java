package dev.gtnh.factoryautomation.blueprint;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.parts.IFacadePart;
import appeng.api.parts.IPart;
import appeng.api.parts.PartItemStack;
import appeng.parts.AEBasePart;
import appeng.tile.networking.TileCableBus;
import appeng.util.SettingsFrom;

/** Native AE multipart hosts contain paid parts, not an additional full-block material. */
public final class BlueprintParts {

    private BlueprintParts() {}

    public static NBTTagCompound capture(TileCableBus tile) {
        NBTTagCompound settings = new NBTTagCompound();
        settings.setString("adapter", "multipart");
        NBTTagList parts = new NBTTagList();
        for (ForgeDirection side : ForgeDirection.values()) {
            IPart part = tile.getCableBus()
                .getPart(side);
            if (part == null) continue;
            if (!(part instanceof AEBasePart base) || !base.useStandardMemoryCard())
                throw BlueprintFailure.unsupported("part")
                    .subject(part.getItemStack(PartItemStack.Network), part);
            NBTTagCompound entry = new NBTTagCompound();
            entry.setInteger("side", side.ordinal());
            entry.setTag("material", BlueprintState.writeItem(part.getItemStack(PartItemStack.Network)));
            NBTTagCompound state = new NBTTagCompound();
            state.setTag("copied", base.downloadSettings(SettingsFrom.MEMORY_CARD));
            try {
                state.setTag("inventories", BlueprintState.inventoriesFor(base));
            } catch (BlueprintFailure failure) {
                throw failure.subject(part.getItemStack(PartItemStack.Network), part);
            }
            entry.setTag("settings", state);
            parts.appendTag(entry);
        }
        if (parts.tagCount() == 0) throw BlueprintFailure.unsupported("empty_parts");
        settings.setTag("parts", parts);
        NBTTagList facades = new NBTTagList();
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            IFacadePart facade = tile.getCableBus()
                .getFacadeContainer()
                .getFacade(side);
            if (facade == null) continue;
            NBTTagCompound entry = BlueprintState.writeItem(facade.getItemStack());
            entry.setInteger("side", side.ordinal());
            facades.appendTag(entry);
        }
        settings.setTag("facades", facades);
        return settings;
    }

    public static boolean isMultipart(NBTTagCompound settings) {
        return "multipart".equals(settings.getString("adapter"));
    }

    public static ItemStack representative(NBTTagCompound settings) {
        return BlueprintState.readItem(
            settings.getTagList("parts", 10)
                .getCompoundTagAt(0)
                .getCompoundTag("material"));
    }

    public static NBTTagCompound rotate(NBTTagCompound original, int turns) {
        NBTTagCompound settings = (NBTTagCompound) original.copy();
        for (String key : new String[] { "parts", "facades" }) {
            NBTTagList list = settings.getTagList(key, 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound entry = list.getCompoundTagAt(i);
                entry.setInteger("side", BlueprintGeometry.facing(entry.getInteger("side"), turns));
            }
        }
        return settings;
    }

    public static Map<Integer, NBTTagCompound> parts(NBTTagCompound settings) {
        Map<Integer, NBTTagCompound> parts = new LinkedHashMap<>();
        NBTTagList list = settings.getTagList("parts", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            parts.put(entry.getInteger("side"), entry);
        }
        return parts;
    }

    public static Map<Integer, NBTTagCompound> facades(NBTTagCompound settings) {
        Map<Integer, NBTTagCompound> facades = new LinkedHashMap<>();
        NBTTagList list = settings.getTagList("facades", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            facades.put(entry.getInteger("side"), entry);
        }
        return facades;
    }

    public static void restoreLayout(TileCableBus tile, NBTTagCompound settings, EntityPlayer player) {
        Map<Integer, NBTTagCompound> wanted = parts(settings);
        for (ForgeDirection side : ForgeDirection.values()) {
            IPart current = tile.getCableBus()
                .getPart(side);
            NBTTagCompound target = wanted.get(side.ordinal());
            ItemStack required = target == null ? null : BlueprintState.readItem(target.getCompoundTag("material"));
            if (current != null && !BlueprintState.matches(current.getItemStack(PartItemStack.Network), required))
                tile.getCableBus()
                    .removePart(side, true);
        }
        // The center cable is installed before the side parts so native support checks can succeed.
        for (int ordinal : new int[] { 6, 0, 1, 2, 3, 4, 5 }) {
            NBTTagCompound entry = wanted.get(ordinal);
            if (entry == null) continue;
            ForgeDirection side = ForgeDirection.getOrientation(ordinal);
            if (tile.getCableBus()
                .getPart(side) == null) {
                ItemStack item = BlueprintState.readItem(entry.getCompoundTag("material"));
                if (tile.getCableBus()
                    .addPart(item, side, player) == null)
                    throw new IllegalArgumentException("factoryautomation.blueprint.placement");
            }
            IPart actual = tile.getCableBus()
                .getPart(side);
            if (!(actual instanceof AEBasePart part))
                throw new IllegalArgumentException("factoryautomation.blueprint.placement");
            part.getProxy()
                .setOwner(player);
            BlueprintState.restoreContentsFor(part, entry.getCompoundTag("settings"));
            part.uploadSettings(
                SettingsFrom.MEMORY_CARD,
                entry.getCompoundTag("settings")
                    .getCompoundTag("copied"));
        }
        NBTTagCompound facades = new NBTTagCompound();
        NBTTagList saved = settings.getTagList("facades", 10);
        for (int i = 0; i < saved.tagCount(); i++) {
            NBTTagCompound entry = saved.getCompoundTagAt(i);
            facades.setTag(
                "facade:" + entry.getInteger("side"),
                BlueprintState.readItem(entry)
                    .writeToNBT(new NBTTagCompound()));
        }
        tile.getCableBus()
            .getFacadeContainer()
            .readFromNBT(facades);
        tile.getCableBus()
            .onNeighborChanged();
        tile.markForSave();
        tile.markForUpdate();
    }
}
