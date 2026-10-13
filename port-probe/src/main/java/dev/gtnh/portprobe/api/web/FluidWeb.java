package dev.gtnh.portprobe.api.web;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

/** Shared headless fluid icons, including GT resource descriptors and fluids borrowing another fluid's texture. */
public final class FluidWeb {

    private FluidWeb() {}

    /** AE2FC encodes fluids as items. Decode server NBT without loading any client renderer. */
    public static FluidStack fromItem(net.minecraft.item.ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return null;
        String type = stack.getItem()
            .getClass()
            .getName();
        if (type.equals("com.glodblock.github.common.item.ItemFluidDrop")) {
            Fluid fluid = net.minecraftforge.fluids.FluidRegistry.getFluid(
                stack.getTagCompound()
                    .getString("Fluid")
                    .toLowerCase(java.util.Locale.ROOT));
            if (fluid == null) return null;
            FluidStack result = new FluidStack(fluid, stack.stackSize);
            if (stack.getTagCompound()
                .hasKey("FluidTag", 10))
                result.tag = stack.getTagCompound()
                    .getCompoundTag("FluidTag");
            return result;
        }
        if (type.equals("com.glodblock.github.common.item.ItemFluidPacket")) return FluidStack.loadFluidStackFromNBT(
            stack.getTagCompound()
                .getCompoundTag("FluidStack"));
        return null;
    }

    public static WebResources.Sprite sprite(FluidStack stack) {
        int color = stack.getFluid()
            .getColor(stack) & 0xffffff;
        String path = texture(stack.getFluid(), Collections.newSetFromMap(new IdentityHashMap<Fluid, Boolean>()));
        return path == null ? null : new WebResources.Sprite(path, null, null, color, false);
    }

    private static String texture(Fluid fluid, Set<Fluid> seen) {
        if (!seen.add(fluid) || seen.size() > 16) return null;
        Object borrowed = WebCatalog.field(fluid, "iconsFrom");
        if (borrowed instanceof Fluid) {
            String path = texture((Fluid) borrowed, seen);
            if (path != null) return path;
        }
        for (String field : new String[] { "stillIconResourceLocation", "stillTexture", "texture", "textureName" }) {
            Object value = WebCatalog.field(fluid, field);
            String path = resource(value);
            if (WebResources.contains(path)) return path;
        }
        if (fluid.getName()
            .equals("water")) return "assets/minecraft/textures/blocks/water_still.png";
        if (fluid.getName()
            .equals("lava")) return "assets/minecraft/textures/blocks/lava_still.png";
        Block block = fluid.getBlock();
        if (block != null) {
            String path = resource(WebCatalog.field(block, Block.class, "textureName", "field_149768_d"));
            if (WebResources.contains(path)) return path;
        }
        // Exact unique names only, for ordinary mod fluids that do not retain their icon descriptors.
        for (String name : new String[] { fluid.getName(), "fluid." + fluid.getName(), fluid.getName() + "_still" }) {
            String path = WebResources.uniqueTexture("/" + name + ".png");
            if (path != null) return path;
        }
        return null;
    }

    static String resource(Object value) {
        if (!(value instanceof ResourceLocation) && !(value instanceof String)) return null;
        ResourceLocation resource = value instanceof ResourceLocation ? (ResourceLocation) value
            : new ResourceLocation((String) value);
        String path = resource.getResourcePath();
        if (!path.startsWith("textures/")) path = "textures/blocks/" + path;
        if (!path.endsWith(".png")) path += ".png";
        return "assets/" + resource.getResourceDomain() + "/" + path;
    }
}
