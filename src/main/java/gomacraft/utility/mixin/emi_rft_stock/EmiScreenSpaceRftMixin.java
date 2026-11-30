package gomacraft.utility.mixin.emi_rft_stock;

import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emirft.client.RftStockBadges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** EMI の一覧の区画を描いた後に、RFTools Storage のスキャナーの在庫数を重ねる(#132。ほかの端末の側と同じ当て方)。 */
@Mixin(EmiScreenManager.ScreenSpace.class)
public abstract class EmiScreenSpaceRftMixin {
    @Group(name = "gomacraft_utility$emi_rft_stock$render_badges", min = 1)
    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$renderRftBadges(
            EmiDrawContext context, int mouseX, int mouseY, float delta, int startIndex, CallbackInfo ci) {
        EmiScreenManager.ScreenSpace self = (EmiScreenManager.ScreenSpace) (Object) this;
        Features.guard(EmiRftFeatures.STOCK, () -> RftStockBadges.render(self, context, startIndex));
    }
}
