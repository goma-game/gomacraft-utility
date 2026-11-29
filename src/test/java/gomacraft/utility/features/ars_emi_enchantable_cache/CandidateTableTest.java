package gomacraft.utility.features.ars_emi_enchantable_cache;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * 表の形と、「元の処理が並びの品を全部調べる」形に表を挟んでも一覧が変わらないこと(合成の品とエンチャント)。
 */
class CandidateTableTest {
    /** 合成の品: 名前と、その品で付けられるエンチャントの集合。 */
    record Item(String name, Set<String> supports) {
    }

    private static final Item BOOK = new Item("book", Set.of());
    private static final Item ENCHANTED_BOOK = new Item("enchanted_book", Set.of());

    private static CandidateTable<String, Item, Item> table(List<Item> items, int[] asked) {
        return new CandidateTable<>(items.iterator(), item -> item,
                item -> item == BOOK || item == ENCHANTED_BOOK,
                (enchantment, probe) -> {
                    asked[0]++;
                    if (probe.name().startsWith("broken")) {
                        throw new IllegalStateException("probe");
                    }
                    return probe.supports().contains(enchantment);
                });
    }

    private static <T> List<T> list(Iterator<T> it) {
        List<T> out = new ArrayList<>();
        it.forEachRemaining(out::add);
        return out;
    }

    @Test
    void sameKeyIsComputedOnceAndKeepsOrder() {
        Item sword = new Item("sword", Set.of("sharpness"));
        Item pick = new Item("pick", Set.of("efficiency"));
        Item axe = new Item("axe", Set.of("sharpness", "efficiency"));
        int[] asked = {0};
        CandidateTable<String, Item, Item> t = table(List.of(sword, BOOK, pick, axe, ENCHANTED_BOOK), asked);

        assertEquals(List.of(sword, BOOK, axe, ENCHANTED_BOOK), list(t.candidates("sharpness")));
        int afterFirst = asked[0];
        assertEquals(3, afterFirst, "本は問わない");
        assertEquals(List.of(sword, BOOK, axe, ENCHANTED_BOOK), list(t.candidates("sharpness")));
        assertEquals(afterFirst, asked[0], "同じ鍵の 2 回目は問わない");
        assertEquals(List.of(BOOK, pick, axe, ENCHANTED_BOOK), list(t.candidates("efficiency")));
        assertEquals(2, t.computed());
    }

    @Test
    void failuresStayCandidates() {
        Item broken = new Item("broken", Set.of());
        Item plain = new Item("plain", Set.of());
        int[] asked = {0};
        CandidateTable<String, Item, Item> probeFails = new CandidateTable<>(List.of(plain, broken).iterator(),
                item -> {
                    if (item == broken) {
                        throw new IllegalStateException("default instance");
                    }
                    return item;
                }, item -> false, (e, p) -> false);
        assertEquals(List.of(broken), list(probeFails.candidates("x")), "見本を作れない品は候補");

        CandidateTable<String, Item, Item> askFails = table(List.of(plain, broken), asked);
        assertEquals(List.of(broken), list(askFails.candidates("x")), "問いが例外の品は候補");
    }

    /**
     * 元の処理の形(並びの品を全部、本か canEnchant が真で、かつ段などの残りの条件に合うものを残す)に、表を挟んだ
     * ときと挟まないときの一覧が、どのエンチャントと段でも同じになること。
     */
    @Test
    void filteredListEqualsUnfilteredForEveryRecipe() {
        List<String> enchantments = List.of("sharpness", "efficiency", "unbreaking", "mending");
        List<Item> items = new ArrayList<>();
        items.add(BOOK);
        IntStream.range(0, 200).forEach(i -> {
            Set<String> supports = enchantments.stream().filter(e -> (i + e.length()) % 3 == 0)
                    .collect(Collectors.toSet());
            items.add(new Item("item" + i, supports));
        });
        items.add(ENCHANTED_BOOK);
        // 残りの条件(段・相性): 品と段で変わる、canEnchant とは別の条件
        BiPredicate<Item, Integer> rest = (item, level) -> (item.name().hashCode() + level) % 4 != 0;
        Map<String, Integer> maxLevel = Map.of("sharpness", 5, "efficiency", 5, "unbreaking", 3, "mending", 1);

        int[] asked = {0};
        CandidateTable<String, Item, Item> t = table(items, asked);
        for (String e : enchantments) {
            for (int level = 1; level <= maxLevel.get(e); level++) {
                int lv = level;
                List<Item> original = new ArrayList<>();
                for (Item item : items) {
                    boolean book = item == BOOK || item == ENCHANTED_BOOK;
                    if ((book || item.supports().contains(e)) && rest.test(item, lv)) {
                        original.add(item);
                    }
                }
                List<Item> filtered = new ArrayList<>();
                for (Item item : list(t.candidates(e))) {
                    boolean book = item == BOOK || item == ENCHANTED_BOOK;
                    if ((book || item.supports().contains(e)) && rest.test(item, lv)) {
                        filtered.add(item);
                    }
                }
                assertEquals(original, filtered, e + " " + lv);
            }
        }
        assertEquals(enchantments.size(), t.computed(), "エンチャントごとに 1 回");
    }
}
