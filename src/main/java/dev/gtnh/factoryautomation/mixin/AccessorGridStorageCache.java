package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEStackType;
import appeng.me.cache.GridStorageCache;

/** Exposes the current grid's handler set so the inventory page can omit network-bridging buses. */
@Mixin(value = GridStorageCache.class, remap = false)
public interface AccessorGridStorageCache {

    @Invoker("getInventoryHandler")
    IMEInventoryHandler<?> factoryautomation$getInventoryHandler(IAEStackType<?> type);
}
