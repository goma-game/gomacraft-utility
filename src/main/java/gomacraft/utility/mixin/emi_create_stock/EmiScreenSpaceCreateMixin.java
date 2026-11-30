package gomacraft.utility.mixin.emi_create_stock;

import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emicreate.EmiCreateFeatures;
import gomacraft.utility.emicreate.client.CreateStockBadges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * EMI の一覧の 1 区画を描いた後に、開いている Create の Stock Keeper の画面の在庫数を重ねる(#125)。
 *
 * <p>⚠ 描くだけ。EMI の「手持ち」・「作れるレシピ」には触らない。ほかの仕組みと同じ所に描かない決まりは {@code StockClaims} が
 * 持つ(この側は Stock Keeper の画面を開いている間だけ描き、その間はほかの側が描かない)。
 */
@Mixin(EmiScreenManager.ScreenSpace.class)
public abstract class EmiScreenSpaceCreateMixin {
    @Group(name = "gomacraft_utility$emi_create_stock$render_badges", min = 1)
    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$renderCreateBadges(
            EmiDrawContext context, int mouseX, int mouseY, float delta, int startIndex, CallbackInfo ci) {
        EmiScreenManager.ScreenSpace self = (EmiScreenManager.ScreenSpace) (Object) this;
        Features.guard(EmiCreateFeatures.STOCK, () -> CreateStockBadges.render(self, context, startIndex));
    }
}
