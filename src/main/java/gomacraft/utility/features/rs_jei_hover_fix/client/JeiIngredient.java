package gomacraft.utility.features.rs_jei_hover_fix.client;

import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import dev.emi.emi.api.stack.EmiIngredient;
import java.util.Optional;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

/** 変換の答えを、JEI の統合が JEI へ渡せる形にそろえる(理由は {@code RsJeiHoverFix})。 */
public final class JeiIngredient {
    private JeiIngredient() {
    }

    /**
     * 答えが EMI の品なら、資源の鍵から JEI の材料を作り直し、作れない種類は空にする。ほかの答えはそのまま返す。
     *
     * <p>品と液体の作り方は、refinedstorage-jei-integration 1.0.0(NeoForge。MIT License、Copyright refinedmods)の
     * {@code com.refinedmods.refinedstorage.jei.common.JeiRecipeModIngredientConverter#convertToIngredient} に合わせた
     * (https://github.com/refinedmods/refinedstorage-jei-integration)。液体の量は、元が JEI の
     * {@code IPlatformFluidHelper#bucketVolume}(NeoForge では {@link FluidType#BUCKET_VOLUME})で作るのに合わせる。
     */
    public static Optional<Object> forJei(Optional<Object> answer, PlatformResourceKey key) {
        if (answer == null || answer.isEmpty() || !(answer.get() instanceof EmiIngredient)) {
            return answer;
        }
        if (key instanceof ItemResource item) {
            return Optional.of(item.toItemStack());
        }
        if (key instanceof FluidResource fluid) {
            return Optional.of(new FluidStack(fluid.fluid().builtInRegistryHolder(), FluidType.BUCKET_VOLUME,
                    fluid.components()));
        }
        return Optional.empty();
    }
}
