package gomacraft.utility.mixin.emi_rs_craft_history;

import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.client.RsCraftHistory;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 画面のクリックの頭で、Refined Storage の作業台の格子の出力の欄のクリックなら、そのレシピを EMI のクラフト履歴に足す(#89)。
 *
 * <p>⚠ 当て先はバニラの画面(Refined Storage の画面は {@code slotClicked} を書き直していない)。見るだけで、クリックの処理は
 * 変えない。Refined Storage の作業台の格子でないクリックは、型を 1 回見て返る。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenRsCraftHistoryMixin {
    @Group(name = "gomacraft_utility$emi_rs_craft_history$slot_clicked", min = 1)
    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ClickType;)V",
            at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordRsCraft(Slot slot, int slotId, int mouseButton, ClickType clickType,
            CallbackInfo ci) {
        if (slot == null) {
            return;
        }
        Features.guard(EmiRsFeatures.CRAFT_HISTORY, () -> RsCraftHistory.onSlotClicked(
                ((AbstractContainerScreen<?>) (Object) this).getMenu(), slot, clickType));
    }
}
