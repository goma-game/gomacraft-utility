package gomacraft.utility.mixin.extendedae_search;

import appeng.api.stacks.AEKey;
import com.glodblock.github.extendedae.client.gui.GuiExPatternTerminal;
import com.glodblock.github.extendedae.util.FCUtil;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.Ae2English;
import gomacraft.utility.search.client.PatternModSearch;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * ExtendedAE の拡張パターンアクセスターミナルの検索で、パターンの出力と入力の英語名と、{@code @<Mod>} でも当たるようにする。
 *
 * <p>ExtendedAE はパターンごとに、出力と入力の名前({@code AEKey#getDisplayName})を語に分けて作り置き
 * ({@code getOrComputePatternSearchData})、検索語の語が順に含まれるかで見る({@code FCUtil.compareTokens})。
 * 名前の後ろに英語名を足すと、今の言語の名前でも英語名でも当たる。作り置きを作るときだけ通るので、検索のたびには重くならない
 * (作り置きは画面ごと。設定の画面で切り替えたら、端末を開き直すと効く)。
 *
 * <p>出力(ordinal 0)と入力(ordinal 1)の呼び出しを別の injector にする(group は合計で数えるので、片方が消えても
 * 気付けるように)。
 *
 * <p>{@code @<Mod>}: ExtendedAE の検索は {@code @} を読まず、語が名前の語に含まれるかだけを見る。元の判定
 * ({@code itemStackMatchesSearchTerm})が外れたときだけ、{@code @} の語を AE2 の端末と同じ Mod の照合で見る
 * ({@link PatternModSearch})。ほかの語は、ExtendedAE と同じ決まり({@code FCUtil.compareTokens})で、その品の名前
 * (英語名を足したもの)に当てる。当たったら、ExtendedAE の印({@code matchedStack} —— 当たったパターンを目立たせる)にも
 * 足す。
 */
@Mixin(GuiExPatternTerminal.class)
public abstract class GuiExPatternTerminalMixin {
    private static final String METHOD = "getOrComputePatternSearchData(Lnet/minecraft/world/item/ItemStack;)"
            + "Lcom/glodblock/github/extendedae/client/gui/GuiExPatternTerminal$PatternSearchData;";

    @Group(name = "gomacraft_utility$extendedae_search$output_name", min = 1)
    @WrapOperation(
            method = METHOD,
            at = @At(value = "INVOKE",
                    target = "Lappeng/api/stacks/AEKey;getDisplayName()Lnet/minecraft/network/chat/Component;",
                    ordinal = 0),
            require = 0)
    private Component gomacraftUtility$outputName(AEKey key, Operation<Component> original) {
        return gomacraftUtility$withEnglish(key, original.call(key));
    }

    @Group(name = "gomacraft_utility$extendedae_search$input_name", min = 1)
    @WrapOperation(
            method = METHOD,
            at = @At(value = "INVOKE",
                    target = "Lappeng/api/stacks/AEKey;getDisplayName()Lnet/minecraft/network/chat/Component;",
                    ordinal = 1),
            require = 0)
    private Component gomacraftUtility$inputName(AEKey key, Operation<Component> original) {
        return gomacraftUtility$withEnglish(key, original.call(key));
    }

    @Shadow
    @Final
    private Set<ItemStack> matchedStack;

    @Group(name = "gomacraft_utility$extendedae_search$mod_match", min = 1)
    @ModifyReturnValue(
            method = "itemStackMatchesSearchTerm(Lnet/minecraft/world/item/ItemStack;Ljava/util/List;Z)Z",
            at = @At("RETURN"),
            require = 0)
    private boolean gomacraftUtility$matchMod(boolean matched, @Local(argsOnly = true) ItemStack stack,
                                              @Local(argsOnly = true) List<String> tokens,
                                              @Local(argsOnly = true) boolean outputs) {
        if (matched || stack == null || stack.isEmpty() || tokens == null) {
            return matched;
        }
        boolean mod = Features.guard(SearchFeatures.EXTENDEDAE_SEARCH,
                () -> PatternModSearch.matches(stack, tokens, outputs,
                        (key, rest) -> FCUtil.compareTokens(rest,
                                FCUtil.tokenize(Ae2English.withEnglish(key, key.getDisplayName()).getString()))),
                false);
        if (mod) {
            matchedStack.add(stack);
        }
        return mod;
    }

    // ⚠ original.call は guard の外で呼ぶ(guard が元の処理の例外まで飲まないように)
    private static Component gomacraftUtility$withEnglish(AEKey key, Component name) {
        if (!Features.registry().isOn(SearchFeatures.EXTENDEDAE_SEARCH)) {
            return name;
        }
        return Features.guard(SearchFeatures.EXTENDEDAE_SEARCH, () -> Ae2English.withEnglish(key, name), name);
    }
}
