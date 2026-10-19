package dev.gtnh.factoryautomation.ae.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.container.AEBaseContainer;
import appeng.parts.AEBasePart;
import appeng.util.Platform;

public final class TerminalAccess {

    private TerminalAccess() {}

    public static PartFactoryTerminal part(Object host) {
        if (host instanceof PartFactoryTerminal part) return part;
        return host instanceof AEBasePart view && view.getHost() != null
            && view.getHost()
                .getPart(view.getSide()) instanceof PartFactoryTerminal part
            && part.owns(host) ? part : null;
    }

    public static ItemStack wireless(Object host) {
        return host instanceof IGuiItemObject item && item.getItemStack() != null
            && item.getItemStack()
                .getItem() instanceof ItemFactoryWirelessTerminal ? item.getItemStack() : null;
    }

    public static boolean supports(Object host) {
        return part(host) != null || wireless(host) != null;
    }

    public static boolean valid(AEBaseContainer container, EntityPlayer player) {
        Object host = container.getTarget();
        PartFactoryTerminal part = part(host);
        if (part != null) return part.available(player);
        ItemStack stack = wireless(host);
        if (stack == null
            || Platform.getItemFromPlayerInventoryBySlotIndex(player, container.getTargetSlotIndex()) != stack)
            return false;
        try {
            return AEApi.instance()
                .registries()
                .wireless()
                .performCheck(stack, player);
        } catch (NumberFormatException malformedBinding) {
            return false;
        }
    }

    public static IGrid require(AEBaseContainer container, SecurityPermissions... permissions) {
        EntityPlayer player = container.getPlayerInv().player;
        if (player.openContainer != container || !valid(container, player)
            || !(container.getTarget() instanceof IActionHost host)
            || host.getActionableNode() == null
            || !host.getActionableNode()
                .isActive())
            throw new dev.gtnh.factoryautomation.ae.pattern.PatternRecipe.Failure("terminal_unavailable");
        IGrid grid = host.getActionableNode()
            .getGrid();
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        for (SecurityPermissions permission : permissions)
            if (security == null || !security.hasPermission(player, permission))
                throw new dev.gtnh.factoryautomation.ae.pattern.PatternRecipe.Failure("forbidden");
        return grid;
    }
}
