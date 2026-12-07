package dev.gtnh.factoryautomation.mixin;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import appeng.api.networking.IGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.ITerminalHost;
import appeng.api.storage.data.IAEStackType;
import appeng.container.implementations.ContainerMEMonitorable;
import appeng.me.cache.GridStorageCache;
import dev.gtnh.factoryautomation.ae.terminal.TerminalPreferences;
import dev.gtnh.factoryautomation.ae.terminal.TerminalSubnetMonitor;
import dev.gtnh.factoryautomation.ae.terminal.TerminalSubnetView;

/** Gives each factory inventory container a private direct-network view monitor. */
@Mixin(value = ContainerMEMonitorable.class, remap = false)
public abstract class MixinFactoryTerminalSubnetView {

    @Unique
    private String factoryautomation$selection;
    @Unique
    private IGrid factoryautomation$root;
    @Unique
    private IGrid factoryautomation$view;
    @Unique
    private long factoryautomation$lastTopologyCheck = Long.MIN_VALUE;
    @Unique
    private Map<IAEStackType<?>, TerminalSubnetMonitor<?>> factoryautomation$views;

    @Redirect(
        method = "<init>(Lnet/minecraft/entity/player/InventoryPlayer;Lappeng/api/storage/ITerminalHost;Z)V",
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/ITerminalHost;getMEMonitor(Lappeng/api/storage/data/IAEStackType;)Lappeng/api/storage/IMEMonitor;"))
    private IMEMonitor<?> factoryautomation$initialMonitor(ITerminalHost host, IAEStackType<?> type) {
        return factoryautomation$inventoryMonitor(host, type);
    }

    @Redirect(
        method = "detectAndSendChanges",
        remap = true,
        at = @At(
            value = "INVOKE",
            target = "Lappeng/api/storage/ITerminalHost;getMEMonitor(Lappeng/api/storage/data/IAEStackType;)Lappeng/api/storage/IMEMonitor;",
            remap = false))
    private IMEMonitor<?> factoryautomation$currentMonitor(ITerminalHost host, IAEStackType<?> type) {
        return factoryautomation$inventoryMonitor(host, type);
    }

    @Unique
    private IMEMonitor<?> factoryautomation$inventoryMonitor(ITerminalHost host, IAEStackType<?> type) {
        IMEMonitor<?> original = host.getMEMonitor(type);
        if (!TerminalSubnetView.isInventoryPage(this)) return original;

        ContainerMEMonitorable container = (ContainerMEMonitorable) (Object) this;
        var player = container.getPlayerInv().player;
        String selection = TerminalPreferences.inventorySubnet(player);
        IGrid root = TerminalSubnetView.root(host);
        if (!Objects.equals(selection, factoryautomation$selection) || root != factoryautomation$root) {
            factoryautomation$selection = selection;
            factoryautomation$root = root;
            factoryautomation$view = TerminalSubnetView.resolve(root, player, selection);
            factoryautomation$lastTopologyCheck = Long.MIN_VALUE;
            views().clear();
        }
        if (selection == null || selection.isEmpty() || factoryautomation$view == null) return original;

        IGrid view = factoryautomation$view;
        if (view != root) {
            long tick = player.worldObj.getTotalWorldTime();
            boolean topologyCheck = factoryautomation$lastTopologyCheck == Long.MIN_VALUE
                || tick - factoryautomation$lastTopologyCheck >= 20;
            if (!TerminalSubnetView.canView(view, player)
                || topologyCheck && TerminalSubnetView.resolve(root, player, selection) != view) {
                factoryautomation$view = null;
                views().clear();
                return original;
            }
            if (topologyCheck) factoryautomation$lastTopologyCheck = tick;
        }
        if (view == root) {
            return monitor(type, original, (GridStorageCache) root.getCache(IStorageGrid.class));
        }
        IStorageGrid storage = view.getCache(IStorageGrid.class);
        IMEMonitor<?> selected = storage == null ? null : storage.getMEMonitor(type);
        if (selected == null) return original;
        return monitor(type, selected, (GridStorageCache) storage);
    }

    @Unique
    private IMEMonitor<?> monitor(IAEStackType<?> type, IMEMonitor<?> source, GridStorageCache storage) {
        if (storage == null || source == null) return source;
        TerminalSubnetMonitor<?> current = views().get(type);
        if (current != null && current.source() == source) return current;
        TerminalSubnetMonitor<?> created = create(storage, type);
        views().put(type, created);
        return created;
    }

    @Unique
    private Map<IAEStackType<?>, TerminalSubnetMonitor<?>> views() {
        if (factoryautomation$views == null) factoryautomation$views = new IdentityHashMap<>();
        return factoryautomation$views;
    }

    @Unique
    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static TerminalSubnetMonitor<?> create(GridStorageCache storage, IAEStackType<?> type) {
        return new TerminalSubnetMonitor(storage, type);
    }
}
