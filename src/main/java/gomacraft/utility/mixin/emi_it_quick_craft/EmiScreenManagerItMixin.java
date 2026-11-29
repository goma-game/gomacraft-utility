package gomacraft.utility.mixin.emi_it_quick_craft;

import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.client.ItQuickCraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * EMI がクリックを扱う前に、この Mod の操作(既定は Alt + 左クリック・中クリック)を見る(#94)。Integrated Terminals の
 * 端末を開いているときだけ扱い、扱ったら EMI には渡さない。AE2・Refined Storage の側の同じ mixin とは、開いている端末で
 * 分かれる(どれが先に走っても、扱うのは 1 つだけ)。
 */
@Mixin(EmiScreenManager.class)
public abstract class EmiScreenManagerItMixin {
    @Group(name = "gomacraft_utility$emi_it_quick_craft$mouse_clicked", min = 1)
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$itQuickCraft(
            double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiItFeatures.QUICK_CRAFT, () -> ItQuickCraft.onMouseClicked(mouseX, mouseY, button), false)) {
            cir.setReturnValue(true);
        }
    }

    /** 操作をキーボードのキーに割り当て直したとき用。 */
    @Group(name = "gomacraft_utility$emi_it_quick_craft$key_pressed", min = 1)
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$itQuickCraftKey(
            int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(EmiItFeatures.QUICK_CRAFT, () -> ItQuickCraft.onKeyPressed(keyCode, scanCode), false)) {
            cir.setReturnValue(true);
        }
    }
}
