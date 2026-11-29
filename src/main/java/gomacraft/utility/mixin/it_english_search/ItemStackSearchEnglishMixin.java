package gomacraft.utility.mixin.it_english_search;

import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.client.ItEnglishSearch;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import org.cyclops.integratedterminals.capability.ingredient.IngredientComponentTerminalStorageHandlerItemStack;
import org.cyclops.integratedterminals.core.terminalstorage.query.SearchMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Integrated Terminals の端末の、品の名前の検索の述語に、英語名の比べを足す(#94。中身は {@link ItEnglishSearch})。
 *
 * <p>当てるのは既定の形(前置きの無い語。表示名で引く)だけ。Mod・ツールチップ・タグの検索には触らない。述語を作るのは
 * 検索の語ごとに 1 回で、品ごとの比べはその述語が持つ。
 */
@Mixin(IngredientComponentTerminalStorageHandlerItemStack.class)
public abstract class ItemStackSearchEnglishMixin {
    @Group(name = "gomacraft_utility$it_english_search$filter_predicate", min = 1)
    @Inject(method = "getInstanceFilterPredicate", at = @At("RETURN"), cancellable = true, require = 0)
    private void gomacraftUtility$addEnglishName(SearchMode searchMode, String query,
            CallbackInfoReturnable<Predicate<ItemStack>> cir) {
        if (searchMode != SearchMode.DEFAULT || query == null || query.isEmpty()) {
            return;
        }
        Predicate<ItemStack> original = cir.getReturnValue();
        Predicate<ItemStack> wrapped =
                Features.guard(EmiItFeatures.ENGLISH_SEARCH, () -> ItEnglishSearch.withEnglish(original, query), null);
        if (wrapped != null) {
            cir.setReturnValue(wrapped);
        }
    }
}
