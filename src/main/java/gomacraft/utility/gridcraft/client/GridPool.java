package gomacraft.utility.gridcraft.client;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 作業台のレシピの材料が、端末の格子へ並べられるだけそろっているかを数える写し(#106・#108)。Integrated Terminals・
 * Refined Storage・Ars Nouveau の格子に並べる機能が共有する。
 *
 * <p>材料の元(手持ち・ネットワークなど)を、サーバが材料を取る順に {@link Source} として並べ、品ごとに数込みで持つ。
 * 1 回の操作で 1 回だけ作り、レシピごとに {@link #covers} で数える(写しそのものは減らさず、そのレシピの中で使った分だけを
 * 数える)。枠ごとに、元を先頭から順に見て、その元の中で候補を先頭から試す({@link Order#SOURCE_FIRST})か、候補ごとに元を
 * 順に見る({@link Order#ALTERNATIVE_FIRST})かは、端末のサーバの取り方に合わせて選ぶ。候補の重なりで、本当は足りるのに
 * 「足りない」と出ることはありうる(そのときは並べず、呼び手の知らせで止まる —— 半端には並べない)。
 */
public final class GridPool {
    /** 枠ごとの取り方の順。 */
    public enum Order {
        /** 先の元の全部の候補を見てから、次の元へ(Integrated Terminals・Ars Nouveau: 手持ちを先に、無ければ保管)。 */
        SOURCE_FIRST,
        /** 候補ごとに、元を順に見る(Refined Storage: 候補ごとに保管、次に手持ち)。 */
        ALTERNATIVE_FIRST
    }

    private static final class Entry {
        final ItemStack prototype;
        long amount;

        Entry(ItemStack prototype, long amount) {
            this.prototype = prototype;
            this.amount = amount;
        }
    }

    /**
     * 材料の元の 1 つ。{@code matches} は、レシピの候補の品({@code wanted})をこの元の品({@code stored})で満たせるか
     * (サーバがその元から取るときの比べ方。数は見ない)。
     */
    public static final class Source {
        private final BiPredicate<ItemStack, ItemStack> matches;
        private final Map<Item, List<Entry>> byItem = new HashMap<>();

        public Source(BiPredicate<ItemStack, ItemStack> matches) {
            this.matches = matches;
        }

        /** 品と数を足す(同じ品・同じ成分はまとめる)。空の品・0 以下の数は飛ばす。 */
        public Source add(ItemStack stack, long amount) {
            if (stack == null || stack.isEmpty() || amount <= 0) {
                return this;
            }
            List<Entry> entries = byItem.computeIfAbsent(stack.getItem(), item -> new ArrayList<>());
            for (Entry entry : entries) {
                if (ItemStack.isSameItemSameComponents(entry.prototype, stack)) {
                    entry.amount += amount;
                    return this;
                }
            }
            entries.add(new Entry(stack.copyWithCount(1), amount));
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

        private boolean take(ItemStack wanted, long need, Map<Entry, Long> used) {
            for (Entry entry : byItem.getOrDefault(wanted.getItem(), List.of())) {
                long left = entry.amount - used.getOrDefault(entry, 0L);
                if (left >= need && matches.test(wanted, entry.prototype)) {
                    used.merge(entry, need, Long::sum);
                    return true;
                }
            }
            return false;
        }
    }

    private final Order order;
    private final List<Source> sources;

    public GridPool(Order order, List<Source> sources) {
        this.order = order;
        this.sources = List.copyOf(sources);
    }

    /** レシピの材料を、枠ごとに全部引けるか。 */
    public boolean covers(EmiRecipe recipe) {
        Map<Entry, Long> used = new IdentityHashMap<>();
        for (EmiIngredient ingredient : recipe.getInputs()) {
            if (ingredient.isEmpty()) {
                continue;
            }
            if (!takeOne(ingredient, Math.max(1, ingredient.getAmount()), used)) {
                return false;
            }
        }
        return true;
    }

    private boolean takeOne(EmiIngredient ingredient, long need, Map<Entry, Long> used) {
        List<ItemStack> alternatives = new ArrayList<>();
        for (EmiStack alternative : ingredient.getEmiStacks()) {
            ItemStack stack = alternative.getItemStack();
            if (!stack.isEmpty()) {
                alternatives.add(stack);
            }
        }
        if (order == Order.SOURCE_FIRST) {
            for (Source source : sources) {
                for (ItemStack wanted : alternatives) {
                    if (source.take(wanted, need, used)) {
                        return true;
                    }
                }
            }
            return false;
        }
        for (ItemStack wanted : alternatives) {
            for (Source source : sources) {
                if (source.take(wanted, need, used)) {
                    return true;
                }
            }
        }
        return false;
    }
}
