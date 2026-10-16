package dev.gtnh.factoryautomation.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonObject;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.webaccount.PresentationData;

/** Ordinary mod naming and tooltip entry points, without any texture rendering. */
@SideOnly(Side.CLIENT)
final class NativePresentationText {

    final ItemStack item;
    final FluidStack fluid;
    final NativeRecipeCategory category;
    final Runnable resourceDraw;
    final PresentationData data;

    NativePresentationText(JsonObject descriptor) throws Exception {
        NBTTagCompound tag = descriptor.has("nbt") ? CompressedStreamTools.func_152457_a(
            java.util.Base64.getDecoder()
                .decode(
                    descriptor.get("nbt")
                        .getAsString()),
            new net.minecraft.nbt.NBTSizeTracker(1048576)) : null;
        List<String> lines = new ArrayList<>();
        Runnable draw = null;
        String name;
        if (descriptor.has("recipeCategory")) {
            String id = descriptor.get("recipeCategory")
                .getAsString();
            name = net.minecraft.util.StatCollector.translateToLocal(id);
            if (name.equals(id) && descriptor.has("defaultName")) name = descriptor.get("defaultName")
                .getAsString();
            category = new NativeRecipeCategory(id);
            item = category.item;
            fluid = null;
            if (item != null) {
                lines.add(item.getDisplayName());
                try {
                    for (Object line : item.getTooltip(Minecraft.getMinecraft().thePlayer, false)) {
                        if (lines.size() >= 24) break;
                        String value = String.valueOf(line);
                        lines.add(value.length() > 256 ? value.substring(0, 256) : value);
                    }
                } catch (RuntimeException | LinkageError unsupported) {
                    // A broken machine tooltip must not prevent the category title from being translated.
                }
            }
        } else if (descriptor.has("aeResource")) {
            NativeAeResource resource = new NativeAeResource(tag);
            category = null;
            item = resource.tooltipItem();
            fluid = null;
            name = resource.name();
            draw = resource::draw;
            if (item != null) try {
                for (Object line : item.getTooltip(Minecraft.getMinecraft().thePlayer, false)) {
                    if (lines.size() >= 24) break;
                    String value = String.valueOf(line);
                    lines.add(value.length() > 256 ? value.substring(0, 256) : value);
                }
            } catch (RuntimeException | LinkageError unavailable) {
                // Native drawing and localized naming do not require a NEI representation.
            }
        } else if (descriptor.has("fluid")) {
            category = null;
            net.minecraftforge.fluids.Fluid definition = FluidRegistry.getFluid(
                descriptor.get("fluid")
                    .getAsString());
            if (definition == null) throw new IllegalArgumentException();
            fluid = new FluidStack(definition, 1000, tag);
            item = null;
            name = fluid.getLocalizedName();
        } else {
            category = null;
            Item definition = (Item) Item.itemRegistry.getObject(
                descriptor.get("registry")
                    .getAsString());
            if (definition == null) throw new IllegalArgumentException();
            item = new ItemStack(
                definition,
                1,
                descriptor.get("meta")
                    .getAsInt());
            fluid = null;
            item.setTagCompound(tag);
            name = item.getDisplayName();
            try {
                List<?> tooltip = item.getTooltip(Minecraft.getMinecraft().thePlayer, false);
                if (!tooltip.isEmpty()) name = String.valueOf(tooltip.get(0));
                for (int i = 1; i < tooltip.size() && lines.size() < 24; i++) {
                    String line = String.valueOf(tooltip.get(i));
                    lines.add(line.length() > 256 ? line.substring(0, 256) : line);
                }
            } catch (RuntimeException | LinkageError unsupported) {
                // A broken tooltip must not prevent uploading the ordinary localized name.
            }
        }
        resourceDraw = draw;
        if (name.length() > 256) name = name.substring(0, 256);
        NativeCatalogGroup group = category == null && !descriptor.has("aeResource")
            ? NativeCatalogGroup.find(item, fluid)
            : null;
        while (true) {
            PresentationData value;
            try {
                value = new PresentationData(
                    name,
                    lines,
                    group == null ? "" : group.id,
                    group == null ? "" : group.name);
            } catch (IllegalArgumentException tooLong) {
                if (lines.isEmpty()) throw tooLong;
                lines.remove(lines.size() - 1);
                continue;
            }
            data = value;
            break;
        }
    }
}
