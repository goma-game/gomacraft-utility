package gomacraft.utility.mixin.emi_rft_craft_history;

import gomacraft.utility.Features;
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emirft.client.RftCraftHistory;
import mcjty.rftoolsstorage.craftinggrid.GuiCraftingGrid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * RFTools Storage の作業台の「作る」ボタンの送る口の頭で、そのレシピを EMI のクラフト履歴に足す(#132。足すかどうかの見方は
 * {@link RftCraftHistory})。
 */
@Mixin(GuiCraftingGrid.class)
public abstract class GuiCraftingGridRftHistoryMixin {
    @Group(name = "gomacraft_utility$emi_rft_craft_history$craft", min = 1)
    @Inject(method = "craft(I)V", at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordCraft(int amount, CallbackInfo ci) {
        Features.guard(EmiRftFeatures.CRAFT_HISTORY, RftCraftHistory::onCraft);
    }
}
