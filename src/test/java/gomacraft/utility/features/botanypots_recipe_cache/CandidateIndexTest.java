package gomacraft.utility.features.botanypots_recipe_cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * 表を挟んでも、Botany Pots の作りの形(品ごとに既定の山の品を作り、レシピの並びを回して判定に当たったものを
 * 品の候補に足し、候補に入らなかったレシピの並びから除く)の答えが変わらないこと(合成の品とレシピ)。
 */
class CandidateIndexTest {
    /**
     * 合成のレシピ。{@code keys} が null なら表に載せない種類(独自の材料・知らない種類)で、判定は {@code other}。
     * null でなければ、判定は「鍵の集まりに品が在るか」(素の材料の test の形)。
     */
    record Recipe(String name, List<String> keys, List<String> other) {
        boolean test(String key) {
            return keys != null ? keys.contains(key) : other.contains(key);
        }
    }

    /** 作りの答え: 品ごとの候補の並び(品の順も残す)と、候補に入らなかったレシピの並び。 */
    record Built(Map<String, List<Recipe>> lookup, List<Recipe> uncached) {
    }

    /** 元の形。{@code values} は品ごとに回すレシピの並びを返す(元は全部の並び)。 */
    private static Built build(List<String> items, Function<String, String> defaultKey, List<Recipe> recipes,
            Function<String, Collection<Recipe>> values) {
        Map<String, List<Recipe>> lookup = new LinkedHashMap<>();
        List<Recipe> uncached = new LinkedList<>(recipes);
        for (String item : items) {
            String key = defaultKey.apply(item);
            for (Recipe recipe : values.apply(key)) {
                if (recipe.test(key)) {
                    lookup.computeIfAbsent(item, i -> new ArrayList<>()).add(recipe);
                    uncached.remove(recipe);
                }
            }
        }
        return new Built(lookup, new ArrayList<>(uncached));
    }

    private static Built naive(List<String> items, Function<String, String> key, List<Recipe> recipes) {
        return build(items, key, recipes, k -> recipes);
    }

    private static Built indexed(List<String> items, Function<String, String> key, List<Recipe> recipes) {
        CandidateIndex<String, Recipe> index = new CandidateIndex<>(recipes, r -> {
            if (r.name().startsWith("throws")) {
                throw new IllegalStateException("keys");
            }
            return r.keys();
        });
        return build(items, key, recipes, index::candidates);
    }

    @Test
    void handPickedCasesKeepOrder() {
        List<String> items = List.of("air", "wheat_seeds", "carrot", "potion", "dirt", "barrier");
        // 既定の山が別の品になる品(potion → water_bottle)と、空の山(air → air)
        Function<String, String> key = item -> item.equals("potion") ? "water_bottle" : item;
        List<Recipe> recipes = List.of(
                new Recipe("custom_a", null, List.of("carrot", "dirt")),
                new Recipe("wheat", List.of("wheat_seeds", "wheat_seeds"), null),
                new Recipe("nothing", List.of("unknown_item"), null),
                new Recipe("bottle", List.of("water_bottle", "potion"), null),
                new Recipe("custom_b", null, List.of("carrot")),
                new Recipe("carrot", List.of("carrot"), null),
                new Recipe("throws_x", List.of("dirt"), null),
                new Recipe("empty_tag", List.of("barrier"), null));

        Built expected = naive(items, key, recipes);
        Built actual = indexed(items, key, recipes);
        assertEquals(expected, actual);
        assertEquals(List.of("custom_a", "custom_b", "carrot"),
                actual.lookup().get("carrot").stream().map(Recipe::name).toList(), "元の並びの順");
        assertEquals(List.of("bottle"), actual.lookup().get("potion").stream().map(Recipe::name).toList(),
                "既定の山の品で引く");
        assertEquals(List.of("nothing"), actual.uncached().stream().map(Recipe::name).toList());
    }

    @Test
    void emptyRecipes() {
        assertEquals(naive(List.of("a", "b"), k -> k, List.of()), indexed(List.of("a", "b"), k -> k, List.of()));
    }

    @Test
    void randomCasesMatchTheNaiveBuild() {
        Random random = new Random(87);
        for (int round = 0; round < 300; round++) {
            int itemCount = 1 + random.nextInt(40);
            List<String> items = new ArrayList<>();
            for (int i = 0; i < itemCount; i++) {
                items.add("item" + i);
            }
            // 一部の品は、既定の山が別の品(か、どれにも無い品)になる
            Map<String, String> remap = new LinkedHashMap<>();
            for (String item : items) {
                if (random.nextInt(8) == 0) {
                    remap.put(item, random.nextBoolean() ? "item" + random.nextInt(itemCount) : "other");
                }
            }
            Function<String, String> key = item -> remap.getOrDefault(item, item);

            List<Recipe> recipes = new ArrayList<>();
            int recipeCount = random.nextInt(30);
            for (int r = 0; r < recipeCount; r++) {
                List<String> keys = new ArrayList<>();
                int n = random.nextInt(4);
                for (int k = 0; k < n; k++) {
                    keys.add(random.nextInt(5) == 0 ? "missing" : "item" + random.nextInt(itemCount + 3));
                }
                int kind = random.nextInt(6);
                if (kind == 0) {
                    recipes.add(new Recipe("custom" + r, null, keys));
                } else if (kind == 1) {
                    recipes.add(new Recipe("throws" + r, keys, null));
                } else {
                    recipes.add(new Recipe("basic" + r, keys, null));
                }
            }

            Built expected = naive(items, key, recipes);
            Built actual = indexed(items, key, recipes);
            assertEquals(expected.lookup(), actual.lookup(), "round " + round);
            assertEquals(expected.uncached(), actual.uncached(), "round " + round);
        }
    }

    @Test
    void candidatesSkipRecipesThatCannotMatch() {
        List<Recipe> recipes = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            recipes.add(new Recipe("r" + i, List.of("seed" + i), null));
        }
        recipes.add(new Recipe("custom", null, List.of()));
        CandidateIndex<String, Recipe> index = new CandidateIndex<>(recipes, Recipe::keys);
        assertEquals(100, index.indexed());
        assertEquals(1, index.always());
        assertEquals(List.of("r7", "custom"), index.candidates("seed7").stream().map(Recipe::name).toList());
        assertTrue(index.candidates("stone").stream().allMatch(r -> r.name().equals("custom")));
    }
}
