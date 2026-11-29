package gomacraft.utility.mixin.emi_ars_craft_history;

import gomacraft.utility.Features;
import gomacraft.utility.emiars.EmiArsFeatures;
import gomacraft.utility.emiars.client.ArsCraftHistory;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 画面のクリックの頭で、Ars Nouveau の保管の書見台の作業台の出力の欄の Shift + クリックなら、そのレシピを EMI のクラフト
 * 履歴に足す(#97)。
 *
 * <p>⚠ 当て先はバニラの画面(書見台の画面は {@code slotClicked} を書き直しているが、頭で親を呼ぶ —— Ars Nouveau 5.13.5 の
 * jar で確かめた)。見るだけで、クリックの処理は変えない。書見台でないクリックは、型を 1 回見て返る。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenArsCraftHistoryMixin {
    @Group(name = "gomacraft_utility$emi_ars_craft_history$slot_clicked", min = 1)
    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ClickType;)V",
            at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordArsCraft(Slot slot, int slotId, int mouseButton, ClickType clickType,
            CallbackInfo ci) {
        if (slot == null) {
            return;
        }
        Features.guard(EmiArsFeatures.CRAFT_HISTORY, () -> ArsCraftHistory.onSlotClicked(
                ((AbstractContainerScreen<?>) (Object) this).getMenu(), slot, clickType));
    }
}
