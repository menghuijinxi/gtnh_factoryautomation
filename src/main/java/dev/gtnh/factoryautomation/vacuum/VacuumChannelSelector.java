package dev.gtnh.factoryautomation.vacuum;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;

import dev.gtnh.factoryautomation.ae.wireless.NetworkDirectory;
import dev.gtnh.factoryautomation.network.WirelessRequest;
import dev.gtnh.factoryautomation.network.WirelessSnapshot;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;

/** Server backend for the shared selector; every port can manage this independent directory. */
public final class VacuumChannelSelector {

    private final WirelessVacuumBinding binding;
    private List<NetworkDirectory.Entry> catalog;
    private int catalogColor = Integer.MIN_VALUE;

    public VacuumChannelSelector(WirelessVacuumBinding binding) {
        this.binding = binding;
    }

    public WirelessSnapshot handle(EntityPlayerMP player, WirelessRequest request) {
        if (!dev.gtnh.factoryautomation.gui.ContainerWireless.mayConfigure(player, binding.tile())) return null;
        if (request.action == WirelessRequest.RETURN_HATCH) {
            ((MetaTileEntity) ((IGregTechTileEntity) binding.tile()).getMetaTileEntity()).openGui(player);
            return null;
        }
        VacuumNetworkData data = VacuumNetworkData.get();
        NetworkDirectory directory = data.directory();
        binding.registerColor();
        int color = binding.color();
        String error = "";
        UUID id = NetworkDirectory.parseId(request.network);
        if (request.action == WirelessRequest.CREATE) {
            NetworkDirectory.Entry entry = directory.create(player.getUniqueID());
            data.markDirty();
            binding.bind(entry.id, player);
        } else if (request.action == WirelessRequest.BIND) {
            if (id == null || !data.visible(id, color) || !binding.bind(id, player)) error = "denied";
        } else if (request.action == WirelessRequest.UNBIND) {
            binding.bind(null, player);
        } else if (request.action == WirelessRequest.RENAME) {
            if (binding.channel() == null) error = "denied";
            else if (directory.rename(binding.channel(), request.number, request.name)) data.markDirty();
            else error = "number_conflict";
        } else if (request.action == WirelessRequest.DELETE) {
            if (id != null && data.visible(id, color) && directory.delete(id)) {
                data.markDirty();
                WirelessVacuumLinks.refresh();
            } else error = "denied";
        } else if (!WirelessRequest.lists(request.action)) error = "denied";
        WirelessSnapshot result = new WirelessSnapshot();
        result.vacuum = true;
        result.vacuumColor = color;
        result.window = request.window;
        result.network = binding.network() == null ? ""
            : binding.network()
                .toString();
        NetworkDirectory.Entry current = directory.get(binding.channel());
        result.number = current == null ? 0 : current.number;
        result.name = current == null ? "" : current.name;
        result.status = binding.status();
        result.error = error;
        result.search = NetworkDirectory.cleanName(request.search);
        result.catalog = request.action == WirelessRequest.CATALOG;
        boolean colorChanged = catalogColor != color;
        if (result.catalog && (request.page == 0 || catalog == null || colorChanged)) {
            catalog = NetworkDirectory.search(data.visibleEntries(color), "");
            catalogColor = color;
        }
        List<NetworkDirectory.Entry> entries = result.catalog ? catalog
            : NetworkDirectory.search(data.visibleEntries(color), result.search);
        result.total = entries.size();
        int size = result.catalog ? WirelessSnapshot.CATALOG_PAGE_SIZE : WirelessSnapshot.PAGE_SIZE;
        result.page = Math.max(
            0,
            Math.min(result.catalog && colorChanged ? 0 : request.page, Math.max(0, (entries.size() - 1) / size)));
        for (int i = result.page * size; i < Math.min(entries.size(), (result.page + 1) * size); i++) {
            NetworkDirectory.Entry entry = directory.get(entries.get(i).id);
            if (entry != null && data.visible(entry.id, color)) result.rows
                .add(new WirelessSnapshot.Row(entry.number, entry.name, entry.id.toString(), "available", 0, 0, true));
        }
        return result;
    }
}
