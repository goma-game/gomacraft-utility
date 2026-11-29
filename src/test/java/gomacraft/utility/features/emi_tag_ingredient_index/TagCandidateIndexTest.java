package gomacraft.utility.features.emi_tag_ingredient_index;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 表で絞ったタグの並びを元の処理に渡したときの答えが、全部のタグを渡したときと同じことを、合成のタグで比べる。
 * 入れ子のタグ・重なるタグ・同じ中身のタグ・中身が 2 つ未満のタグ・同じ品を 2 度持つタグを含む。
 *
 * <p>元の処理は、EMI 1.1.24 の {@code EmiTags.getIngredient} のタグを流す部分を、jar を読んだとおりの形
 * ({@link #choose})で書く(EMI の型はゲームの起動を要るので、品とタグは文字列と小さな record で置く)。
 */
class TagCandidateIndexTest {
    record Tag(String name, List<String> values) {}

    /**
     * 元の処理: タグの並びを頭から流し、中身が 2 つ未満なら読み飛ばし、まだ残っている品が中身を全部含むなら中身を
     * 抜いてタグを選び、残りが空になったら止める。
     */
    private static List<Tag> choose(List<Tag> tags, Set<String> keys) {
        Map<String, Integer> map = new HashMap<>();
        for (String k : keys) {
            map.put(k, 0);
        }
        List<Tag> chosen = new ArrayList<>();
        for (Tag tag : tags) {
            List<String> values = tag.values();
            if (values.size() < 2) {
                continue;
            }
            if (map.keySet().containsAll(values)) {
                values.forEach(map::remove);
                chosen.add(tag);
            }
            if (map.isEmpty()) {
                break;
            }
        }
        return chosen;
    }

    @Test
    void sameAnswersAsScanningAllTags() {
        Random random = new Random(75);
        List<String> items = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            items.add("item" + i);
        }
        List<Tag> tags = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            int size = random.nextInt(8);
            List<String> values = new ArrayList<>();
            for (int j = 0; j < size; j++) {
                values.add(items.get(random.nextInt(items.size())));
            }
            tags.add(new Tag("t" + i, values));
        }
        // 入れ子(大きいタグの一部)と、同じ中身のタグ
        tags.add(new Tag("all", List.copyOf(items)));
        tags.add(new Tag("half", List.copyOf(items.subList(0, 30))));
        tags.add(new Tag("half_again", List.copyOf(items.subList(0, 30))));
        tags.add(new Tag("dup", List.of("item1", "item1", "item2")));
        // EMI と同じく、大きい順に並べる
        tags.sort(Comparator.comparingInt((Tag t) -> t.values().size()).reversed());

        TagCandidateIndex<Tag> index = TagCandidateIndex.build(tags, Tag::values);
        int checked = 0;
        for (int round = 0; round < 3000; round++) {
            Set<String> keys = new LinkedHashSet<>();
            if (round % 5 == 0) {
                // タグの中身そのもの・いくつかのタグの和(まとめられる集まり)
                for (int k = 0; k <= random.nextInt(3); k++) {
                    keys.addAll(tags.get(random.nextInt(tags.size())).values());
                }
            } else {
                int size = 2 + random.nextInt(40);
                for (int j = 0; j < size; j++) {
                    keys.add(items.get(random.nextInt(items.size())));
                }
            }
            if (keys.size() < 2) {
                continue;
            }
            assertEquals(choose(tags, keys), choose(index.candidates(keys), keys), "集まり: " + keys);
            checked++;
        }
        assertEquals(true, checked > 2000);
    }

    @Test
    void candidatesKeepTheOriginalOrder() {
        List<Tag> tags = List.of(
                new Tag("a", List.of("x", "y", "z")),
                new Tag("b", List.of("y", "z")),
                new Tag("c", List.of("x", "z")),
                new Tag("single", List.of("x")));
        TagCandidateIndex<Tag> index = TagCandidateIndex.build(tags, Tag::values);
        assertEquals(List.of(tags.get(0), tags.get(1), tags.get(2)), index.candidates(List.of("y", "x")));
        assertEquals(List.of(), index.candidates(List.of("z")));
    }
}
