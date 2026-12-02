package gomacraft.utility.mixin.emi_crafting_remainders;

import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.recipe.EmiShapedRecipe;
import gomacraft.utility.Features;
import gomacraft.utility.features.emi_crafting_remainders.EmiCraftingRemainders;
import gomacraft.utility.features.emi_crafting_remainders.client.Remainders;
import java.util.List;
import net.minecraft.world.item.crafting.CraftingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 作業台のレシピの残る品の調べを、既定の形のレシピでは格子を組まずに行う(理由は {@link EmiCraftingRemainders})。
 * 付けられたときだけ元の処理を飛ばし、それ以外(機能を止めている・既定の形でない・位置がずれうる・例外)は元の処理を
 * そのまま走らせる。
 */
@Mixin(EmiShapedRecipe.class)
public abstract class EmiShapedRecipeRemaindersMixin {
    @Group(name = "gomacraft_utility$emi_crafting_remainders$set_remainders", min = 1)
    @Inject(method = "setRemainders(Ljava/util/List;Lnet/minecraft/world/item/crafting/CraftingRecipe;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomacraftUtility$setRemainders(List<EmiIngredient> input, CraftingRecipe recipe, CallbackInfo ci) {
        if (!Features.registry().isOn(EmiCraftingRemainders.ID)) {
            return;
        }
        if (Features.guard(EmiCraftingRemainders.ID, () -> Remainders.apply(input, recipe), false)) {
            ci.cancel();
        }
    }
}
