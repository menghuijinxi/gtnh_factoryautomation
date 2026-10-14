package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;

import appeng.api.util.DimensionalCoord;
import appeng.client.render.highlighter.BlockPosHighlighter;
import appeng.client.render.highlighter.HighlighterManager;
import appeng.client.render.highlighter.IHighlighter;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.mixin.AccessorBlockPosHighlighter;

@SideOnly(Side.CLIENT)
public final class StorageDiagnosticHighlight {

    public static final long DURATION = 30_000L;

    public static List<DimensionalCoord> coordinates(NBTTagList members) {
        Set<DimensionalCoord> coordinates = new LinkedHashSet<>();
        for (int i = 0; i < members.tagCount(); i++) {
            NBTTagCompound member = members.getCompoundTagAt(i);
            coordinates.add(
                new DimensionalCoord(
                    member.getInteger("x"),
                    member.getInteger("y"),
                    member.getInteger("z"),
                    member.getInteger("dim")));
        }
        return new ArrayList<>(coordinates);
    }

    public static void highlight(EntityPlayer player, NBTTagList members) {
        List<DimensionalCoord> coordinates = coordinates(members);
        if (coordinates.isEmpty()) return;
        BlockPosHighlighter.highlightBlocks(player, coordinates, null, null);
        for (IHighlighter highlighter : HighlighterManager.HIGHLIGHTERS) {
            if (highlighter instanceof AccessorBlockPosHighlighter accessor)
                accessor.factoryautomation$expiresAt(System.currentTimeMillis() + DURATION);
        }
        player.addChatMessage(
            new ChatComponentTranslation("factoryautomation.diagnostic.highlighted", coordinates.size()));
        for (DimensionalCoord coord : coordinates) {
            if (coord.getDimension() != player.worldObj.provider.dimensionId) player.addChatMessage(
                new ChatComponentTranslation(
                    "factoryautomation.diagnostic.other_dimension",
                    coord.getDimension(),
                    coord.x,
                    coord.y,
                    coord.z));
        }
    }

    private StorageDiagnosticHighlight() {}
}
