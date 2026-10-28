package dev.gtnh.factoryautomation.monitor;

import net.minecraft.nbt.NBTTagCompound;

/** Save-local identity. Runtime jobs additionally carry their chunk instance. */
public final class MachineLocation implements Comparable<MachineLocation> {

    public final int dimension, x, y, z;

    public MachineLocation(int dimension, int x, int y, int z) {
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public String chunk() {
        return dimension + ":" + (x >> 4) + ":" + (z >> 4);
    }

    public NBTTagCompound save() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("dim", dimension);
        tag.setInteger("x", x);
        tag.setInteger("y", y);
        tag.setInteger("z", z);
        return tag;
    }

    public static MachineLocation load(NBTTagCompound tag) {
        return new MachineLocation(
            tag.getInteger("dim"),
            tag.getInteger("x"),
            tag.getInteger("y"),
            tag.getInteger("z"));
    }

    @Override
    public String toString() {
        return dimension + ":" + x + ":" + y + ":" + z;
    }

    @Override
    public int compareTo(MachineLocation other) {
        int result = Integer.compare(dimension, other.dimension);
        if (result == 0) result = Integer.compare(x, other.x);
        if (result == 0) result = Integer.compare(y, other.y);
        return result == 0 ? Integer.compare(z, other.z) : result;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof MachineLocation p)) return false;
        return dimension == p.dimension && x == p.x && y == p.y && z == p.z;
    }

    @Override
    public int hashCode() {
        return (((dimension * 31) + x) * 31 + y) * 31 + z;
    }
}
