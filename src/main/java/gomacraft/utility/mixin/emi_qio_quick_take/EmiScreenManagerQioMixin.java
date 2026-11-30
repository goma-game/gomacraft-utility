package gomacraft.utility.mixin.emi_qio_quick_take;

import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.emiqio.client.QioQuickTake;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * EMI がクリックを扱う前に、この Mod の取り出しの操作(既定は Alt + 左クリック)を見る(#121)。QIO の画面を開いているときだけ
 * 扱い、扱ったら EMI には渡さない。ほかの仕組みの同じ mixin とは、開いている画面で分かれる。
 */
@Mixin(EmiScreenManager.class)
public abstract class EmiScreenManagerQioMixin {
    @Group(name = "gomacraft_utility$emi_qio_quick_take$mouse_clicked", min = 1)
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$qioQuickTake(
            double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiQioFeatures.QUICK_TAKE, () -> QioQuickTake.onMouseClicked(mouseX, mouseY, button), false)) {
            cir.setReturnValue(true);
        }
    }

    /** 操作をキーボードのキーに割り当て直したとき用。 */
    @Group(name = "gomacraft_utility$emi_qio_quick_take$key_pressed", min = 1)
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$qioQuickTakeKey(
            int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiQioFeatures.QUICK_TAKE, () -> QioQuickTake.onKeyPressed(keyCode, scanCode), false)) {
            cir.setReturnValue(true);
        }
    }
}
