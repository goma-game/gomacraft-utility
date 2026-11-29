package gomacraft.utility.mixin.emi_ars_quick_take;

import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiars.EmiArsFeatures;
import gomacraft.utility.emiars.client.ArsQuickTake;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * EMI がクリックを扱う前に、この Mod の取り出しの操作(既定は Alt + 左クリック)を見る(#97)。Ars Nouveau の保管の書見台を
 * 開いているときだけ扱い、扱ったら EMI には渡さない。AE2・Refined Storage の側の同じ mixin とは、開いている画面で分かれる。
 */
@Mixin(EmiScreenManager.class)
public abstract class EmiScreenManagerArsMixin {
    @Group(name = "gomacraft_utility$emi_ars_quick_take$mouse_clicked", min = 1)
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$arsQuickTake(
            double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiArsFeatures.QUICK_TAKE, () -> ArsQuickTake.onMouseClicked(mouseX, mouseY, button), false)) {
            cir.setReturnValue(true);
        }
    }

    /** 操作をキーボードのキーに割り当て直したとき用。 */
    @Group(name = "gomacraft_utility$emi_ars_quick_take$key_pressed", min = 1)
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$arsQuickTakeKey(
            int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiArsFeatures.QUICK_TAKE, () -> ArsQuickTake.onKeyPressed(keyCode, scanCode), false)) {
            cir.setReturnValue(true);
        }
    }
}
