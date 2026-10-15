package dev.gtnh.factoryautomation.client;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.storage.data.IAEStack;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** AE delegates loading and GUI drawing to the addon that registered the resource type. */
@SideOnly(Side.CLIENT)
final class NativeAeResource {

    final IAEStack<?> stack;

    NativeAeResource(NBTTagCompound identity) {
        if (identity == null) throw new IllegalArgumentException("missing_resource_identity");
        stack = IAEStack.fromNBTGeneric(identity);
        if (stack == null) throw new IllegalArgumentException("resource_type_unavailable");
    }

    String name() {
        return stack.getDisplayName();
    }

    ItemStack tooltipItem() {
        try {
            return stack.getItemStackForNEI();
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    void draw() {
        stack.drawInGui(Minecraft.getMinecraft(), 1, 1);
    }
}
