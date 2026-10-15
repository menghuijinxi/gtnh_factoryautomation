package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonObject;

import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;

/** Preserve identities for every registered AE resource type, without linking individual addon mods. */
final class AeWebResources {

    private AeWebResources() {}

    static JsonObject describe(IAEStack<?> stack, long count) {
        if (stack instanceof IAEItemStack) return WebCatalog.describe(((IAEItemStack) stack).getItemStack(), count);
        if (stack instanceof IAEFluidStack) return WebCatalog.describe(((IAEFluidStack) stack).getFluidStack(), count);
        // Inventory counts and crafting flags must not create new identities or invalidate cached PNGs.
        IAEStack<?> identity = stack.copy();
        identity.reset();
        identity.setStackSize(1);
        String type = identity.getStackType()
            .getId();
        String registry = identity.getModId() + ":" + type + ":" + identity.getUnlocalizedName();
        JsonObject row = new JsonObject();
        row.addProperty("registry", registry);
        row.addProperty("mod", identity.getModId());
        row.addProperty("name", identity.getDisplayName());
        row.addProperty("resourceType", type);
        row.addProperty(
            "resourceTypeName",
            identity.getStackType()
                .getDisplayName());
        row.addProperty(
            "unit",
            identity.getStackType()
                .getDisplayUnit());
        row.addProperty("tagged", identity.hasTagCompound());
        row.addProperty("search", identity.getDisplayName() + " " + registry);
        ItemStack recipeItem;
        try {
            recipeItem = identity.getItemStackForNEI();
        } catch (RuntimeException | LinkageError unavailable) {
            recipeItem = null;
        }
        return WebCatalog.describeResource(identity.toNBTGeneric(), row, recipeItem, count);
    }

    static IAEStack<?> stack(String key) {
        NBTTagCompound identity = WebCatalog.resourceIdentity(key);
        if (identity != null) {
            IAEStack<?> stack = IAEStack.fromNBTGeneric(identity);
            if (stack == null) throw new WebFailure(404, "item_not_found");
            return stack;
        }
        FluidStack fluid = WebCatalog.fluid(key);
        return fluid == null ? AEItemStack.create(WebCatalog.stack(key)) : AEFluidStack.create(fluid);
    }
}
