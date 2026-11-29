package gomacraft.utility.mixin.ars_emi_enchantable_cache;

import com.hollingsworth.arsnouveau.client.emi.EmiArsNouveauPlugin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.emi.emi.api.EmiRegistry;
import gomacraft.utility.Features;
import gomacraft.utility.features.ars_emi_enchantable_cache.ArsEmiEnchantableCache;
import gomacraft.utility.features.ars_emi_enchantable_cache.client.EnchantablePass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Ars Nouveau の EMI の plugin のレシピの登録 1 回を、表を持つ範囲にする(理由は {@link ArsEmiEnchantableCache})。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない(guard が例外を飲み、EMI へ届くべき例外まで隠す)。
 * 機能が有効でないときは、印を置かずに元の処理だけを呼ぶ。表は例外で抜けたときも捨てる。
 */
@Mixin(EmiArsNouveauPlugin.class)
public abstract class EmiArsNouveauPluginPassMixin {
    @Group(name = "gomacraft_utility$ars_emi_enchantable_cache$register_recipes", min = 1)
    @WrapMethod(method = "registerRecipes(Ldev/emi/emi/api/EmiRegistry;)V", require = 0)
    private void gomacraftUtility$enchantablePass(EmiRegistry registry, Operation<Void> original) {
        if (!Features.registry().isOn(ArsEmiEnchantableCache.ID)) {
            original.call(registry);
            return;
        }
        Features.guard(ArsEmiEnchantableCache.ID, EnchantablePass::enter);
        try {
            original.call(registry);
        } finally {
            EnchantablePass.exit();
        }
    }
}
