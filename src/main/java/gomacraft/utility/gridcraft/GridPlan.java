package gomacraft.utility.gridcraft;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * 作業台の格子の枠ごとに、どの品をどの元から取るかを決める(#106・#108)。Minecraft に依らない(品の型は呼び手が決める。
 * 試験は文字列で回す)。
 *
 * <p>材料の元(手持ち・ネットワークなど)を、端末のサーバが材料を取る順に {@link Source} として並べ、品ごとに数込みで持つ。
 * {@link #plan} は、枠ごとに選んだ 1 品を返す。呼び手はその 1 品だけを端末へ送る: 候補を全部送ると、端末のサーバが
 * 候補を自分の順(在る数の多い順など)に並べ替えて取るので、ここで足りると数えた割り当てとずれ、後の枠が空のまま並べ
 * 終わることがある(例: 保管に樫 1・松 2、枠が [樫, 松]・[松]・[松] のとき、サーバが 1 つ目の枠で松を取ると 3 つ目が空く)。
 *
 * <p>選び方は、枠の順に、候補を先頭から(または元を先頭から —— {@link Order})試す貪欲で、候補の重なりで本当は足りるのに
 * 「足りない」と出ることはありうる(そのときは並べない。半端には並べない)。
 *
 * @param <T> 品の型
 */
public final class GridPlan<T> {
    /** 枠ごとの取り方の順。 */
    public enum Order {
        /** 先の元の全部の候補を見てから、次の元へ(Integrated Terminals・Ars Nouveau: 手持ちを先に、無ければ保管)。 */
        SOURCE_FIRST,
        /** 候補ごとに、元を順に見る(Refined Storage: 候補ごとに保管、次に手持ち)。 */
        ALTERNATIVE_FIRST
    }

    /** 格子の 1 枠: 候補の品(空なら材料の要らない枠)と、要る数。 */
    public record Slot<T>(List<T> alternatives, long need) {
    }

    private static final class Entry<T> {
        final T prototype;
        long amount;

        Entry(T prototype, long amount) {
            this.prototype = prototype;
            this.amount = amount;
        }
    }

    /**
     * 材料の元の 1 つ。{@code matches} は、候補の品({@code wanted})をこの元の品({@code stored})で満たせるか(サーバが
     * その元から取るときの比べ方。数は見ない)。{@code same} は、足すときに 1 つにまとめてよい品か。
     */
    public static final class Source<T> {
        private final BiPredicate<T, T> matches;
        private final BiPredicate<T, T> same;
        private final Function<T, Object> group;
        private final Map<Object, List<Entry<T>>> byGroup = new HashMap<>();

        /**
         * @param group 比べる前に絞る鍵(品の種類など)。{@code matches} が真になる 2 つは、必ず同じ鍵を持つこと
         */
        public Source(Function<T, Object> group, BiPredicate<T, T> same, BiPredicate<T, T> matches) {
            this.group = group;
            this.same = same;
            this.matches = matches;
        }

        /** 品と数を足す。0 以下の数は飛ばす。 */
        public Source<T> add(T stack, long amount) {
            if (stack == null || amount <= 0) {
                return this;
            }
            List<Entry<T>> entries = byGroup.computeIfAbsent(group.apply(stack), key -> new ArrayList<>());
            for (Entry<T> entry : entries) {
                if (same.test(entry.prototype, stack)) {
                    entry.amount += amount;
                    return this;
                }
            }
            entries.add(new Entry<>(stack, amount));
            return this;
        }

        private T take(T wanted, long need, Map<Entry<T>, Long> used) {
            for (Entry<T> entry : byGroup.getOrDefault(group.apply(wanted), List.of())) {
                long left = entry.amount - used.getOrDefault(entry, 0L);
                if (left >= need && matches.test(wanted, entry.prototype)) {
                    used.merge(entry, need, Long::sum);
                    return wanted;
                }
            }
            return null;
        }
    }

    private final Order order;
    private final List<Source<T>> sources;

    public GridPlan(Order order, List<Source<T>> sources) {
        this.order = order;
        this.sources = List.copyOf(sources);
    }

    /**
     * 枠ごとに選んだ候補の品(材料の要らない枠は null)。どれかの枠が引けなければ null。元の数は減らさない(何度でも呼べる)。
     */
    public List<T> plan(List<Slot<T>> slots) {
        Map<Entry<T>, Long> used = new IdentityHashMap<>();
        List<T> chosen = new ArrayList<>(slots.size());
        for (Slot<T> slot : slots) {
            if (slot.alternatives().isEmpty()) {
                chosen.add(null);
                continue;
            }
            T pick = pick(slot.alternatives(), Math.max(1, slot.need()), used);
            if (pick == null) {
                return null;
            }
            chosen.add(pick);
        }
        return chosen;
    }

    private T pick(List<T> alternatives, long need, Map<Entry<T>, Long> used) {
        if (order == Order.SOURCE_FIRST) {
            for (Source<T> source : sources) {
                for (T wanted : alternatives) {
                    T got = source.take(wanted, need, used);
                    if (got != null) {
                        return got;
                    }
                }
            }
            return null;
        }
        for (T wanted : alternatives) {
            for (Source<T> source : sources) {
                T got = source.take(wanted, need, used);
                if (got != null) {
                    return got;
                }
            }
        }
        return null;
    }
}
