package gomacraft.utility.mixin.emi_it_craft_history;

import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.client.ItCraftHistory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentItemStackCraftingClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Integrated Terminals の作業台つきのタブのクリックの頭で、出力の欄の Shift + クリックなら、そのレシピを EMI のクラフト履歴に
 * 足す(#94)。⚠ 見るだけで、クリックの処理は変えない(ふつうのクリックは、バニラの出力の欄を通るので EMI が自分で足す)。
 */
@Mixin(TerminalStorageTabIngredientComponentItemStackCraftingClient.class)
public abstract class ItCraftingTabHistoryMixin {
    @Group(name = "gomacraft_utility$emi_it_craft_history$handle_click", min = 1)
    @Inject(method = "handleClick", at = @At("HEAD"), require = 0)
    private void gomacraftUtility$recordItCraft(AbstractContainerMenu container, int channel, int hoveringStorageSlot,
            int mouseButton, boolean hasClickedOutside, boolean hasClickedInStorage, int hoveredContainerSlot,
            boolean isQuickMove, CallbackInfoReturnable<Boolean> cir) {
        TerminalStorageTabIngredientComponentItemStackCraftingClient self =
                (TerminalStorageTabIngredientComponentItemStackCraftingClient) (Object) this;
        Features.guard(EmiItFeatures.CRAFT_HISTORY,
                () -> ItCraftHistory.onHandleClick(self, container, hoveredContainerSlot));
    }
}
