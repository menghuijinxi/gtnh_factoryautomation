package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IIcon;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.blueprint.BlueprintData;
import gregtech.api.interfaces.IColorModulationContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.render.GTRenderedTexture;
import gregtech.common.render.IIconTexture;

/** Extract cached atlas layers after entering a world; never register or tick a preview tile. */
@SideOnly(Side.CLIENT)
final class BlueprintGhostTextures {

    private static final String[] APPEARANCE = { "mFacing", "mMainFacing", "mColor", "texturePage", "textureIndex",
        "eRotation", "eFlip" };

    private BlueprintGhostTextures() {}

    static String key(BlueprintData.Cell cell) {
        return cell.block + ":" + cell.meta + ":" + appearance(cell.settings);
    }

    private static NBTTagCompound appearance(NBTTagCompound settings) {
        NBTTagCompound appearance = new NBTTagCompound();
        appearance.setInteger("mID", settings.getInteger("machine"));
        NBTTagCompound config = settings.getCompoundTag("config");
        for (String key : APPEARANCE) if (config.hasKey(key)) appearance.setTag(
            key,
            config.getTag(key)
                .copy());
        return appearance;
    }

    static List<Layer>[] create(BlueprintData.Cell cell) {
        @SuppressWarnings("unchecked")
        List<Layer>[] faces = new List[6];
        Block block = (Block) Block.blockRegistry.getObject(cell.block);
        for (int side = 0; side < 6; side++) {
            faces[side] = new ArrayList<>();
            if (block != null) add(faces[side], block.getIcon(side, cell.meta), 0xFFFFFF);
        }
        if (block == null || !cell.settings.hasKey("machine")) return faces;
        try {
            BaseMetaTileEntity ghost = new BaseMetaTileEntity();
            ghost.setWorldObj(Minecraft.getMinecraft().theWorld);
            ghost.setInitialValuesAsNBT(appearance(cell.settings), (short) cell.settings.getInteger("machine"));
            if (ghost.getMetaTileEntity() == null) return faces;
            for (int side = 0; side < 6; side++) {
                List<Layer> layers = new ArrayList<>();
                ITexture[] textures = ghost.getTexture(block, ForgeDirection.getOrientation(side));
                if (textures != null) for (ITexture texture : textures) {
                    if (!(texture instanceof IIconTexture iconTexture)) continue;
                    int color = 0xFFFFFF;
                    if (texture instanceof IColorModulationContainer colored) {
                        short[] rgba = colored.getRGBA();
                        if (rgba != null && rgba.length >= 3)
                            color = (rgba[0] & 255) << 16 | (rgba[1] & 255) << 8 | (rgba[2] & 255);
                    }
                    add(layers, iconTexture.getIcon(side, null), color);
                    if (texture instanceof GTRenderedTexture rendered)
                        add(layers, rendered.getIcon(ForgeDirection.getOrientation(side), true, null), color);
                }
                if (!layers.isEmpty()) faces[side] = layers;
            }
        } catch (RuntimeException failure) {
            // One custom machine must not disable the rest of the projection or disturb its hand renderer.
            FactoryAutomation.LOG
                .debug("Using fallback blueprint texture for {}", cell.settings.getInteger("machine"), failure);
        }
        return faces;
    }

    private static void add(List<Layer> layers, IIcon icon, int color) {
        if (icon != null) layers.add(new Layer(icon, color));
    }

    static final class Layer {

        final IIcon icon;
        final int color;

        Layer(IIcon icon, int color) {
            this.icon = icon;
            this.color = color;
        }
    }
}
