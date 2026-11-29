package gomacraft.utility.features.emi_tag_ingredient_index;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * タグの並びから、「与えた品の集まりに含まれうるタグ」だけを、元の並びの順のまま取り出す表(理由は
 * {@link EmiTagIngredientIndex})。
 *
 * <p>タグの中身の先頭の品 → そのタグの並びの位置、の表を持つ。中身が 2 つ未満のタグは表に入れない(元の処理が読み飛ばす)。
 * 品の集まりにタグの中身が全部含まれるなら、先頭の品も含まれるので、そのタグは必ず取り出される。取り出さないタグは、
 * 元の処理でも {@code containsAll} が偽になって何も起きない。
 *
 * <p>作った後は変えない(読むだけなので、複数の thread から引いてよい)。
 *
 * @param <K> タグ
 */
public final class TagCandidateIndex<K> {
    private static final int[] NONE = new int[0];

    private final List<K> source;
    private final Map<Object, int[]> byFirst;

    private TagCandidateIndex(List<K> source, Map<Object, int[]> byFirst) {
        this.source = source;
        this.byFirst = byFirst;
    }

    /**
     * 表を作る。
     *
     * @param tags 元の並び(この順で答える。表はこの並びの写しを持たず、同じものを指す)
     * @param values タグの中身
     */
    public static <K> TagCandidateIndex<K> build(List<K> tags, Function<K, List<?>> values) {
        Map<Object, List<Integer>> lists = new HashMap<>();
        for (int i = 0; i < tags.size(); i++) {
            List<?> v = values.apply(tags.get(i));
            if (v == null || v.size() < 2) {
                continue;
            }
            lists.computeIfAbsent(v.get(0), k -> new ArrayList<>()).add(i);
        }
        Map<Object, int[]> byFirst = new HashMap<>(lists.size() * 2);
        for (Map.Entry<Object, List<Integer>> e : lists.entrySet()) {
            List<Integer> l = e.getValue();
            int[] a = new int[l.size()];
            for (int i = 0; i < a.length; i++) {
                a[i] = l.get(i);
            }
            byFirst.put(e.getKey(), a);
        }
        return new TagCandidateIndex<>(tags, byFirst);
    }

    /** この表を作った元の並び(作り直すかを、並びが同じものかで決める)。 */
    public List<K> source() {
        return source;
    }

    /** 品の集まりに中身が全部含まれうるタグを、元の並びの順で返す。 */
    public List<K> candidates(Collection<?> keys) {
        int[] found = NONE;
        int n = 0;
        for (Object key : keys) {
            int[] at = byFirst.get(key);
            if (at == null) {
                continue;
            }
            if (n + at.length > found.length) {
                found = Arrays.copyOf(found, Math.max(found.length * 2, n + at.length));
            }
            System.arraycopy(at, 0, found, n, at.length);
            n += at.length;
        }
        if (n == 0) {
            return List.of();
        }
        // 1 つのタグの先頭の品は 1 つなので、位置は重ならない
        Arrays.sort(found, 0, n);
        List<K> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(source.get(found[i]));
        }
        return out;
    }
}
