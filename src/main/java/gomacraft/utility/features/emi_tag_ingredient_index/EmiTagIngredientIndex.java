package gomacraft.utility.features.emi_tag_ingredient_index;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * EMI が品の並びをタグにまとめる処理({@code EmiTags.getIngredient})で、調べるタグを、まとめうるものだけにする(#75)。
 *
 * <p>なぜ: EMI 1.1.24 の {@code getIngredient} は、品の集まり(2 つ以上)ごとに、レジストリの全部のタグを大きい順に
 * 流し、中身が全部その集まりに含まれるタグを選ぶ(選んだ分を集まりから抜き、空になったら止める)。同じ集まりの答えは
 * 覚えるが、初めての集まりはタグの全部を調べる。レシピの材料の多くがここを通り(EMI の材料の作りと、JEI の plugin を
 * 写す JEMI のレシピ)、Java Flight Recorder の記録では、EMI の読み込みの中のこの処理の 3 割ほどが全部のタグへの
 * {@code containsAll} だった。
 *
 * <p>形: タグの中身の先頭の品 → タグ、の表を作り({@link TagCandidateIndex})、集まりの品から引いたタグだけを、元の
 * 並びの順で元の処理に渡す。中身が全部含まれるタグは先頭の品も含まれるので必ず渡り、渡さないタグは元の処理でも何も
 * 起きない(先頭の品が集まりに無いので {@code containsAll} が偽)。選び方・抜き方・止め方・覚え方は元の処理のまま
 * なので、答えは同じ。表は、作った元の並びと同じもの(参照)のときだけ使う(EMI はタグを読み直すたびに並びを作り直し、
 * タグの中身もそのときだけ作り直す)。機能を止めている間は、元の処理が全部のタグを調べる。
 *
 * <p>⚠ 版の限り: 中身は EMI 1.1.24 を読んで決めた。版の範囲を 1.1 の系列に絞る。EMI のコードは写していない。
 *
 * <p>クライアントだけの機能。
 */
public final class EmiTagIngredientIndex implements Feature {
    public static final String ID = "emi_tag_ingredient_index";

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
