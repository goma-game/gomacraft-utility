package gomacraft.utility.features.rs_emi_hover_fix.client;

import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import java.util.Optional;

/** 変換の答えを、EMI の統合が型を変えられる形にそろえる(理由は {@code RsEmiHoverFix})。 */
public final class HoverIngredient {
    private HoverIngredient() {
    }

    /**
     * 答えが EMI の材料ならそのまま返す。ほかの型(JEI の側の変換の答え)なら、資源の鍵から EMI の品を作り直し、
     * 作れない種類は空にする。
     *
     * <p>品と液体の作り方は、refinedstorage-emi-integration 1.0.0(NeoForge。MIT License、Copyright refinedmods)の
     * {@code com.refinedmods.refinedstorage.emi.common.EmiRecipeModIngredientConverter#convertToIngredient} から写した
     * (https://github.com/refinedmods/refinedstorage-emi-integration)。
     */
    public static Optional<Object> forEmi(Optional<Object> answer, PlatformResourceKey key) {
        if (answer == null || answer.isEmpty() || answer.get() instanceof EmiIngredient) {
            return answer;
        }
        if (key instanceof ItemResource item) {
            return Optional.of(EmiStack.of(item.toItemStack()));
        }
        if (key instanceof FluidResource fluid) {
            return Optional.of(EmiStack.of(fluid.fluid(), fluid.components()));
        }
        return Optional.empty();
    }
}
