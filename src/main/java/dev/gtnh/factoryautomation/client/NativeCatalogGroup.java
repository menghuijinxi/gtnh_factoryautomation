package dev.gtnh.factoryautomation.client;

import java.nio.charset.StandardCharsets;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import codechicken.nei.CollapsibleItems;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import dev.gtnh.webaccount.PresentationData;
import gregtech.api.util.GTUtility;

/** Reads the loaded NEI filters without changing the player's collapse preferences. */
@SideOnly(Side.CLIENT)
final class NativeCatalogGroup {

    final String id, name;

    private NativeCatalogGroup(String id, String name) {
        this.id = id;
        this.name = name;
    }

    static NativeCatalogGroup find(ItemStack item, FluidStack fluid) {
        try {
            if (CollapsibleItems.isEmpty()) return null;
            ItemStack stack = fluid == null ? item : GTUtility.getFluidDisplayStack(fluid, false);
            if (stack == null) return null;
            // The pinned NEI exposes membership publicly, but keeps the stable filter GUID in its group list.
            java.lang.reflect.Field field = CollapsibleItems.class.getDeclaredField("groups");
            field.setAccessible(true);
            List<?> groups = (List<?>) field.get(null);
            int index = CollapsibleItems.getGroupIndex(stack);
            if (index < 0) {
                CollapsibleItems.putItem(stack);
                index = CollapsibleItems.getGroupIndex(stack);
            }
            if (index < 0 || index >= groups.size()) return null;
            Object group = groups.get(index);
            java.lang.reflect.Field identity = group.getClass()
                .getField("guid");
            identity.setAccessible(true);
            String guid = (String) identity.get(group);
            if (guid == null || guid.isEmpty()) return null;
            String name = CollapsibleItems.getDisplayName(index);
            if (name == null) name = "";
            return new NativeCatalogGroup(
                PresentationData.hash(("nei-group:" + guid).getBytes(StandardCharsets.UTF_8)),
                name.length() > 256 ? name.substring(0, 256) : name);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // An optional or incompatible NEI must not disable ordinary names and icons.
        }
        return null;
    }
}
