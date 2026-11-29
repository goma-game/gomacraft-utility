package gomacraft.utility.features.botanypots_recipe_cache;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * レシピの並びを、鍵(品)から「その鍵に当たりうるレシピ」の並びへ引ける表(理由は {@link BotanyPotsRecipeCache})。
 *
 * <p>レシピごとに、当たりうる鍵の集まりを {@code keysOf} で問う。null なら、どの鍵にも当たりうる(いつも候補)。
 * {@link #candidates} は、鍵の表に載ったレシピといつも候補のレシピを、元の並びの順で返す(元の並びから、
 * その鍵に当たらないと分かったものを除いたもの)。当たるかの判定はしないので、呼ぶ側の判定がそのまま答えを決める。
 *
 * <p>{@code keysOf} が例外を投げたレシピは、いつも候補に入れる(表から漏らさない)。
 *
 * @param <K> 鍵(品)
 * @param <R> レシピ
 */
public final class CandidateIndex<K, R> {
    private final List<R> recipes;
    /** 鍵 → 当たりうるレシピの位置(昇順・重なりなし)。 */
    private final Map<K, int[]> byKey;
    /** いつも候補のレシピの位置(昇順)。 */
    private final int[] always;
    private final List<R> alwaysRecipes;
    private final int indexed;

    public CandidateIndex(Collection<? extends R> recipes, Function<? super R, ? extends Collection<? extends K>> keysOf) {
        this.recipes = new ArrayList<>(recipes);
        Map<K, List<Integer>> positions = new HashMap<>();
        List<Integer> alwaysPositions = new ArrayList<>();
        int indexedCount = 0;
        for (int i = 0; i < this.recipes.size(); i++) {
            Collection<? extends K> keys;
            try {
                keys = keysOf.apply(this.recipes.get(i));
            } catch (RuntimeException e) {
                keys = null;
            }
            if (keys == null) {
                alwaysPositions.add(i);
                continue;
            }
            indexedCount++;
            for (K key : keys) {
                List<Integer> list = positions.computeIfAbsent(key, k -> new ArrayList<>(2));
                // 同じレシピの鍵が重なっても(同じ品の山が 2 つ)、位置は 1 回だけ
                if (list.isEmpty() || list.get(list.size() - 1) != i) {
                    list.add(i);
                }
            }
        }
        this.byKey = new HashMap<>(positions.size() * 2);
        positions.forEach((key, list) -> byKey.put(key, toArray(list)));
        this.always = toArray(alwaysPositions);
        List<R> alwaysList = new ArrayList<>(always.length);
        for (int p : always) {
            alwaysList.add(this.recipes.get(p));
        }
        this.alwaysRecipes = Collections.unmodifiableList(alwaysList);
        this.indexed = indexedCount;
    }

    /** 鍵に当たりうるレシピを、元の並びの順で返す。 */
    public List<R> candidates(K key) {
        int[] hits = byKey.get(key);
        if (hits == null) {
            return alwaysRecipes;
        }
        List<R> out = new ArrayList<>(hits.length + always.length);
        int a = 0;
        int h = 0;
        while (a < always.length || h < hits.length) {
            if (h >= hits.length || (a < always.length && always[a] < hits[h])) {
                out.add(recipes.get(always[a++]));
            } else {
                out.add(recipes.get(hits[h++]));
            }
        }
        return out;
    }

    /** 表に載せたレシピの数(試験と調べもの用)。 */
    public int indexed() {
        return indexed;
    }

    /** いつも候補のレシピの数(試験と調べもの用)。 */
    public int always() {
        return always.length;
    }

    private static int[] toArray(List<Integer> list) {
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }
}
