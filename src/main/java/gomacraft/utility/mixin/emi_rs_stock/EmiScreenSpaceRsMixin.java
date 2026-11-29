package gomacraft.utility.mixin.emi_rs_stock;

import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.client.RsStockBadges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * EMI の一覧の 1 区画を描いた後に、Refined Storage の在庫数とクラフト可の印を重ねる(#89)。
 *
 * <p>⚠ 描くだけ。EMI の「手持ち」・「作れるレシピ」には触らない。AE2 の側と同じ所に描かない決まりは、描く側
 * ({@code StockClaims})が持つ(どちらの injector が先に走っても同じ答えになる)。
 */
@Mixin(EmiScreenManager.ScreenSpace.class)
public abstract class EmiScreenSpaceRsMixin {
    @Group(name = "gomacraft_utility$emi_rs_stock$render_badges", min = 1)
    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$renderRsBadges(
            EmiDrawContext context, int mouseX, int mouseY, float delta, int startIndex, CallbackInfo ci) {
        EmiScreenManager.ScreenSpace self = (EmiScreenManager.ScreenSpace) (Object) this;
        Features.guard(EmiRsFeatures.STOCK, () -> RsStockBadges.render(self, context, startIndex));
    }
}
