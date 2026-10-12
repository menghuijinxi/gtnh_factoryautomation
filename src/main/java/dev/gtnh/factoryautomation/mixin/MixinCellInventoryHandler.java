package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import appeng.api.storage.ICellInventory;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.me.storage.CellInventoryHandler;
import appeng.util.item.AEItemStackType;
import dev.gtnh.factoryautomation.ae.CategoryCardSettings;
import dev.gtnh.factoryautomation.ae.CategoryCards;
import dev.gtnh.factoryautomation.ae.CategoryPartitionList;

@Mixin(value = CellInventoryHandler.class, remap = false)
public abstract class MixinCellInventoryHandler {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void factoryautomation$categoryPartition(IMEInventory<?> inventory, IAEStackType<?> type,
        CallbackInfo callback) {
        if (type != AEItemStackType.ITEM_STACK_TYPE) return;
        CellInventoryHandler<IAEItemStack> handler = (CellInventoryHandler<IAEItemStack>) (Object) this;
        ICellInventory<IAEItemStack> cell = handler.getCellInv();
        net.minecraft.item.ItemStack card = cell == null ? null : CategoryCards.installed(cell.getUpgradesInventory());
        if (card != null) handler.setPartitionList(new CategoryPartitionList(CategoryCardSettings.read(card)));
    }
}
