package gomacraft.utility.features.emi_crafting_remainders;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * EMI が作業台のレシピを作るときの「クラフトで残る品」(バケツ・瓶など)の調べを、格子を組まずに行う(#75)。
 *
 * <p>なぜ: EMI 1.1.24 の {@code EmiShapedRecipe.setRemainders}(形のある・形の無い作業台のレシピの両方が通る)は、
 * 材料の品 1 つごとに 3 × 3 の格子を組み直し、レシピに格子の全部のマスの残る品を問う。タグの材料は品が多いので、
 * レシピ 1 つで数百回になる。Java Flight Recorder の記録では、EMI の読み込みの中の EMI 本体の plugin の約 8 秒のうち
 * 約 5 秒がここだった(格子の品の写し・材料の数え直し)。
 *
 * <p>形: レシピの残る品の決め方が Minecraft の既定({@code Recipe#getRemainingItems} を上書きしていない —— 各マスの品の
 * 残る品をそのマスに置く)なら、品ごとに残る品を直接問う({@link RemainderPlan})。既定の形では答えが品だけで決まり、
 * 元の処理が使う位置が同じマスを指す場合に限って使うので、付く残る品は元の処理と同じ。上書きしているレシピ・位置が
 * ずれうる格子・途中で例外が出たときは、元の処理をそのまま走らせる。機能を止めている間も元の処理。
 *
 * <p>⚠ 版の限り: 中身は EMI 1.1.24 を読んで決めた。版の範囲を 1.1 の系列に絞る。EMI のコードは写していない。
 *
 * <p>クライアントだけの機能。
 */
public final class EmiCraftingRemainders implements Feature {
    public static final String ID = "emi_crafting_remainders";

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
