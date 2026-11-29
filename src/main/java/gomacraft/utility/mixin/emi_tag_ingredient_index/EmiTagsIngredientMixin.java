package gomacraft.utility.mixin.emi_tag_ingredient_index;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.emi.emi.registry.EmiTags;
import dev.emi.emi.runtime.EmiTagKey;
import gomacraft.utility.Features;
import gomacraft.utility.features.emi_tag_ingredient_index.EmiTagIngredientIndex;
import gomacraft.utility.features.emi_tag_ingredient_index.client.TagIndexes;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * {@code getIngredient} が流すタグの並びを、品の集まりにまとめうるタグだけにする(理由は {@link EmiTagIngredientIndex})。
 * 流し方(大きさ 2 未満の読み飛ばし・{@code containsAll}・抜き方・止め方)と覚え方は EMI のまま。
 *
 * <p>{@code map} は、品 → 品の山の、まだタグにまとめていない品の表(この呼び出しの時点では、集まりの全部)。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない。
 */
@Mixin(EmiTags.class)
public abstract class EmiTagsIngredientMixin {
    @Group(name = "gomacraft_utility$emi_tag_ingredient_index$tag_candidates", min = 1)
    @WrapOperation(method = "getIngredient(Ljava/lang/Class;Ljava/util/List;J)Ldev/emi/emi/api/stack/EmiIngredient;",
            at = @At(value = "INVOKE",
                    target = "Ldev/emi/emi/registry/EmiTags;getTags(Lnet/minecraft/core/Registry;)Ljava/util/List;"),
            require = 0)
    private static List<EmiTagKey<?>> gomacraftUtility$candidateTags(Registry<?> registry,
            Operation<List<EmiTagKey<?>>> original, @Local Map<?, ?> map) {
        List<EmiTagKey<?>> tags = original.call(registry);
        if (!Features.registry().isOn(EmiTagIngredientIndex.ID)) {
            return tags;
        }
        return TagIndexes.candidates(tags, map.keySet());
    }
}
