package gomacraft.utility.mixin.emi_create_order;

import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emicreate.EmiCreateFeatures;
import gomacraft.utility.emicreate.client.CreateQuickOrder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * EMI がクリックを扱う前に、この Mod の注文へ足す操作(既定は Alt + 左クリック)を見る(#125)。Create の Stock Keeper の画面を
 * 開いているときだけ扱い、扱ったら EMI には渡さない。ほかの仕組みの同じ mixin とは、開いている画面で分かれる。
 */
@Mixin(EmiScreenManager.class)
public abstract class EmiScreenManagerCreateMixin {
    @Group(name = "gomacraft_utility$emi_create_order$mouse_clicked", min = 1)
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$createOrder(
            double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiCreateFeatures.ORDER, () -> CreateQuickOrder.onMouseClicked(mouseX, mouseY, button), false)) {
            cir.setReturnValue(true);
        }
    }

    /** 操作をキーボードのキーに割り当て直したとき用。 */
    @Group(name = "gomacraft_utility$emi_create_order$key_pressed", min = 1)
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$createOrderKey(
            int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiCreateFeatures.ORDER, () -> CreateQuickOrder.onKeyPressed(keyCode, scanCode), false)) {
            cir.setReturnValue(true);
        }
    }
}
