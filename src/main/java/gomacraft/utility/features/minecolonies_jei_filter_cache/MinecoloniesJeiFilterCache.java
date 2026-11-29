package gomacraft.utility.features.minecolonies_jei_filter_cache;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * MineColonies の JEI の plugin が、職ごとのレシピの一覧を作るときの、材料の絞り込みを軽くする(#75)。
 *
 * <p>なぜ: MineColonies 1.1.1420 の {@code JEIPlugin.onRecipesLoaded} は、作る職(建物の作業の部品)ごとに、
 * 覚えられる種類の全部のバニラのレシピについて、材料の欄の候補の品を 1 つずつ、その職のタグの規則
 * ({@code CraftingUtils.getIngredientValidatorBasedOnTags} —— 職の「do」・除外・許可のタグを品が持つか)に掛ける。
 * 同じ品(板材など)が多くのレシピに出るので、同じ問いを何度も繰り返す。この処理は、サーバからレシピの知らせ
 * ({@code CustomRecipeManagerMessage}。ログインのたびと、データパックの読み直しのたびに届く)を受けたときと、
 * JEI が使えるようになったとき({@code onRuntimeAvailable})に、毎回最初から走る。Java Flight Recorder の記録では、
 * 1 回の {@code onRecipesLoaded}(約 8 秒)のうち約 4 割がこの規則の問いだった(問いの中身は品の持つタグの集合を
 * 引くことで、集合そのものはハッシュの集合。重いのは問いの数)。
 *
 * <p>形: 1 回の {@code onRecipesLoaded} の間だけ、規則の答えを「規則の種類・職の名前・品」ごとに覚える
 * ({@link RulePass})。答えは元の規則に 1 回だけ問って決め、MineColonies の処理は写さない。終わりで覚えを捨てる
 * (次の受け取りでは、タグが変わっていても問い直す)。覚えるのはタグの規則だけで、職ごとに組み合わせたほかの
 * 条件(品の中身を見うるもの)は今までどおり毎回問う。
 *
 * <p>⚠ 前提: 規則の答えが、山の品だけで決まること。MineColonies 1.1.1420 の規則は {@code ItemStack.is(TagKey)} だけを
 * 見て、NeoForge 21.1.265 の {@code ItemStack.is(TagKey)} は品の {@code builtInRegistryHolder().is(tag)} だけを見る。
 * 職ごとのタグの名前の表({@code ModTags})は起動のときに作られ、その後は変わらない(どれも jar を読んで確かめた)。
 * マルチプレイでは、受け取りは client の main のスレッドの上で一続きに走り、タグの結び直しも同じスレッドなので、
 * その間にタグは変わらない。シングルプレイでは、内蔵のサーバのデータの読み直しが別のスレッドで品のタグを結び直し
 * うる。そのときは元の処理も途中で答えが変わりうる(覚えた答えは、読み直しの前か後のどちらかのもの)。
 *
 * <p>⚠ 版の限り: 当てる先(規則を作る 2 つのメソッドと {@code onRecipesLoaded})と規則の中身は MineColonies
 * 1.1.1420 を読んで決めた。MineColonies は版が細かく上がるので、範囲は 1.1 の系列にする(当て先が消えたら、当て先の
 * 試験か起動の 1 行が知らせる)。MineColonies の処理は呼ぶだけで写さない(MineColonies の
 * {@code neoforge.mods.toml} のライセンスは GPL3、jar の中の LICENSE は All Rights Reserved で、この Mod の MIT とは
 * 合わない)。
 *
 * <p>クライアントだけの機能(JEI の plugin の処理)。
 */
public final class MinecoloniesJeiFilterCache implements Feature {
    public static final String ID = "minecolonies_jei_filter_cache";

    @Override
    public String id() {
        return ID;
    }

    /** MineColonies は読んだ版から 1.1 の系列の終わりまで。JEI は 1.21.1 の系列(plugin のクラスが JEI の型を持つ)。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("minecolonies", "[1.1.1420,1.2)"), Requirement.of("jei", "[19,20)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
