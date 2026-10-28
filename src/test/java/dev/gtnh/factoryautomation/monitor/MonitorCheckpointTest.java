package dev.gtnh.factoryautomation.monitor;

import static org.junit.Assert.*;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class MonitorCheckpointTest {

    @Test
    public void unsupportedCheckpointCannotBeOverwrittenWithEmptyData() {
        MonitorData data = new MonitorData("test");
        NBTTagCompound future = new NBTTagCompound();
        future.setInteger("version", 99);
        assertThrows(IllegalArgumentException.class, () -> data.readFromNBT(future));
        assertThrows(IllegalStateException.class, () -> data.writeToNBT(new NBTTagCompound()));
    }

    @Test
    public void corruptQuantityCannotBeOverwrittenWithPartiallyLoadedData() {
        MonitorData original = new MonitorData("test");
        NBTTagCompound identity = new NBTTagCompound();
        identity.setString("registry", "test:iron");
        original.ledger.record("p:test", MonitorResource.load(identity), true, 1);
        NBTTagCompound tag = new NBTTagCompound();
        original.writeToNBT(tag);
        tag.getCompoundTag("production")
            .getTagList("rows", 10)
            .getCompoundTagAt(0)
            .setString("produced", "-1");
        MonitorData loaded = new MonitorData("test");
        assertThrows(IllegalArgumentException.class, () -> loaded.readFromNBT(tag));
        assertThrows(IllegalStateException.class, () -> loaded.writeToNBT(new NBTTagCompound()));
    }
}
