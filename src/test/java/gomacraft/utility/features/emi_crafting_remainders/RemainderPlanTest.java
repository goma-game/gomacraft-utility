package gomacraft.utility.features.emi_crafting_remainders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * 計画が、EMI 1.1.24 の元の処理(格子を組み、空の行と列を除き、{@code (i / 3) * 幅 + (i % 3)} の位置の答えを使う)を
 * 既定の形の残る品で走らせたときと同じ残る品を付けることを、合成の格子で見る。
 *
 * <p>元の処理の模型は、EMI 1.1.24 の {@code setRemainders} と Minecraft の {@code CraftingInput#ofPositioned} を読んで
 * 動きを独立に書き直したもの(コードは写していない)。空の材料は null、空でないのに品の無い材料は空の並びで表す。
 */
class RemainderPlanTest {
    /** 合成の品。{@code empty} は格子に置いたときに空の品になるもの、{@code remainder} は残る品(無ければ null)。 */
    record Tok(int id, boolean empty, String remainder) {}

    /** 元の処理の動きの模型。途中で例外になったら null(元の処理は記録して止まる)。 */
    static Map<Tok, String> original(List<List<Tok>> slots) {
        Map<Tok, String> out = new HashMap<>();
        if (slots.size() > 9) {
            return null;
        }
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i) == null) {
                continue;
            }
            Tok[] grid = new Tok[9];
            for (int j = 0; j < slots.size(); j++) {
                if (j != i && slots.get(j) != null) {
                    if (slots.get(j).isEmpty()) {
                        // 最初の品を取れない
                        return null;
                    }
                    grid[j] = slots.get(j).get(0);
                }
            }
            for (Tok stack : slots.get(i)) {
                grid[i] = stack;
                int minX = 3, minY = 3, maxX = -1, maxY = -1;
                for (int k = 0; k < 9; k++) {
                    if (grid[k] != null && !grid[k].empty()) {
                        minX = Math.min(minX, k % 3);
                        minY = Math.min(minY, k / 3);
                        maxX = Math.max(maxX, k % 3);
                        maxY = Math.max(maxY, k / 3);
                    }
                }
                int w = maxX < 0 ? 0 : maxX - minX + 1;
                int h = maxY < 0 ? 0 : maxY - minY + 1;
                int idx = (i / 3) * w + (i % 3);
                if (idx >= w * h) {
                    return null;
                }
                Tok cell = grid[(minY + idx / w) * 3 + (minX + idx % w)];
                String r = cell == null || cell.empty() ? null : cell.remainder();
                if (r != null) {
                    out.put(stack, r);
                }
            }
        }
        return out;
    }

    static List<RemainderPlan.Assignment<Tok, String>> plan(List<List<Tok>> slots) {
        return RemainderPlan.plan(slots, Tok::empty, t -> Optional.ofNullable(t.remainder()));
    }

    @Test
    void sameRemaindersAsTheOriginalWheneverItPlans() {
        Random random = new Random(75);
        int planned = 0;
        for (int round = 0; round < 20000; round++) {
            List<Tok> pool = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                pool.add(new Tok(t, random.nextInt(25) == 0, random.nextInt(3) == 0 ? "r" + t : null));
            }
            int size = 1 + random.nextInt(random.nextInt(20) == 0 ? 10 : 9);
            List<List<Tok>> slots = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                if (random.nextInt(5) < 2) {
                    slots.add(null);
                    continue;
                }
                List<Tok> stacks = new ArrayList<>();
                // まれに、空でないのに品の無い材料
                int n = random.nextInt(30) == 0 ? 0 : 1 + random.nextInt(4);
                for (int k = 0; k < n; k++) {
                    stacks.add(pool.get(random.nextInt(pool.size())));
                }
                slots.add(stacks);
            }
            List<RemainderPlan.Assignment<Tok, String>> plan = plan(slots);
            if (plan == null) {
                continue;
            }
            planned++;
            Map<Tok, String> expected = original(slots);
            assertNotNull(expected, () -> "計画したのに元の処理は途中で止まる: " + slots);
            Map<Tok, String> actual = new HashMap<>();
            plan.forEach(a -> actual.put(a.stack(), a.remainder()));
            assertEquals(expected, actual, () -> "格子: " + slots);
        }
        assertTrue(planned > 5000, "計画を作った数が少ない: " + planned);
    }

    @Test
    void declinesWhenTheOriginalWouldLookAtAnotherCell() {
        Tok bucket = new Tok(1, false, "bucket");
        Tok stick = new Tok(2, false, null);
        // 左の列が空: 元の処理は除いた後の格子で別のマスを見る
        assertNull(plan(Arrays.asList(null, List.of(bucket), List.of(stick))));
        // 上の行が空
        assertNull(plan(Arrays.asList(null, null, null, List.of(bucket))));
        // 空でないのに品の無い材料: 元の処理は最初の品を取れずに止まり、残る品を付けない
        List<List<Tok>> noStacks = Arrays.asList(List.of(bucket), List.of());
        assertNull(original(noStacks));
        assertNull(plan(noStacks));
        // 置くと空になる品がある
        assertNull(plan(List.of(List.of(bucket, new Tok(3, true, null)))));
        // 10 を超える材料
        List<List<Tok>> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ten.add(List.of(stick));
        }
        assertNull(plan(ten));
    }

    @Test
    void plansTheUsualShapes() {
        Tok bucket = new Tok(1, false, "bucket");
        Tok wheat = new Tok(2, false, null);
        // ケーキの形(3 × 3 の全部)
        List<List<Tok>> cake = List.of(
                List.of(bucket), List.of(bucket), List.of(bucket),
                List.of(wheat), List.of(wheat), List.of(wheat),
                List.of(wheat), List.of(wheat), List.of(wheat));
        List<RemainderPlan.Assignment<Tok, String>> plan = plan(cake);
        assertNotNull(plan);
        assertEquals(3, plan.size());
        assertEquals(Map.of(bucket, "bucket"), original(cake));
        // 材料が無い
        assertEquals(List.of(), plan(Arrays.asList(null, null)));
    }
}
