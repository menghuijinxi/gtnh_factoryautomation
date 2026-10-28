package dev.gtnh.factoryautomation.monitor;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

/** Stable complete identity; NBT equality checks collisions, count never participates. */
public final class MonitorResource {

    public final boolean fluid;
    public final String registry;
    public final int damage;
    private final NBTTagCompound nbt;
    private final int hash;

    private MonitorResource(boolean fluid, String registry, int damage, NBTTagCompound nbt) {
        this.fluid = fluid;
        this.registry = registry;
        this.damage = damage;
        this.nbt = nbt == null ? null : (NBTTagCompound) nbt.copy();
        hash = 31 * (31 * registry.hashCode() + damage) + (this.nbt == null ? 0 : this.nbt.hashCode())
            + (fluid ? 1 : 0);
    }

    public static MonitorResource item(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        Object name = Item.itemRegistry.getNameForObject(stack.getItem());
        return name == null ? null
            : new MonitorResource(false, name.toString(), stack.getItemDamage(), stack.getTagCompound());
    }

    public static MonitorResource fluid(FluidStack stack) {
        if (stack == null || stack.getFluid() == null) return null;
        return new MonitorResource(
            true,
            stack.getFluid()
                .getName(),
            0,
            stack.tag);
    }

    public NBTTagCompound save() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("fluid", fluid);
        tag.setString("registry", registry);
        tag.setInteger("damage", damage);
        if (nbt != null) tag.setTag("nbt", nbt.copy());
        return tag;
    }

    public static MonitorResource load(NBTTagCompound tag) {
        return new MonitorResource(
            tag.getBoolean("fluid"),
            tag.getString("registry"),
            tag.getInteger("damage"),
            tag.hasKey("nbt", 10) ? tag.getCompoundTag("nbt") : null);
    }

    public ItemStack item() {
        Item item = (Item) Item.itemRegistry.getObject(registry);
        if (fluid || item == null) return null;
        ItemStack stack = new ItemStack(item, 1, damage);
        if (nbt != null) stack.setTagCompound((NBTTagCompound) nbt.copy());
        return stack;
    }

    public String name() {
        try {
            if (fluid) {
                net.minecraftforge.fluids.Fluid f = FluidRegistry.getFluid(registry);
                if (f != null) return f.getLocalizedName(new FluidStack(f, 1, nbt));
            } else {
                ItemStack stack = item();
                if (stack != null) return stack.getDisplayName();
            }
        } catch (RuntimeException ignored) {}
        return registry;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof MonitorResource r)) return false;
        return fluid == r.fluid && damage == r.damage
            && registry.equals(r.registry)
            && java.util.Objects.equals(nbt, r.nbt);
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
