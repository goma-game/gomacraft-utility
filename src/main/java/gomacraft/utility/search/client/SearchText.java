package gomacraft.utility.search.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

/** 品から検索語を作る(AE2 の端末の {@code AEKey} を使わない端末のため —— #116)。 */
final class SearchText {
    private SearchText() {
    }

    /**
     * @param modId true なら {@code @<名前空間>}(どの端末も {@code @} が Mod の検索)、false なら今の言語の表示名
     * @return 検索語(空の品なら null)
     */
    static String of(ItemStack stack, boolean modId) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return modId ? "@" + BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace()
                : stack.getHoverName().getString();
    }

    static String of(FluidStack stack, boolean modId) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return modId ? modOf(stack.getFluid()) : stack.getHoverName().getString();
    }

    static String modOf(Fluid fluid) {
        return "@" + BuiltInRegistries.FLUID.getKey(fluid).getNamespace();
    }
}
