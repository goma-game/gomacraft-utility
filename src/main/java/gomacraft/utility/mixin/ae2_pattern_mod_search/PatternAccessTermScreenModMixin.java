package gomacraft.utility.mixin.ae2_pattern_mod_search;

import appeng.client.gui.me.patternaccess.PatternAccessTermScreen;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.PatternModSearch;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * パターンアクセスターミナルの検索で、{@code @<Mod>} をパターンの出力の Mod の照合として効かせる。AE2 のこの画面は、
 * 出力の名前をつないだ文が検索語(小文字にした欄の値)を含むかだけを見る。{@code @} の語とほかの語が混ざっていたら、
 * ほかの語をつないだものを、{@code @} の語に当たる出力の名前の文(英語名の検索が有効なら英語名も)が含むかで見る。
 */
@Mixin(PatternAccessTermScreen.class)
public abstract class PatternAccessTermScreenModMixin {
    @Group(name = "gomacraft_utility$ae2_pattern_mod_search$match", min = 1)
    @ModifyReturnValue(
            method = "itemStackMatchesSearchTerm(Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;)Z",
            at = @At("RETURN"),
            require = 0)
    private boolean gomacraftUtility$matchMod(boolean matched, @Local(argsOnly = true) ItemStack stack,
                                              @Local(argsOnly = true) String term) {
        if (matched || term == null || term.indexOf('@') < 0) {
            return matched;
        }
        return Features.guard(SearchFeatures.AE2_PATTERN_MOD_SEARCH, () -> {
            List<String> tokens = Arrays.stream(term.trim().split("\\s+")).filter(t -> !t.isEmpty()).toList();
            boolean english = Features.registry().isOn(SearchFeatures.AE2_ENGLISH_SEARCH);
            return PatternModSearch.matches(stack, tokens, true,
                    (key, rest) -> PatternModSearch.nameText(key, english).contains(String.join(" ", rest)));
        }, false);
    }
}
