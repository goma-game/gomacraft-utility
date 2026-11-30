package gomacraft.utility.mixin.it_search_sync_toggle;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.ItSearchTerminal;
import org.cyclops.integratedterminalscompat.modcompat.emi.EmiIntegratedTerminalsConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Integrated Terminals の EMI 連携が「EMI と同期するか」を読むところ(端末の語を EMI へ写す {@code onSearchFieldUpdated} と、
 * EMI の語を端末へ写す {@code onKeyTyped} の中の lambda。Integrated Terminals 1.11.1 の jar で確かめた)だけで、読んだ値を
 * その場だけ反転する(中身は {@link ItSearchTerminal#synced})。
 *
 * <p>⚠ {@code isSearchSynced} そのものを反転しない: JEI・REI の連携も同じものを読み、同期のボタンもその値を表示する。
 */
@Mixin(EmiIntegratedTerminalsConfig.class)
public abstract class EmiIntegratedTerminalsConfigSyncMixin {
    @Group(name = "gomacraft_utility$it_search_sync_toggle$to_emi", min = 1)
    @ModifyExpressionValue(
            method = "onSearchFieldUpdated",
            at = @At(value = "INVOKE",
                    target = "Lorg/cyclops/integratedterminalscompat/modcompat/common/button/"
                            + "TerminalButtonItemStackCraftingGridSearchSync;isSearchSynced("
                            + "Lorg/cyclops/integratedterminals/api/terminalstorage/ITerminalStorageTabClient;)Z"),
            require = 0)
    private boolean gomacraftUtility$toEmi(boolean configured) {
        return Features.guard(SearchFeatures.IT_SEARCH_SYNC_TOGGLE,
                () -> ItSearchTerminal.synced(configured), configured);
    }

    @Group(name = "gomacraft_utility$it_search_sync_toggle$from_emi", min = 1)
    @ModifyExpressionValue(
            method = "lambda$onKeyTyped$1",
            at = @At(value = "INVOKE",
                    target = "Lorg/cyclops/integratedterminalscompat/modcompat/common/button/"
                            + "TerminalButtonItemStackCraftingGridSearchSync;isSearchSynced("
                            + "Lorg/cyclops/integratedterminals/api/terminalstorage/ITerminalStorageTabClient;)Z"),
            require = 0)
    private static boolean gomacraftUtility$fromEmi(boolean configured) {
        return Features.guard(SearchFeatures.IT_SEARCH_SYNC_TOGGLE,
                () -> ItSearchTerminal.synced(configured), configured);
    }
}
