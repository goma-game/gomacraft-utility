package gomacraft.utility.features.sophisticated_replaced_recipe_index.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.common.CraftingDisplaySpec;

/**
 * 1 つの catalog の spec の一覧から作る、レシピの id → 最初の spec の表(理由は
 * {@code SophisticatedReplacedRecipeIndex})。作った後は変えない(別のスレッドから引いても、作りかけを見ない)。
 */
public final class ReplacedRecipeIndex {
    private final int specCount;
    private final Map<ResourceLocation, CraftingDisplaySpec> firstSpec;

    private ReplacedRecipeIndex(int specCount, Map<ResourceLocation, CraftingDisplaySpec> firstSpec) {
        this.specCount = specCount;
        this.firstSpec = firstSpec;
    }

    /**
     * 表を作る。spec の一覧の順に、まだ表に無い id だけを入れる(元の処理の「頭から流して最初に当たった spec」と
     * 同じ答えにするため)。
     */
    public static ReplacedRecipeIndex build(List<CraftingDisplaySpec> specs) {
        // 数は流す前に取る(流している間に足された spec を、表に入れずに数えてしまわないように)
        int specCount = specs.size();
        Map<ResourceLocation, CraftingDisplaySpec> first = new HashMap<>();
        for (CraftingDisplaySpec spec : specs.subList(0, specCount)) {
            for (ResourceLocation id : spec.replacedRecipeIds()) {
                first.putIfAbsent(id, spec);
            }
        }
        return new ReplacedRecipeIndex(specCount, Map.copyOf(first));
    }

    /**
     * 手元の表が今の spec の一覧に合えばそれを、合わなければ(無い・spec が足された)作り直した表を返す。
     * 一覧は足されるだけなので、数が同じなら中身も同じ。
     */
    public static ReplacedRecipeIndex current(ReplacedRecipeIndex cached, List<CraftingDisplaySpec> specs) {
        if (cached != null && cached.specCount == specs.size()) {
            return cached;
        }
        return build(specs);
    }

    /** そのレシピの id を置き換える最初の spec。 */
    public Optional<CraftingDisplaySpec> find(ResourceLocation recipeId) {
        return Optional.ofNullable(firstSpec.get(recipeId));
    }
}
