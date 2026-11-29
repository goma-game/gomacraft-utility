package gomacraft.utility.features.sophisticated_replaced_recipe_index;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Sophisticated 系(Storage・Storage in Motion・Backpacks)のレシピの表示の「置き換えるレシピ」の判定を、
 * レシピの id から引ける表にして軽くする(#82)。
 *
 * <p>なぜ: Sophisticated Core 1.5.35 の {@code RecipeViewerDisplayCatalog.getCraftingDisplaySpecReplacing} は、
 * spec の一覧を頭から流し、{@code replacedRecipeIds} がレシピの id を含む最初の spec を返す。各 Mod の EMI の
 * plugin は、これを使う判定({@code replacesCraftingRecipe})を {@code EmiRegistry.removeRecipes} に渡し、EMI は
 * レシピの bake で登録されたレシピの全部にその判定を掛ける(レシピの数 × spec の数)。Java Flight Recorder の
 * 記録では、EMI のレシピの bake の中のこの判定が約 6.1 秒で(大半が Storage in Motion の判定)、末端は spec ごとの
 * 小さな集合の {@code contains} だった。
 *
 * <p>形: catalog ごとに、レシピの id → 最初の spec の表を、最初に問われたときに作る({@code client.ReplacedRecipeIndex})。
 * spec の一覧の順に、まだ表に無い id だけを入れるので、答えは元の「最初の spec」と同じ。答えが依るのは spec の
 * 一覧とレシピの id だけで、spec は record・{@code replacedRecipeIds} は作るときに {@code Set.copyOf} で固めてあり、
 * 一覧は {@code addCraftingSpec} で足されるだけ(減らす口は無い)。だから spec の数が表を作ったときと違えば作り直す。
 * catalog は plugin の登録のたびに新しく作られるので、EMI の作り直しをまたいで古い答えは使わない。
 * 機能を止めている間は元の処理のまま(表は捨てずに残るが、次に使う前に spec の数で確かめる)。
 *
 * <p>JEI・REI の側の呼び出しも同じ答えのまま速くなる。
 *
 * <p>⚠ 版の限り: 判定の中身は Sophisticated Core 1.5.35 を読んで決めた。版の範囲をその系列に絞る。
 * Sophisticated Core のコードは写していない(record の accessor を呼ぶだけ)。Sophisticated Core の
 * {@code neoforge.mods.toml} のライセンスは All Rights Reserved。
 *
 * <p>クライアントだけの機能。
 */
public final class SophisticatedReplacedRecipeIndex implements Feature {
    public static final String ID = "sophisticated_replaced_recipe_index";

    @Override
    public String id() {
        return ID;
    }

    /** 判定の中身に依るので、読んだ版からその系列の終わりまでに絞る。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("sophisticatedcore", "[1.5.35,1.6)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
