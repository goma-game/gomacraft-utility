package gomacraft.utility.mixin.sophisticated_replaced_recipe_index;

import gomacraft.utility.Features;
import gomacraft.utility.features.sophisticated_replaced_recipe_index.SophisticatedReplacedRecipeIndex;
import gomacraft.utility.features.sophisticated_replaced_recipe_index.client.ReplacedRecipeIndex;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.common.CraftingDisplaySpec;
import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.common.RecipeViewerDisplayCatalog;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 「このレシピを置き換える最初の spec」を、spec の一覧を流す代わりに表から引く(理由は
 * {@link SophisticatedReplacedRecipeIndex})。{@code replacesCraftingRecipe} もこのメソッドを通る。
 *
 * <p>機能が有効でないとき・レシピかその id が null のとき・表を引けなかったとき(guard が例外を拾ったとき)は、答えを置かずに元の処理へ進む。
 */
@Mixin(RecipeViewerDisplayCatalog.class)
public abstract class RecipeViewerDisplayCatalogMixin {
    @Shadow
    @Final
    private List<CraftingDisplaySpec> craftingSpecs;

    /** この catalog の表。spec の数が変わったら作り直す({@link ReplacedRecipeIndex#current})。 */
    @Unique
    private volatile ReplacedRecipeIndex gomacraftUtility$replacedIndex;

    @Group(name = "gomacraft_utility$sophisticated_replaced_recipe_index$spec_replacing", min = 1)
    @Inject(method = "getCraftingDisplaySpecReplacing(Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void gomacraftUtility$findReplacingSpec(RecipeHolder<?> holder,
            CallbackInfoReturnable<Optional<CraftingDisplaySpec>> cir) {
        // レシピか id が null なら元の処理に任せる(元は spec が空なら「無し」、在れば例外。表で引くと、spec が空でも
        // 例外になって機能が FAILED になる)
        if (holder == null || holder.id() == null) {
            return;
        }
        Features.guard(SophisticatedReplacedRecipeIndex.ID, () -> {
            ReplacedRecipeIndex index = ReplacedRecipeIndex.current(gomacraftUtility$replacedIndex, craftingSpecs);
            gomacraftUtility$replacedIndex = index;
            cir.setReturnValue(index.find(holder.id()));
        });
    }
}
