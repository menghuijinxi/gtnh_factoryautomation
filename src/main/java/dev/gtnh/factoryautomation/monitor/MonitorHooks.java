package dev.gtnh.factoryautomation.monitor;

import java.util.function.Consumer;

import net.minecraft.world.chunk.Chunk;

/** Early Minecraft mixins must not initialize GT, the monitor service, or an optional mod during class loading. */
public final class MonitorHooks {

    public static Consumer<Chunk> changed;
    public static Runnable paused;

    public static void paused() {
        Runnable listener = paused;
        if (listener != null) listener.run();
    }

    public static void changed(Chunk chunk) {
        Consumer<Chunk> listener = changed;
        if (listener != null && chunk.worldObj != null && !chunk.worldObj.isRemote) listener.accept(chunk);
    }

    private MonitorHooks() {}
}
