package gomacraft.utility.mixin.emi_occ_craft_history;

import gomacraft.utility.Features;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.emiocc.client.OccCraftHistory;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 画面のクリックの頭で、Occultism の倉庫の端末の作業台の出力の欄から取るクリックなら、そのレシピを EMI のクラフト
 * 履歴に足す(#124)。
 *
 * <p>⚠ 当て先はバニラの画面(端末の画面は {@code slotClicked} を書き直していない —— 1.227.0 の jar で確かめた)。見るだけで、
 * クリックの処理は変えない。端末でないクリックは、型を 1 回見て返る。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenOccCraftHistoryMixin {
    @Group(name = "gomacraft_utility$emi_occ_craft_history$slot_clicked", min = 1)
    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ClickType;)V",
            at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordOccCraft(Slot slot, int slotId, int mouseButton, ClickType clickType,
            CallbackInfo ci) {
        if (slot == null) {
            return;
        }
        Features.guard(EmiOccFeatures.CRAFT_HISTORY, () -> OccCraftHistory.onSlotClicked(
                ((AbstractContainerScreen<?>) (Object) this).getMenu(), slot, mouseButton, clickType));
    }
}
