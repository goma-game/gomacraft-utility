package gomacraft.utility.features.botanypots_recipe_cache;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Botany Pots の植木鉢の候補(品ごとに、置いたときに使うレシピの並び)の作りを軽くする(#87)。
 *
 * <p>なぜ: Botany Pots 21.1.44 の {@code RecipeCache.buildCache} は、品のレジストリの全部の品について既定の山を作り、
 * 品ごとに全部のレシピの {@code isCacheKey}({@code BasicCrop} などでは材料の {@code Ingredient.test})を掛ける。
 * 品の数 × レシピの数だけ {@code Ingredient.test} が走り、Java Flight Recorder の記録では、ログインの中の作物の
 * 作り(1219 件)が約 5.3 秒だった。作りは鉢が tick したときの遅延で、クライアントとサーバで別に持ち、Bookshelf の
 * レシピの版の番号が上がると作り直す(クライアントはログインのたびと {@code /reload} のたび、サーバは起動と
 * {@code /reload})。
 *
 * <p>形: 1 回の作りの間だけ、レシピを材料の品から引ける表({@link CandidateIndex})を作り、品ごとに回すレシピの並びを
 * 「その品に当たりうるもの」だけにする。当たるかの判定・候補への入れ方・ログは、今までどおり Botany Pots の処理が
 * 決めるので、作られる候補(品ごとのレシピの並びと、候補に入らなかったレシピの並び)は変わらない。表は作りの終わりで
 * 捨てる(レシピやタグが変わったら、Botany Pots の作り直しに乗って表も作り直す)。
 *
 * <p>表に載せるのは、判定が材料の {@code Ingredient.test} だけで決まると jar で読んだ種類({@code BasicCrop}・
 * {@code BasicSoil}・{@code BasicFertilizer}・{@code BasicPotInteraction} と、判定と材料の取り出しを上書きしない
 * その子)で、材料が独自の材料でも空でもないものだけ({@link RecipeKeys})。素の材料の {@code test} は
 * 「{@code getItems()} のどれかが同じ品か」なので、その品から引けば漏れない。ほかのレシピは全部の品で候補に残す。
 *
 * <p>⚠ 前提: {@code Ingredient.test} が、{@code getItems()} に無い品を通さないこと。パック(ATM10)の Mod の jar
 * (中に入った jar を含む)のうち、{@code test} に当てる mixin は 2 つ(どちらも jar を読んだ)。
 * <ul>
 *   <li>ModernFix 5.27.27 は、タグ 1 つの素の材料の {@code test} を、その時点のタグの所属で答える。{@code getItems()} も
 *       同じタグから作るが、作った並びは覚えて使い回す。だから、並びを作った後にタグだけが変わると({@code getItems()}
 *       が古いタグの並びのまま)、候補から品が欠けうる。サーバへ入ったクライアントは材料を品の並びで受け取る(タグの
 *       材料にならない)ので、クライアントでは起きない。サーバ(とシングルプレイ)で起きるかは確かめていない。</li>
 *   <li>AE2 Fluid Crafting Terminal 19.1.3 は、液体の部品を持つ仮の品だけを通す(既定の山には部品が無いので、
 *       ここでは効かない)。</li>
 * </ul>
 * 品を足して通す mixin が足されると、候補から品が欠けうる(赤くならない)。そのときはこの機能を切る。
 *
 * <p>⚠ 版の限り: {@code buildCache} の形(品ごとに既定の山を作ってから、レシピの並びを回す)と、上の種類の判定は
 * Botany Pots 21.1.44 を読んで決めた。判定が変わると候補が黙って欠けうるので、版の範囲を読んだ版に絞る(上げるときは
 * jar を読み直す)。Botany Pots の処理は呼ぶだけで写さない(Botany Pots のライセンスは LGPL 2.1 で、この Mod の
 * MIT とは合わない)。
 *
 * <p>クライアントとサーバの両方の機能。
 */
public final class BotanyPotsRecipeCache implements Feature {
    public static final String ID = "botanypots_recipe_cache";

    @Override
    public String id() {
        return ID;
    }

    /** 判定の形に依るので、読んだ版だけにする。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("botanypots", "[21.1.44,21.1.45)"));
    }
}
