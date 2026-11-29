package gomacraft.utility.mixin.minecolonies_jei_filter_cache;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.minecolonies.api.util.CraftingUtils;
import com.minecolonies.api.util.OptionalPredicate;
import gomacraft.utility.features.minecolonies_jei_filter_cache.MinecoloniesJeiFilterCache;
import gomacraft.utility.features.minecolonies_jei_filter_cache.RulePass;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * MineColonies の職のタグの規則を作る 2 つのメソッドが返す規則を、受け取りの間だけ答えを覚える形に包む(理由は
 * {@link MinecoloniesJeiFilterCache})。受け取りの外では、元の規則をそのまま返す(包まない)。
 *
 * <p>1 引数の {@code getIngredientValidatorBasedOnTags(String)} は 2 引数のものを呼ぶので、2 引数のほうにだけ当てる。
 * 答えの鍵は山の品({@code ItemStack#getItem} —— 空の山は空気の品で、元の規則の {@code is(TagKey)} が見るのと同じ)。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない。包むかどうかは {@link RulePass#memoize} が、今の
 * スレッドで受け取りが開いているか(開いたのは機能が有効なときだけ)で決める。ここで {@code isOn} を問わないのは、
 * レシピごとに呼ばれるため(受け取りの頭で問ってある)。
 */
@Mixin(CraftingUtils.class)
public abstract class CraftingUtilsRuleMixin {
    @Group(name = "gomacraft_utility$minecolonies_jei_filter_cache$ingredient_rule", min = 1)
    @WrapMethod(method = "getIngredientValidatorBasedOnTags(Ljava/lang/String;Z)Lcom/minecolonies/api/util/OptionalPredicate;",
            require = 0)
    private static OptionalPredicate<ItemStack> gomacraftUtility$memoIngredientRule(
            String job, boolean includeDoRules, Operation<OptionalPredicate<ItemStack>> original) {
        OptionalPredicate<ItemStack> rule = original.call(job, includeDoRules);
        return wrap(includeDoRules ? RulePass.Kind.INGREDIENT_WITH_DO : RulePass.Kind.INGREDIENT, job, rule);
    }

    @Group(name = "gomacraft_utility$minecolonies_jei_filter_cache$product_rule", min = 1)
    @WrapMethod(method = "getProductValidatorBasedOnTags(Ljava/lang/String;)Lcom/minecolonies/api/util/OptionalPredicate;",
            require = 0)
    private static OptionalPredicate<ItemStack> gomacraftUtility$memoProductRule(
            String job, Operation<OptionalPredicate<ItemStack>> original) {
        OptionalPredicate<ItemStack> rule = original.call(job);
        return wrap(RulePass.Kind.PRODUCT, job, rule);
    }

    private static OptionalPredicate<ItemStack> wrap(RulePass.Kind kind, String job, OptionalPredicate<ItemStack> rule) {
        if (rule == null) {
            return null;
        }
        Function<ItemStack, Optional<Boolean>> memo = RulePass.memoize(kind, job, ItemStack::getItem, rule::test);
        return memo == null ? rule : memo::apply;
    }
}
