package dev.gtnh.factoryautomation.ae.wireless;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;
import mcp.mobius.waila.api.IWailaDataProvider;
import mcp.mobius.waila.api.IWailaRegistrar;

/** Waila receives only a small server-authored description, never client access to the global network directory. */
public final class WirelessWaila implements IWailaDataProvider {

    public static final String TAG = "factoryWirelessInfo";

    public static void register(IWailaRegistrar registrar) {
        WirelessWaila provider = new WirelessWaila();
        registrar.registerBodyProvider(provider, TileEntity.class);
        registrar.registerNBTProvider(provider, TileEntity.class);
        registrar.registerHeadProvider(provider, BlockWirelessDevice.class);
        registrar.registerStackProvider(provider, BlockWirelessDevice.class);
    }

    public static NBTTagCompound describe(UUID id, NetworkDirectory.Entry entry, String status) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("bound", id != null);
        tag.setBoolean("exists", entry != null);
        tag.setInteger("number", entry == null ? 0 : entry.number);
        tag.setString("name", entry == null ? "" : entry.name);
        tag.setString("status", status);
        return tag;
    }

    public static void describeChannels(NBTTagCompound tag, WirelessChannels.Usage usage) {
        tag.setBoolean("channels", true);
        tag.setInteger("usedChannels", usage.used);
        tag.setInteger("totalChannels", usage.total);
    }

    public static void describeEnergy(NBTTagCompound tag, double rate) {
        tag.setBoolean("energyReceiver", true);
        tag.setDouble("transferRate", rate);
    }

    @Override
    public NBTTagCompound getNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x,
        int y, int z) {
        var vacuum = dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.of(tile);
        if (vacuum != null) {
            var data = dev.gtnh.factoryautomation.vacuum.VacuumNetworkData.get();
            NBTTagCompound info = describe(
                vacuum.network(),
                data.directory()
                    .get(vacuum.channel()),
                vacuum.status());
            info.setBoolean("vacuum", true);
            tag.setTag(TAG, info);
            return tag;
        }
        WirelessBinding binding = WirelessRuntime.binding(tile);
        if (binding == null && !(tile instanceof TileNetworkAccessPoint)) return tag;
        UUID id = binding == null ? ((TileNetworkAccessPoint) tile).network() : binding.network();
        String status = binding == null ? ((TileNetworkAccessPoint) tile).status() : binding.status();
        WirelessNetworkData data = WirelessNetworkData.get();
        NetworkDirectory.Entry entry = binding != null && !data.worldId()
            .equals(binding.world()) ? null
                : data.directory()
                    .get(id);
        NBTTagCompound info = describe(id, entry, status);
        if (tile instanceof TileNetworkAccessPoint point) describeChannels(
            info,
            new WirelessChannels().usage(
                java.util.Collections.singletonList(
                    point.getProxy()
                        .getNode())));
        if (tile instanceof TileWirelessEnergyReceiver receiver) describeEnergy(info, receiver.transferRate());
        tag.setTag(TAG, info);
        return tag;
    }

    @Override
    public List<String> getWailaBody(ItemStack stack, List<String> lines, IWailaDataAccessor accessor,
        IWailaConfigHandler config) {
        NBTTagCompound data = accessor.getNBTData();
        if (!data.hasKey(TAG, 10)) return lines;
        NBTTagCompound info = data.getCompoundTag(TAG);
        String network = !info.getBoolean("bound") ? text("status.unbound")
            : !info.getBoolean("exists") ? text("status.missing")
                : "#" + info.getInteger("number")
                    + (info.getString("name")
                        .isEmpty() ? "" : "  " + info.getString("name"));
        lines.add(
            EnumChatFormatting.AQUA + StatCollector.translateToLocalFormatted(
                info.getBoolean("vacuum") ? "factoryautomation.vacuum.waila_channel"
                    : info.getBoolean("energyReceiver") ? "factoryautomation.wireless.energy_source"
                        : "factoryautomation.wireless.waila_network",
                network));
        lines.add(
            EnumChatFormatting.GRAY + StatCollector.translateToLocalFormatted(
                "factoryautomation.wireless.waila_status",
                info.getBoolean("vacuum")
                    ? StatCollector
                        .translateToLocal("factoryautomation.vacuum.channel.status." + info.getString("status"))
                    : text("status." + info.getString("status"))));
        if (info.getBoolean("channels")) lines.add(
            EnumChatFormatting.GREEN + StatCollector.translateToLocalFormatted(
                "factoryautomation.wireless.channels",
                new WirelessChannels.Usage(info.getInteger("usedChannels"), info.getInteger("totalChannels"))
                    .format()));
        if (info.getBoolean("energyReceiver")) lines.add(
            EnumChatFormatting.GREEN + StatCollector.translateToLocalFormatted(
                "factoryautomation.wireless.energy_rate",
                String.format(java.util.Locale.ROOT, "%.2f", info.getDouble("transferRate"))));
        return lines;
    }

    private static String text(String key) {
        return StatCollector.translateToLocal("factoryautomation.wireless." + key);
    }

    @Override
    public ItemStack getWailaStack(IWailaDataAccessor accessor, IWailaConfigHandler config) {
        return accessor.getBlock() instanceof BlockWirelessDevice block ? new ItemStack(block) : null;
    }

    @Override
    public List<String> getWailaHead(ItemStack stack, List<String> lines, IWailaDataAccessor accessor,
        IWailaConfigHandler config) {
        if (accessor.getBlock() instanceof BlockWirelessDevice block && !lines.isEmpty()) lines.set(
            0,
            block.type()
                .stack()
                .getDisplayName());
        return lines;
    }

    @Override
    public List<String> getWailaTail(ItemStack stack, List<String> lines, IWailaDataAccessor accessor,
        IWailaConfigHandler config) {
        return lines;
    }
}
