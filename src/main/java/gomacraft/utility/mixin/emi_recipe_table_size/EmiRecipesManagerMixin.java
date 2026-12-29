package gomacraft.utility.mixin.emi_recipe_table_size;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import gomacraft.utility.Features;
import gomacraft.utility.features.emi_recipe_table_size.EmiRecipeTableSize;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import java.util.Map;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 元の表のキーを回し始める所で、写し先の表の大きさを合わせる(理由は {@link EmiRecipeTableSize})。
 * コンストラクタの中の {@code Map.keySet()} は、区分・材料・出来上がり・作業台の順に 4 つ在る。
 */
@Mixin(targets = "dev.emi.emi.registry.EmiRecipes$Manager")
public abstract class EmiRecipesManagerMixin {
    @Shadow
    private Map<?, ?> byInput;

    @Shadow
    private Map<?, ?> byOutput;

    @Group(name = "gomacraft_utility$emi_recipe_table_size$inputs", min = 1)
    @ModifyExpressionValue(
            method = "<init>(Ljava/util/List;Ljava/util/Map;Ljava/util/List;Z)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;keySet()Ljava/util/Set;", ordinal = 1),
            require = 0)
    private Set<?> gomacraftUtility$sizeInputs(Set<?> keys) {
        gomacraftUtility$fit(byInput, keys);
        return keys;
    }

    @Group(name = "gomacraft_utility$emi_recipe_table_size$outputs", min = 1)
    @ModifyExpressionValue(
            method = "<init>(Ljava/util/List;Ljava/util/Map;Ljava/util/List;Z)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;keySet()Ljava/util/Set;", ordinal = 2),
            require = 0)
    private Set<?> gomacraftUtility$sizeOutputs(Set<?> keys) {
        gomacraftUtility$fit(byOutput, keys);
        return keys;
    }

    @Unique
    private static void gomacraftUtility$fit(Map<?, ?> table, Set<?> keys) {
        Features.guard(EmiRecipeTableSize.ID, () -> {
            if (table instanceof Object2ObjectOpenCustomHashMap<?, ?> open) {
                open.ensureCapacity(keys.size());
            }
        });
    }
}
