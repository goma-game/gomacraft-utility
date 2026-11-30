package gomacraft.utility.mixin.rs_emi_hover_fix;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.api.support.resource.RecipeModIngredientConverter;
import gomacraft.utility.Features;
import gomacraft.utility.features.rs_emi_hover_fix.RsEmiHoverFix;
import gomacraft.utility.features.rs_emi_hover_fix.client.HoverIngredient;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 格子の端末の品(カーソルの下)を EMI の品へ変える答えを、型を変えられる形にそろえる(理由は {@link RsEmiHoverFix})。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない。
 */
@Mixin(targets = "com.refinedmods.refinedstorage.emi.common.GridEmiStackProvider")
public abstract class GridEmiStackProviderMixin {
    @Group(name = "gomacraft_utility$rs_emi_hover_fix$grid", min = 1)
    @WrapOperation(
            method = "getStackAt(Lnet/minecraft/client/gui/screens/Screen;II)Ldev/emi/emi/api/stack/EmiStackInteraction;",
            at = @At(value = "INVOKE",
                    target = "Lcom/refinedmods/refinedstorage/common/api/support/resource/RecipeModIngredientConverter;"
                            + "convertToIngredient(Lcom/refinedmods/refinedstorage/common/api/support/resource/PlatformResourceKey;)"
                            + "Ljava/util/Optional;"),
            require = 0)
    private Optional<Object> gomacraftUtility$grid(RecipeModIngredientConverter converter, PlatformResourceKey key,
            Operation<Optional<Object>> original) {
        Optional<Object> answer = original.call(converter, key);
        if (!Features.registry().isOn(RsEmiHoverFix.ID)) {
            return answer;
        }
        // 直しが例外を投げたら、元の答え(型の違う答え)ではなく「答え無し」にする(元の答えは統合の側で例外になる)
        return Features.guard(RsEmiHoverFix.ID, () -> HoverIngredient.forEmi(answer, key), Optional.empty());
    }
}
