package gomacraft.utility.mixin.ars_emi_enchantable_cache;

import com.hollingsworth.arsnouveau.client.emi.EmiApparatusEnchantingRecipe;
import com.hollingsworth.arsnouveau.client.emi.EmiMultiInputRecipe;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.features.ars_emi_enchantable_cache.ArsEmiEnchantableCache;
import gomacraft.utility.features.ars_emi_enchantable_cache.client.EnchantablePass;
import java.util.Iterator;
import net.minecraft.core.DefaultedRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * {@code getEnchantable} が回す品のレジストリの並びを、調べる価値のある品だけにする(理由は
 * {@link ArsEmiEnchantableCache})。並びの品の調べ方(山の作り・名前・エンチャント・{@code doesReagentMatch})は
 * Ars Nouveau のまま。
 *
 * <p>メソッドの中の並びは 2 つ(反応のエンチャントの全部の品の並びと、ふつうのエンチャントの並び)。どちらにも当て、
 * どちらの並びかはレシピで分ける({@link EnchantablePass#candidates} が反応のエンチャントには元の並びを返す —— 前の
 * 並びはそのレシピでしか通らない)。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない。
 */
@Mixin(EmiApparatusEnchantingRecipe.class)
public abstract class EmiApparatusEnchantingRecipeMixin {
    @Group(name = "gomacraft_utility$ars_emi_enchantable_cache$item_iterator", min = 1)
    @WrapOperation(method = "getEnchantable()Ljava/util/List;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/DefaultedRegistry;iterator()Ljava/util/Iterator;"),
            require = 0)
    private Iterator<?> gomacraftUtility$candidateItems(DefaultedRegistry<?> registry, Operation<Iterator<?>> original) {
        Iterator<?> items = original.call(registry);
        if (!Features.registry().isOn(ArsEmiEnchantableCache.ID)) {
            return items;
        }
        return EnchantablePass.candidates(((EmiMultiInputRecipe<?>) (Object) this).getRecipe(), items);
    }
}
