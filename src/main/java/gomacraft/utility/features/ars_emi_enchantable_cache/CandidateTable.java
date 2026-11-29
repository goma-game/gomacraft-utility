package gomacraft.utility.features.ars_emi_enchantable_cache;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 1 回の登録の間だけ持つ、「このエンチャントで調べる価値のある品」の表(Minecraft に依らない。試験はここを見る)。
 *
 * <p>品の並び({@link #items})は、最初に渡された品の並び(元の処理が回すレジストリの並び)をそのまま写す。
 * 鍵(エンチャント)ごとに、品ごとの「候補か」を 1 回だけ問い、同じ鍵の 2 回目からは表を引く。
 * 返す並びは、候補の品だけを元の順のまま並べたもの(元の処理は、返した品だけを今までどおり調べる)。
 *
 * <p>候補は「元の処理で残りうる品」を全部含む形(上位の集合)にする:
 * <ul>
 *   <li>{@code always} に当たる品は、問わずに候補にする(本など、エンチャントの対象を問わずに通る品)。</li>
 *   <li>問いが例外を投げた品は候補にする(元の処理に任せる。元の処理は、その品を元のまま調べる)。</li>
 * </ul>
 *
 * @param <K> 鍵(エンチャント)。同一性で比べる
 * @param <I> 品
 * @param <P> 品ごとに 1 回作って問いに渡す見本(品の既定の山)
 */
public final class CandidateTable<K, I, P> {
    private final List<I> items;
    private final List<P> probes;
    private final Predicate<I> always;
    private final BiPredicate<K, P> candidate;
    private final Map<K, BitSet> masks = new IdentityHashMap<>();
    private int computed;

    /**
     * @param source    品の並び(元の処理が回すもの)。ここで読み切る
     * @param probe     品から見本を作る。例外を投げた品は、見本を持たずにいつも候補にする
     * @param always    問わずに候補にする品
     * @param candidate 鍵と見本から、候補かを答える
     */
    public CandidateTable(Iterator<? extends I> source, Function<I, P> probe, Predicate<I> always,
            BiPredicate<K, P> candidate) {
        List<I> list = new ArrayList<>();
        List<P> made = new ArrayList<>();
        while (source.hasNext()) {
            I item = source.next();
            list.add(item);
            P p;
            try {
                p = always.test(item) ? null : probe.apply(item);
            } catch (RuntimeException e) {
                p = null;
            }
            made.add(p);
        }
        this.items = List.copyOf(list);
        this.probes = made;
        this.always = always;
        this.candidate = candidate;
    }

    /** 品の数(試験用)。 */
    int size() {
        return items.size();
    }

    /** 鍵の表を作った回数(試験用 —— 同じ鍵を 2 回作らないこと)。 */
    int computed() {
        return computed;
    }

    /** その鍵で調べる品の並び(元の順)。 */
    public Iterator<I> candidates(K key) {
        BitSet mask = masks.computeIfAbsent(key, this::compute);
        return new Iterator<>() {
            private int next = mask.nextSetBit(0);

            @Override
            public boolean hasNext() {
                return next >= 0;
            }

            @Override
            public I next() {
                if (next < 0) {
                    throw new NoSuchElementException();
                }
                I item = items.get(next);
                next = next + 1 < items.size() ? mask.nextSetBit(next + 1) : -1;
                return item;
            }
        };
    }

    private BitSet compute(K key) {
        computed++;
        BitSet mask = new BitSet(items.size());
        for (int i = 0; i < items.size(); i++) {
            I item = items.get(i);
            P p = probes.get(i);
            boolean keep;
            if (p == null || always.test(item)) {
                keep = true;
            } else {
                try {
                    keep = candidate.test(key, p);
                } catch (RuntimeException e) {
                    keep = true;
                }
            }
            if (keep) {
                mask.set(i);
            }
        }
        return mask;
    }
}
