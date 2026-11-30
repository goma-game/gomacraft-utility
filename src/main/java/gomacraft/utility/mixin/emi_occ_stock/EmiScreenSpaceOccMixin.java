package gomacraft.utility.mixin.emi_occ_stock;

import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.emiocc.client.OccStockBadges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * EMI の一覧の 1 区画を描いた後に、Occultism の倉庫の端末の在庫数を重ねる(#124)。
 *
 * <p>⚠ 描くだけ。EMI の「手持ち」・「作れるレシピ」には触らない。ほかの側と同じ所に描かない決まりは {@code StockClaims}
 * が持つ(この側は端末を開いている間だけ描き、その間はほかの側が描かない)。
 */
@Mixin(EmiScreenManager.ScreenSpace.class)
public abstract class EmiScreenSpaceOccMixin {
    @Group(name = "gomacraft_utility$emi_occ_stock$render_badges", min = 1)
    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$renderOccBadges(
            EmiDrawContext context, int mouseX, int mouseY, float delta, int startIndex, CallbackInfo ci) {
        EmiScreenManager.ScreenSpace self = (EmiScreenManager.ScreenSpace) (Object) this;
        Features.guard(EmiOccFeatures.STOCK, () -> OccStockBadges.render(self, context, startIndex));
    }
}
