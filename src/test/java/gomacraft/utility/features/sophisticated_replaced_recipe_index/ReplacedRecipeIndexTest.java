package gomacraft.utility.features.sophisticated_replaced_recipe_index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.features.sophisticated_replaced_recipe_index.client.ReplacedRecipeIndex;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.common.CraftingDisplaySpec;
import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.common.RecipeViewerDisplayCatalog;
import org.junit.jupiter.api.Test;

/**
 * 表の答えが、元の処理の答えと同じことを、Sophisticated Core の本物の型(catalog・spec)と合成の spec で比べる。
 * 同じ id を置き換える spec が複数あるとき(最初の spec が答え)・どの spec も置き換えない id・表を作った後に spec が
 * 足されたときを含む。
 *
 * <p>⚠ 元の {@code getCraftingDisplaySpecReplacing} そのものは呼べない(引数の {@code RecipeHolder} の初期化が
 * ゲームの起動(レジストリと FML)を要り、試験の中では作れない)。そこで元の処理を、1.5.35 の jar を読んだとおりの
 * 形({@link #original})で書き、catalog の spec の一覧({@code getCraftingSpecs})と spec の
 * {@code replacedRecipeIds} は本物を使う。
 */
class ReplacedRecipeIndexTest {
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("test", path);
    }

    private static CraftingDisplaySpec spec(String name, Set<ResourceLocation> replaced) {
        return new CraftingDisplaySpec(id("spec/" + name), false, 3, 3, NonNullList.create(), List.of(), List.of(),
                replaced, null);
    }

    /**
     * 元の処理(Sophisticated Core 1.5.35): {@code craftingSpecs.stream().filter(spec ->
     * spec.replacesCraftingRecipe(holder)).findFirst()}。{@code CraftingDisplaySpec.replacesCraftingRecipe} は
     * {@code replacedRecipeIds.contains(holder.id())}。
     */
    private static Optional<CraftingDisplaySpec> original(RecipeViewerDisplayCatalog catalog, ResourceLocation recipeId) {
        return catalog.getCraftingSpecs().stream().filter(spec -> spec.replacedRecipeIds().contains(recipeId)).findFirst();
    }

    /** 元の処理と表の答えを、与えた id の全部で比べる(どの spec が返るかまで同じであること)。 */
    private static void assertSameAnswers(RecipeViewerDisplayCatalog catalog, ReplacedRecipeIndex index,
            List<ResourceLocation> ids) {
        for (ResourceLocation recipeId : ids) {
            Optional<CraftingDisplaySpec> expected = original(catalog, recipeId);
            Optional<CraftingDisplaySpec> actual = index.find(recipeId);
            assertEquals(expected.isPresent(), actual.isPresent(), "置き換えるか: " + recipeId);
            expected.ifPresent(spec -> assertSame(spec, actual.get(), "最初の spec: " + recipeId));
        }
    }

    @Test
    void firstSpecWinsLikeTheOriginal() {
        RecipeViewerDisplayCatalog catalog = new RecipeViewerDisplayCatalog();
        CraftingDisplaySpec a = spec("a", Set.of(id("r1"), id("r2")));
        CraftingDisplaySpec b = spec("b", Set.of(id("r2"), id("r3")));
        CraftingDisplaySpec empty = spec("empty", Set.of());
        catalog.addCraftingSpec(empty);
        catalog.addCraftingSpec(a);
        catalog.addCraftingSpec(b);
        ReplacedRecipeIndex index = ReplacedRecipeIndex.build(catalog.getCraftingSpecs());
        assertSameAnswers(catalog, index, List.of(id("r1"), id("r2"), id("r3"), id("r4")));
        assertSame(a, index.find(id("r2")).orElseThrow(), "前の spec が勝つ");
    }

    @Test
    void rebuildsWhenSpecsAreAddedAfterTheFirstLookup() {
        RecipeViewerDisplayCatalog catalog = new RecipeViewerDisplayCatalog();
        catalog.addCraftingSpec(spec("a", Set.of(id("r1"))));
        ReplacedRecipeIndex first = ReplacedRecipeIndex.current(null, catalog.getCraftingSpecs());
        assertTrue(first.find(id("r2")).isEmpty());
        assertSame(first, ReplacedRecipeIndex.current(first, catalog.getCraftingSpecs()), "変わらなければ使い回す");

        catalog.addCraftingSpec(spec("b", Set.of(id("r1"), id("r2"))));
        ReplacedRecipeIndex second = ReplacedRecipeIndex.current(first, catalog.getCraftingSpecs());
        assertNotSame(first, second, "spec が足されたら作り直す");
        assertSameAnswers(catalog, second, List.of(id("r1"), id("r2"), id("r3")));
    }

    @Test
    void randomCatalogsGiveTheSameAnswers() {
        Random random = new Random(20261129L);
        for (int round = 0; round < 50; round++) {
            RecipeViewerDisplayCatalog catalog = new RecipeViewerDisplayCatalog();
            int specs = random.nextInt(40);
            for (int i = 0; i < specs; i++) {
                Set<ResourceLocation> replaced = new HashSet<>();
                int n = random.nextInt(4);
                for (int j = 0; j < n; j++) {
                    replaced.add(id("r" + random.nextInt(60)));
                }
                catalog.addCraftingSpec(spec(round + "_" + i, replaced));
            }
            List<ResourceLocation> ids = new ArrayList<>();
            for (int i = 0; i < 70; i++) {
                ids.add(id("r" + i));
            }
            assertSameAnswers(catalog, ReplacedRecipeIndex.build(catalog.getCraftingSpecs()), ids);
        }
    }
}
