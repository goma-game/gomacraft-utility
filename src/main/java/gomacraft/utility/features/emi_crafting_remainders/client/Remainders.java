package gomacraft.utility.features.emi_crafting_remainders.client;

import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import gomacraft.utility.features.emi_crafting_remainders.EmiCraftingRemainders;
import gomacraft.utility.features.emi_crafting_remainders.RemainderPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;

/**
 * EMI の作業台のレシピに、残る品を格子を組まずに付ける(理由は {@link EmiCraftingRemainders})。
 */
public final class Remainders {
    /**
     * レシピの型ごとに、残る品の決め方が Minecraft の既定のままか。型が上書きしていれば、解決される method の
     * 宣言元はその型(か親)になる。調べられないときは既定でないと見る(元の処理に任せる)。
     */
    private static final ClassValue<Boolean> DEFAULT_REMAINDERS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("getRemainingItems", RecipeInput.class).getDeclaringClass() == Recipe.class;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                return false;
            }
        }
    };

    /** 品と、格子に置くときの山(1 回だけ作る)。 */
    private record Placed(EmiStack stack, ItemStack item) {}

    private Remainders() {}

    /**
     * 残る品を付ける。
     *
     * @return 付けたら true。元の処理に任せるとき(既定の形でない・位置がずれうる・途中で例外)は何も付けずに false
     */
    public static boolean apply(List<EmiIngredient> input, CraftingRecipe recipe) {
        if (input == null || recipe == null || !DEFAULT_REMAINDERS.get(recipe.getClass())) {
            return false;
        }
        List<RemainderPlan.Assignment<Placed, ItemStack>> plan;
        try {
            List<List<Placed>> slots = new ArrayList<>(input.size());
            for (EmiIngredient ingredient : input) {
                if (ingredient.isEmpty()) {
                    slots.add(null);
                    continue;
                }
                List<EmiStack> stacks = ingredient.getEmiStacks();
                List<Placed> placed = new ArrayList<>(stacks.size());
                for (EmiStack stack : stacks) {
                    placed.add(new Placed(stack, stack.getItemStack()));
                }
                slots.add(placed);
            }
            plan = RemainderPlan.plan(slots, p -> p.item().isEmpty(), Remainders::remainderOf);
        } catch (RuntimeException e) {
            // 元の処理が同じ例外を記録する
            return false;
        }
        if (plan == null) {
            return false;
        }
        // 付ける前に全部の残る品を作る(ここでの例外は、このレシピだけ元の処理へ回す。機能は止めない)
        List<EmiStack> remainders = new ArrayList<>(plan.size());
        try {
            for (RemainderPlan.Assignment<Placed, ItemStack> a : plan) {
                remainders.add(EmiStack.of(a.remainder()));
            }
        } catch (RuntimeException e) {
            return false;
        }
        for (int i = 0; i < plan.size(); i++) {
            plan.get(i).stack().stack().setRemainder(remainders.get(i));
        }
        return true;
    }

    /** {@code Recipe#getRemainingItems} の既定の形(NeoForge の山ごとの判定)が、1 つのマスの品に対して置く残る品。 */
    private static Optional<ItemStack> remainderOf(Placed placed) {
        ItemStack item = placed.item();
        if (!item.hasCraftingRemainingItem()) {
            return Optional.empty();
        }
        ItemStack remainder = item.getCraftingRemainingItem();
        return remainder.isEmpty() ? Optional.empty() : Optional.of(remainder);
    }
}
