package gomacraft.utility.mixin.emi_qio_craft_history;

import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.emiqio.client.QioCraftHistory;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 画面のクリックの頭で、QIO の画面の作業台の窓の出力の欄から取るクリックなら、そのレシピを EMI のクラフト履歴に足す(#121)。
 *
 * <p>⚠ 当て先はバニラの画面(QIO の画面の窓の欄のクリックは、Mekanism の {@code VirtualSlotContainerScreen#slotClicked(Slot, int)}
 * からこの 4 つの引数の {@code slotClicked} へ渡り、Mekanism の画面はこれを書き直していない —— Mekanism 10.7.19 の jar で確かめた)。
 * 見るだけで、クリックの処理は変えない。QIO の画面でないクリックは、型を 1 回見て返る。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenQioCraftHistoryMixin {
    @Group(name = "gomacraft_utility$emi_qio_craft_history$slot_clicked", min = 1)
    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ClickType;)V",
            at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordQioCraft(Slot slot, int slotId, int mouseButton, ClickType clickType,
            CallbackInfo ci) {
        if (slot == null) {
            return;
        }
        Features.guard(EmiQioFeatures.CRAFT_HISTORY, () -> QioCraftHistory.onSlotClicked(
                ((AbstractContainerScreen<?>) (Object) this).getMenu(), slot, mouseButton, clickType));
    }
}
