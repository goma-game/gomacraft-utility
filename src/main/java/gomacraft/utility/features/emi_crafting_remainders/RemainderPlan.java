package gomacraft.utility.features.emi_crafting_remainders;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 作業台のレシピの材料ごとの「クラフトで残る品」を、格子を組まずに決める(Minecraft に依らない。理由は
 * {@link EmiCraftingRemainders})。
 *
 * <p>前提: レシピの残る品の決め方が、Minecraft の既定の形(格子の各マスの品だけを見て、その品の残る品を同じマスに置く)
 * であること。この前提は呼ぶ側が確かめる。
 *
 * <p>EMI 1.1.24 の元の処理は、3 × 3 の格子に材料を置き(調べるマス以外は各材料の最初の品)、調べるマスに材料の品を
 * 1 つずつ置いて、空の行と列を除いた格子でレシピに残る品を問い、{@code (i / 3) * 幅 + (i % 3)} の位置の答えを使う。
 * 既定の形では答えは調べるマスの品だけで決まるが、位置の計算は、空でないマスの左上が格子の左上(0, 0)のときだけ、
 * 除いた後の格子の同じマスを指す。だから、次のどれかに当たるときは計画を作らず(null)、元の処理に任せる。
 * <ul>
 *   <li>材料が 9 を超える(元の処理は格子に置けずに例外で止まる)
 *   <li>空でない材料に品が 1 つも無い(元の処理は最初の品を取れずに例外で止まる)
 *   <li>置く品に空の品がある(除く行と列が、置く品で変わりうる)
 *   <li>空でないマスの左上が (0, 0) でない(位置の計算が別のマスを指す)
 * </ul>
 */
public final class RemainderPlan {
    /** 格子の幅(と高さ)。EMI の作業台の格子は 3 × 3。 */
    static final int GRID = 3;

    private RemainderPlan() {}

    /** 品に、残る品を付ける 1 件。 */
    public record Assignment<S, R>(S stack, R remainder) {}

    /**
     * @param slots       材料ごとの品の並び(格子の左上から行ごとの順)。空の材料は null。空でない材料の品が 1 つも
     *                    無いときは空の並び(計画を作らない)
     * @param placedEmpty 格子に置いたときに空の品になるか
     * @param remainder   品の残る品(残らないときは空)
     * @return 残る品を付ける品の一覧(元の処理と同じ順)。計画を作らないときは null
     */
    public static <S, R> List<Assignment<S, R>> plan(
            List<? extends List<? extends S>> slots, Predicate<S> placedEmpty, Function<S, Optional<R>> remainder) {
        if (slots.size() > GRID * GRID) {
            return null;
        }
        int minX = GRID;
        int minY = GRID;
        for (int i = 0; i < slots.size(); i++) {
            List<? extends S> stacks = slots.get(i);
            if (stacks == null) {
                continue;
            }
            if (stacks.isEmpty()) {
                // 空でない材料に品が無い: 元の処理は、この材料の最初の品を取るときに例外で止まりうる
                return null;
            }
            for (S stack : stacks) {
                if (placedEmpty.test(stack)) {
                    return null;
                }
            }
            minX = Math.min(minX, i % GRID);
            minY = Math.min(minY, i / GRID);
        }
        if (minX == GRID) {
            // 空でない材料が無い: 元の処理も何もしない
            return List.of();
        }
        if (minX != 0 || minY != 0) {
            return null;
        }
        List<Assignment<S, R>> out = new ArrayList<>();
        for (List<? extends S> stacks : slots) {
            if (stacks == null) {
                continue;
            }
            for (S stack : stacks) {
                Optional<R> r = remainder.apply(stack);
                if (r.isPresent()) {
                    out.add(new Assignment<>(stack, r.get()));
                }
            }
        }
        return out;
    }
}
