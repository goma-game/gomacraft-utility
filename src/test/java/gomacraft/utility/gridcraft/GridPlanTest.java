package gomacraft.utility.gridcraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** 格子の枠ごとの品の選び方(#108)。品は文字列で表す(種類 = 文字列そのもの)。 */
class GridPlanTest {
    private static GridPlan.Source<String> source() {
        Function<String, Object> kind = s -> s;
        return new GridPlan.Source<>(kind, Objects::equals, Objects::equals);
    }

    @SafeVarargs
    private static List<GridPlan.Slot<String>> slots(List<String>... alternatives) {
        return Arrays.stream(alternatives).map(a -> new GridPlan.Slot<>(a, 1)).toList();
    }

    /**
     * 保管に樫 1・松 2、枠が [樫, 松]・[松]・[松] のとき、1 つ目の枠には樫を選ぶ(サーバに候補を全部渡すと、在る数の多い
     * 松を 1 つ目の枠で取り、3 つ目の枠が空のまま並べ終える —— だから選んだ 1 品だけを送る)。
     */
    @Test
    void picksPerSlotSoEverySlotIsFilled() {
        GridPlan<String> plan = new GridPlan<>(GridPlan.Order.ALTERNATIVE_FIRST,
                List.of(source().add("oak", 1).add("pine", 2)));
        assertEquals(Arrays.asList("oak", "pine", "pine"),
                plan.plan(slots(List.of("oak", "pine"), List.of("pine"), List.of("pine"))));
    }

    @Test
    void notCoveredWhenCountsRunOut() {
        GridPlan<String> plan = new GridPlan<>(GridPlan.Order.ALTERNATIVE_FIRST,
                List.of(source().add("oak", 1).add("pine", 1)));
        assertNull(plan.plan(slots(List.of("oak", "pine"), List.of("pine"), List.of("pine"))));
    }

    @Test
    void emptySlotsNeedNothing() {
        GridPlan<String> plan = new GridPlan<>(GridPlan.Order.SOURCE_FIRST, List.of(source().add("stick", 1)));
        assertEquals(Arrays.asList(null, "stick", null), plan.plan(slots(List.of(), List.of("stick"), List.of())));
    }

    /** 元ごとに見る順: 先の元(手持ち)に在る候補を、後の元(保管)の先頭の候補より先に選ぶ。 */
    @Test
    void sourceFirstPrefersTheEarlierSource() {
        GridPlan<String> plan = new GridPlan<>(GridPlan.Order.SOURCE_FIRST,
                List.of(source().add("pine", 1), source().add("oak", 5)));
        assertEquals(List.of("pine"), plan.plan(slots(List.of("oak", "pine"))));
    }

    /** 足すときにまとめた数を、枠をまたいで数える(2 回に分けて足した 1 + 1 で 2 枠が埋まる)。 */
    @Test
    void mergesAmountsOfTheSameItem() {
        GridPlan<String> plan = new GridPlan<>(GridPlan.Order.SOURCE_FIRST, List.of(source().add("oak", 1).add("oak", 1)));
        assertEquals(List.of("oak", "oak"), plan.plan(slots(List.of("oak"), List.of("oak"))));
    }
}
