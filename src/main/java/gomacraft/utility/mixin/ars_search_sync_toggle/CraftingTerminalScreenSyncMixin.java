package gomacraft.utility.mixin.ars_search_sync_toggle;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalScreen;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.ArsSearchTerminal;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Ars Nouveau の保管の書見台が検索の形({@code searchType}。1 が「EMI と同期」)を読むところ({@code updateSearch} の中。
 * EMI へ写すかと、作業台のレシピ本の検索へ写すかの 2 か所。Ars Nouveau 5.13.5 の jar で確かめた)だけで、読んだ値を
 * その場だけ反転する(中身は {@link ArsSearchTerminal#searchType})。
 *
 * <p>⚠ 欄の値そのものを変えない: 検索の形のボタンと、サーバへ送る書見台の設定がこの値を読む。
 */
@Mixin(CraftingTerminalScreen.class)
public abstract class CraftingTerminalScreenSyncMixin {
    @Group(name = "gomacraft_utility$ars_search_sync_toggle$search_type", min = 1)
    @ModifyExpressionValue(
            method = "updateSearch",
            at = @At(value = "FIELD",
                    target = "Lcom/hollingsworth/arsnouveau/client/container/CraftingTerminalScreen;searchType:I",
                    opcode = Opcodes.GETFIELD),
            require = 0)
    private int gomacraftUtility$searchType(int configured) {
        return Features.guard(SearchFeatures.ARS_SEARCH_SYNC_TOGGLE,
                () -> ArsSearchTerminal.searchType(configured), configured);
    }
}
