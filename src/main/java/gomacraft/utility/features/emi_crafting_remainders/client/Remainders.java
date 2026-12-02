package gomacraft.utility.features.emi_crafting_remainders.client;

import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import gomacraft.utility.features.emi_crafting_remainders.EmiCraftingRemainders;
import gomacraft.utility.features.emi_crafting_remainders.RemainderPlan;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;

/**
 * EMI の作業台のレシピに、残る品を格子を組まずに付ける(理由は {@link EmiCraftingRemainders})。
 */
public final class Remainders {
    /** レシピの型ごとに、残る品の決め方が Minecraft の既定のままか。 */
    private static final ClassValue<Boolean> DEFAULT_REMAINDERS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Method m : type.getMethods()) {
                if (m.getName().equals("getRemainingItems") && m.getParameterCount() == 1
                        && m.getDeclaringClass() != Recipe.class) {
                    return false;
                }
            }
            return true;
        }
    };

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
        List<RemainderPlan.Assignment<EmiStack, ItemStack>> plan;
        try {
            List<List<EmiStack>> slots = new ArrayList<>(input.size());
            for (EmiIngredient ingredient : input) {
                slots.add(ingredient.isEmpty() ? List.of() : ingredient.getEmiStacks());
            }
            plan = RemainderPlan.plan(slots,
                    stack -> stack.getItemStack().isEmpty(),
                    Remainders::remainderOf);
        } catch (RuntimeException e) {
            // 元の処理が同じ例外を記録する
            return false;
        }
        if (plan == null) {
            return false;
        }
        for (RemainderPlan.Assignment<EmiStack, ItemStack> a : plan) {
            a.stack().setRemainder(EmiStack.of(a.remainder()));
        }
        return true;
    }

    /** {@code Recipe#getRemainingItems} の既定の形が、1 つのマスの品に対して置く残る品。 */
    private static Optional<ItemStack> remainderOf(EmiStack stack) {
        ItemStack item = stack.getItemStack().copy();
        if (!item.hasCraftingRemainingItem()) {
            return Optional.empty();
        }
        ItemStack remainder = item.getCraftingRemainingItem();
        return remainder.isEmpty() ? Optional.empty() : Optional.of(remainder);
    }
}
