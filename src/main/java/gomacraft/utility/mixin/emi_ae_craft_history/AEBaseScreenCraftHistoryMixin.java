package gomacraft.utility.mixin.emi_ae_craft_history;

import appeng.client.gui.AEBaseScreen;
import appeng.menu.AEBaseMenu;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.emiae.client.CraftHistory;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AE2 の画面のクリックの頭で、クラフトターミナルの出力の欄のクリックなら、そのレシピを EMI のクラフト履歴に足す。
 *
 * <p>⚠ 見るだけ。クリックの処理(サーバへ送る操作)は変えない。なぜ取り出しの処理ではなくクリックに当てるかは
 * {@link CraftHistory}。
 */
@Mixin(AEBaseScreen.class)
public abstract class AEBaseScreenCraftHistoryMixin {
    @Group(name = "gomacraft_utility$emi_ae_craft_history$slot_clicked", min = 1)
    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ClickType;)V",
            at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordCraft(Slot slot, int slotIdx, int mouseButton, ClickType clickType,
            CallbackInfo ci) {
        Features.guard(EmiAeFeatures.CRAFT_HISTORY, () -> {
            if (((AbstractContainerScreen<?>) (Object) this).getMenu() instanceof AEBaseMenu menu) {
                CraftHistory.onSlotClicked(menu, slot, clickType);
            }
        });
    }
}
