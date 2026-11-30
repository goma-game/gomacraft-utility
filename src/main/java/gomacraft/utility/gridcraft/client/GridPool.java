package gomacraft.utility.gridcraft.client;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import gomacraft.utility.gridcraft.GridPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * 作業台のレシピの材料を、端末の格子の枠ごとに、どの品で埋めるかを決める写し(#106・#108)。Integrated Terminals・
 * Refined Storage・Ars Nouveau の格子に並べる機能が共有する。決め方は {@link GridPlan}(品の種類で絞り、品と成分が同じものは
 * まとめて数える)。呼び手は {@link #plan} が選んだ 1 品だけを端末へ送る(候補を全部送ると、端末のサーバが自分の順に
 * 並べ替えて取り、数えた割り当てとずれる)。
 *
 * <p>1 回の操作で 1 回だけ作り、レシピごとに {@link #plan} で数える(写しそのものは減らさない)。
 */
public final class GridPool {
    /** 材料の元の 1 つ({@link GridPlan.Source} を品の型に合わせたもの)。 */
    public static final class Source {
        final GridPlan.Source<ItemStack> source;

        /** {@code matches}: 候補の品({@code wanted})をこの元の品({@code stored})で満たせるか(数は見ない)。 */
        public Source(BiPredicate<ItemStack, ItemStack> matches) {
            this.source = new GridPlan.Source<>(ItemStack::getItem, ItemStack::isSameItemSameComponents, matches);
        }

        /** 品と数を足す(同じ品・同じ成分はまとめる)。空の品・0 以下の数は飛ばす。 */
        public Source add(ItemStack stack, long amount) {
            if (stack != null && !stack.isEmpty()) {
                source.add(stack.copyWithCount(1), amount);
            }
            return this;
        }

        /** 入れ物の全部の枠の品を、数込みで足す。 */
        public Source addAll(Container container) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                add(stack, stack.getCount());
            }
            return this;
        }
    }

    private final GridPlan<ItemStack> plan;

    public GridPool(GridPlan.Order order, List<Source> sources) {
        List<GridPlan.Source<ItemStack>> raw = new ArrayList<>(sources.size());
        for (Source source : sources) {
            raw.add(source.source);
        }
        this.plan = new GridPlan<>(order, raw);
    }

    /**
     * レシピの材料の枠(EMI の並び = 格子の枠の順)ごとに選んだ品(数 1。材料の要らない枠は {@link ItemStack#EMPTY})。
     * どれかの枠が引けなければ null。
     */
    public List<ItemStack> plan(EmiRecipe recipe) {
        List<GridPlan.Slot<ItemStack>> slots = new ArrayList<>();
        for (EmiIngredient ingredient : recipe.getInputs()) {
            List<ItemStack> alternatives = new ArrayList<>();
            if (!ingredient.isEmpty()) {
                for (EmiStack alternative : ingredient.getEmiStacks()) {
                    ItemStack stack = alternative.getItemStack();
                    if (!stack.isEmpty()) {
                        alternatives.add(stack.copyWithCount(1));
                    }
                }
                if (alternatives.isEmpty()) {
                    // 品で表せない材料(液体など)の枠は、作業台の格子では埋められない
                    return null;
                }
            }
            slots.add(new GridPlan.Slot<>(alternatives, ingredient.getAmount()));
        }
        List<ItemStack> chosen = plan.plan(slots);
        if (chosen == null) {
            return null;
        }
        List<ItemStack> out = new ArrayList<>(chosen.size());
        for (ItemStack stack : chosen) {
            out.add(stack == null ? ItemStack.EMPTY : stack);
        }
        return out;
    }
}
