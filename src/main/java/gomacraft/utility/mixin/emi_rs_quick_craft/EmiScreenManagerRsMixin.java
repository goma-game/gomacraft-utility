package gomacraft.utility.mixin.emi_rs_quick_craft;

import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.client.RsQuickCraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * EMI がクリックを扱う前に、この Mod の操作(既定は Alt + 左クリック・中クリック)を見る(#89)。Refined Storage の格子を
 * 開いているときだけ扱い、扱ったら EMI には渡さない。AE2 の側の同じ mixin とは、開いている端末で分かれる(どちらが先に
 * 走っても、扱うのは片方だけ)。
 */
@Mixin(EmiScreenManager.class)
public abstract class EmiScreenManagerRsMixin {
    @Group(name = "gomacraft_utility$emi_rs_quick_craft$mouse_clicked", min = 1)
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$rsQuickCraft(
            double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiRsFeatures.QUICK_CRAFT, () -> RsQuickCraft.onMouseClicked(mouseX, mouseY, button), false)) {
            cir.setReturnValue(true);
        }
    }

    /** 操作をキーボードのキーに割り当て直したとき用。 */
    @Group(name = "gomacraft_utility$emi_rs_quick_craft$key_pressed", min = 1)
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$rsQuickCraftKey(
            int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiRsFeatures.QUICK_CRAFT, () -> RsQuickCraft.onKeyPressed(keyCode, scanCode), false)) {
            cir.setReturnValue(true);
        }
    }
}
