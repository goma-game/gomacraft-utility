package gomacraft.utility.mixin.minecolonies_jei_filter_cache;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.minecolonies.api.eventbus.events.CustomRecipesReloadedEvent;
import gomacraft.utility.Features;
import gomacraft.utility.features.minecolonies_jei_filter_cache.MinecoloniesJeiFilterCache;
import gomacraft.utility.features.minecolonies_jei_filter_cache.RulePass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * MineColonies の JEI の plugin のレシピの一覧づくり 1 回を、タグの規則の答えを覚える範囲にする(理由は
 * {@link MinecoloniesJeiFilterCache})。当て先は名前で書く(JEI の型を組み立てに持ち込まない)。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない(guard が例外を飲み、MineColonies へ届くべき例外まで
 * 隠す)。機能が有効でないときは、範囲を開かずに元の処理だけを呼ぶ。範囲は例外で抜けたときも閉じる。
 * 有効かは範囲の頭で 1 回だけ問う(範囲は数秒で終わり、規則の問いのたびに問うと、それ自体が重い)。
 */
@Mixin(targets = "com.minecolonies.core.compatibility.jei.JEIPlugin")
public abstract class JeiPluginRecipesPassMixin {
    @Group(name = "gomacraft_utility$minecolonies_jei_filter_cache$recipes_pass", min = 1)
    @WrapMethod(method = "onRecipesLoaded(Lcom/minecolonies/api/eventbus/events/CustomRecipesReloadedEvent;)V",
            require = 0)
    private void gomacraftUtility$rulePass(CustomRecipesReloadedEvent event, Operation<Void> original) {
        if (!Features.registry().isOn(MinecoloniesJeiFilterCache.ID)) {
            original.call(event);
            return;
        }
        RulePass pass = Features.guard(MinecoloniesJeiFilterCache.ID, RulePass::open, null);
        try {
            original.call(event);
        } finally {
            RulePass.close(pass);
        }
    }
}
