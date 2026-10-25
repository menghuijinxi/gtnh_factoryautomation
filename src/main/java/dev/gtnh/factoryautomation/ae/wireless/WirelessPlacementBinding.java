package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.world.BlockEvent;

import org.lwjgl.input.Keyboard;

import com.gtnewhorizon.gtnhlib.keybind.SyncedKeybind;

import dev.gtnh.factoryautomation.gui.ContainerWireless;
import dev.gtnh.factoryautomation.toolbag.ToolBagContents;
import dev.gtnh.factoryautomation.toolbag.ToolBagRuntime;

/** Read carried cards and our tool bags without querying remote storage or consuming the card. */
public final class WirelessPlacementBinding {

    private static boolean enabled = true;
    private static final List<Placement> pending = new ArrayList<>();
    private static SyncedKeybind leftControl;
    private static SyncedKeybind rightControl;

    private WirelessPlacementBinding() {}

    /** Register on both sides in the same lifecycle phase so GTNHLib can synchronize the modifier. */
    public static void init() {
        leftControl = SyncedKeybind.create(Keyboard.KEY_LCONTROL);
        rightControl = SyncedKeybind.create(Keyboard.KEY_RCONTROL);
    }

    public static void configure(Configuration config) {
        enabled = config.getBoolean(
            "autoBindFromFirstMemoryCard",
            "behavior",
            true,
            "Automatically bind placed wireless AE devices and GT hatches using the first AE memory card in the "
                + "player's hotbar, then main backpack (slots 0-35), then carried Universal Tool Bags. "
                + "Never searches AE storage or other inventories. "
                + "An invalid first card does not fall back to later cards. Restart to apply changes.");
    }

    static ItemStack firstCard(ItemStack[] inventory) {
        if (!enabled) return null;
        for (ItemStack stack : inventory) {
            if (stack != null && stack.stackSize > 0 && WirelessMemoryCards.isCard(stack)) return stack;
        }
        return null;
    }

    static ItemStack firstCard(EntityPlayer player) {
        ItemStack loose = firstCard(player.inventory.mainInventory);
        if (loose != null || !enabled) return loose;
        for (ItemStack bag : ToolBagRuntime.carriedBags(player)) {
            ToolBagContents contents = ToolBagContents.read(bag);
            for (int slot = 0; slot < ToolBagContents.SIZE; slot++) {
                ItemStack stack = contents.get(slot);
                if (WirelessMemoryCards.isCard(stack)) return stack;
            }
        }
        return null;
    }

    static ItemStack placementCard(EntityPlayer player) {
        if (player instanceof EntityPlayerMP && leftControl != null
            && (leftControl.isKeyDown(player) || rightControl.isKeyDown(player))) return null;
        return firstCard(player);
    }

    public static void placed(BlockEvent.PlaceEvent event) {
        if (dev.gtnh.factoryautomation.blueprint.BlueprintPlacement.active()) return;
        if (!enabled || event.isCanceled() || event.world.isRemote || event.player == null) return;
        if (event instanceof BlockEvent.MultiPlaceEvent multi) {
            for (BlockSnapshot snapshot : multi.getReplacedBlockSnapshots()) {
                queue(event, snapshot.x, snapshot.y, snapshot.z);
            }
        } else queue(event, event.x, event.y, event.z);
    }

    private static void queue(BlockEvent.PlaceEvent event, int x, int y, int z) {
        WirelessBinding binding = WirelessRuntime.binding(event.world.getTileEntity(x, y, z));
        var vacuum = dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.of(event.world.getTileEntity(x, y, z));
        if (binding == null && vacuum == null) return;
        ItemStack card = placementCard(event.player);
        if (card != null) pending.add(new Placement(event, binding, vacuum, card.copy()));
    }

    /** Wait until placement has finished so later event cancellation and rollback cannot bind a removed block. */
    public static void tick() {
        for (Placement placement : pending) {
            BlockEvent.PlaceEvent event = placement.event;
            TileEntity tile = placement.vacuum == null ? placement.binding.endpoint()
                .tile() : placement.vacuum.tile();
            if (!enabled || event.isCanceled()
                || !ContainerWireless.mayConfigure(event.player, tile)
                || WirelessRuntime.binding(tile) != placement.binding
                || dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding.of(tile) != placement.vacuum) continue;
            if (placement.vacuum != null) {
                UUID id = dev.gtnh.factoryautomation.vacuum.VacuumMemoryCards.readNetwork(placement.card);
                if (id != null) placement.vacuum.bind(id, event.player);
                continue;
            }
            UUID id = WirelessMemoryCards.readNetwork(
                placement.card,
                WirelessNetworkData.get(),
                entry -> WirelessRuntime.visible(entry, event.player));
            if (id != null) placement.binding.bind(id, event.player);
        }
        clear();
    }

    public static void clear() {
        pending.clear();
    }

    private static final class Placement {

        private final BlockEvent.PlaceEvent event;
        private final WirelessBinding binding;
        private final dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding vacuum;
        private final ItemStack card;

        private Placement(BlockEvent.PlaceEvent event, WirelessBinding binding,
            dev.gtnh.factoryautomation.vacuum.WirelessVacuumBinding vacuum, ItemStack card) {
            this.event = event;
            this.binding = binding;
            this.vacuum = vacuum;
            this.card = card;
        }
    }
}
