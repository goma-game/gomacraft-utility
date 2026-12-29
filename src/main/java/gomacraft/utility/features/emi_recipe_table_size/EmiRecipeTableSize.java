package gomacraft.utility.features.emi_recipe_table_size;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * EMI のレシピの準備の終わりの、「品 → レシピ」の表の写しを速くする(#245)。
 *
 * <p>なぜ: EMI 1.1.24 の {@code EmiRecipes$Manager} は、材料と出来上がりの表を 1 度作ってから、同じ並び順のまま別の表へ
 * 写す。写し先は小さい大きさから育つので、元の表の並び(= ハッシュの順)で入れると、置き場が一か所に固まり、1 件入れる
 * たびに長い列を比べる。重さは品の種類の数で決まり、ある範囲では 1 件あたり数回、別の範囲では千回を超える。ATM10 8.8 で
 * 品が増えてその範囲に入り、Java Flight Recorder の記録では、準備の標本の 72% が出来上がりの表のこの 1 行だった
 * (比べるたびに品の中身を組み直す Sophisticated 系の品が多く、いっそう重い)。
 *
 * <p>形: 写す前に、写し先を元の件数に合わせた大きさにする。入れる物と順は変えないので、表の中身は同じ。
 *
 * <p>⚠ 版の限り: 中身は EMI 1.1.24 を読んで決めた。版の範囲を 1.1 の系列に絞る。EMI のコードは写していない。
 *
 * <p>クライアントだけの機能。
 */
public final class EmiRecipeTableSize implements Feature {
    public static final String ID = "emi_recipe_table_size";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("emi", "[1.1,1.2)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
