package gomacraft.utility.mixin.emi_it_stock;

import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.client.ItStockBadges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * EMI の一覧の 1 区画を描いた後に、Integrated Terminals の在庫数とクラフト可の印を重ねる(#94)。
 *
 * <p>⚠ 描くだけ。EMI の「手持ち」・「作れるレシピ」には触らない。AE2・Refined Storage の側と同じ所に描かない決まりは
 * {@code StockClaims} が持つ(この側は自分の端末を開いている間だけ描き、その間はほかの側が描かない)。
 */
@Mixin(EmiScreenManager.ScreenSpace.class)
public abstract class EmiScreenSpaceItMixin {
    @Group(name = "gomacraft_utility$emi_it_stock$render_badges", min = 1)
    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$renderItBadges(
            EmiDrawContext context, int mouseX, int mouseY, float delta, int startIndex, CallbackInfo ci) {
        EmiScreenManager.ScreenSpace self = (EmiScreenManager.ScreenSpace) (Object) this;
        Features.guard(EmiItFeatures.STOCK, () -> ItStockBadges.render(self, context, startIndex));
    }
}
