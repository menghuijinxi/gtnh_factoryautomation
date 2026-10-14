package dev.gtnh.factoryautomation.ae.pattern;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingPatternDetails;

/** Optional native knowledge-core integration. Arcane assemblers do not accept ME encoded patterns. */
final class ArcanePatterns {

    private ArcanePatterns() {}

    @SuppressWarnings({ "unchecked", "rawtypes" })
    static AutoPatternService.Result install(IGrid grid, EntityPlayer player, PatternRecipe recipe) throws Exception {
        Class<?> assemblerType, handlerType, patternType, arcaneType;
        try {
            assemblerType = Class.forName("thaumicenergistics.common.tiles.TileArcaneAssembler");
            handlerType = Class.forName("thaumicenergistics.common.inventory.HandlerKnowledgeCore");
            patternType = Class.forName("thaumicenergistics.common.integration.tc.ArcaneCraftingPattern");
            arcaneType = Class.forName("thaumcraft.api.crafting.IArcaneRecipe");
        } catch (ClassNotFoundException unavailable) {
            throw new PatternRecipe.Failure("arcane_unavailable");
        }
        InventoryBasic draft = new InventoryBasic("autoArcanePattern", false, 9);
        for (int i = 0; i < 9; i++) draft.setInventorySlotContents(i, recipe.grid[i]);
        Class<?> helperType = Class.forName("thaumicenergistics.common.integration.tc.ArcaneRecipeHelper");
        Object helper = helperType.getField("INSTANCE")
            .get(null);
        IInventory bridge = (IInventory) helperType
            .getMethod("createBridgeInventory", IInventory.class, int.class, int.class)
            .invoke(helper, draft, 0, 9);
        if (!(Boolean) arcaneType.getMethod("matches", IInventory.class, World.class, EntityPlayer.class)
            .invoke(recipe.nativeRecipe, bridge, player.worldObj, player))
            throw new PatternRecipe.Failure("arcane_research_required");
        ItemStack result = (ItemStack) arcaneType.getMethod("getCraftingResult", IInventory.class)
            .invoke(recipe.nativeRecipe, bridge);
        if (!PatternRecipe.same(result, recipe.goal)) throw new PatternRecipe.Failure("recipe_output_changed");
        Object aspects = helperType.getMethod("getRecipeAspectCost", IInventory.class, int.class, int.class, arcaneType)
            .invoke(helper, draft, 0, 9, recipe.nativeRecipe);
        if (aspects == null) throw new PatternRecipe.Failure("unsupported_auto_recipe");
        ICraftingPatternDetails pattern = (ICraftingPatternDetails) patternType
            .getConstructor(Class.forName("thaumcraft.api.aspects.AspectList"), ItemStack.class, Object[].class)
            .newInstance(aspects, result, recipe.grid);
        if (!(Boolean) patternType.getMethod("isPatternValid")
            .invoke(pattern)) throw new PatternRecipe.Failure("unsupported_auto_recipe");
        Method getCore = assemblerType.getMethod("getInternalInventory");
        List<TileEntity> targets = new ArrayList<>();
        for (IGridNode node : grid.getMachines((Class) assemblerType))
            if (node.isActive() && node.getMachine() instanceof TileEntity tile && !tile.isInvalid()) targets.add(tile);
        targets.sort(
            Comparator.comparingInt((TileEntity t) -> t.getWorldObj().provider.dimensionId)
                .thenComparingInt(t -> t.xCoord)
                .thenComparingInt(t -> t.yCoord)
                .thenComparingInt(t -> t.zCoord));
        if (targets.isEmpty()) throw new PatternRecipe.Failure("no_matching_pattern_target");
        TileEntity selected = null;
        ItemStack replacement = null;
        int bestCount = Integer.MAX_VALUE;
        boolean coreFound = false;
        for (TileEntity target : targets) {
            IInventory inventory = (IInventory) getCore.invoke(target);
            ItemStack core = inventory.getStackInSlot(0);
            if (core == null) continue;
            coreFound = true;
            ItemStack copy = core.copy();
            Object handler = handlerType.getConstructor(ItemStack.class)
                .newInstance(copy);
            Object existing = handlerType.getMethod("getPatternForItem", ItemStack.class)
                .invoke(handler, result);
            if (existing != null) {
                if (existing.equals(pattern)) return new AutoPatternService.Result(
                    ((ICraftingPatternDetails) existing).getPattern(),
                    target,
                    target,
                    0,
                    true,
                    true);
                continue;
            }
            int size = ((List<?>) handlerType.getMethod("getPatterns")
                .invoke(handler)).size();
            if (!(Boolean) handlerType.getMethod("hasRoomToStorePattern")
                .invoke(handler)) continue;
            handlerType.getMethod("addPattern", patternType)
                .invoke(handler, pattern);
            // Native replacement of another pattern with the same inputs is deliberately disallowed.
            if (((List<?>) handlerType.getMethod("getPatterns")
                .invoke(handler)).size() != size + 1) continue;
            if (size < bestCount) {
                bestCount = size;
                selected = target;
                replacement = copy;
            }
        }
        if (selected == null)
            throw new PatternRecipe.Failure(coreFound ? "pattern_interfaces_full" : "arcane_core_missing");
        IInventory inventory = (IInventory) getCore.invoke(selected);
        inventory.setInventorySlotContents(0, replacement);
        inventory.markDirty();
        selected.markDirty();
        // The native inventory listener sees a new core object and refreshes the assembler's crafting options next
        // tick.
        return new AutoPatternService.Result(pattern.getPattern(), selected, selected, 0, false, true);
    }
}
