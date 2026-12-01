package gomacraft.utility.features.rs_emi_hover_fix;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Refined Storage の EMI の統合(refinedstorage-emi-integration)が、格子と資源の欄の品にカーソルを載せたときに
 * 例外を投げるのを止める(#117)。
 *
 * <p>なぜ: 統合の {@code GridEmiStackProvider}・{@code ResourceEmiStackProvider} は、Refined Storage の
 * 「レシピ Mod の材料への変換」({@code RefinedStorageApi.getIngredientConverter().convertToIngredient})の答えを、
 * 確かめずに EMI の {@code EmiIngredient} へ型を変える。この変換は、登録された変換を順に問い、最初に答えたものを
 * 返す(Refined Storage 2.0.9 の {@code CompositeRecipeModIngredientConverter})。JEI の統合
 * (refinedstorage-jei-integration)も一緒に入っていると、JEI の側の変換が先に答え、JEI の材料の型
 * (品なら {@code ItemStack})を返す。そのため、EMI がカーソルの下の品を問うたびに {@code ClassCastException} が出る
 * (EMI のツールチップの「Error rendering tooltip」。上流の refinedstorage-emi-integration の Issue 43 —— 統合の
 * GitHub のリポジトリ)。
 * EMI は品の問い合わせの例外を拾わないので、カーソルの下の品を問うこの Mod の操作(格子の品の上での
 * Alt + クリックなど)も、同じ例外で止まる。
 *
 * <p>形: 統合の中の {@code convertToIngredient} の呼び出しを包み、答えが {@code EmiIngredient} でないときだけ、
 * 資源の鍵から EMI の品を作り直す(品と液体。統合の EMI の側の変換
 * {@code EmiRecipeModIngredientConverter} と同じ作り方)。作れない種類は「答え無し」にする(例外の代わりに、
 * EMI がその欄を品として扱わないだけ)。答えが元から {@code EmiIngredient} なら何もしない(上流が直れば素通り)。
 *
 * <p>⚠ 版の限り: 当て先は refinedstorage-emi-integration 1.0.0(NeoForge)を読んで決めた。範囲は 1.0 の系列にする
 * (当て先が消えたら、当て先の試験か起動の 1 行が知らせる)。EMI の品の作り方は、統合の
 * {@code EmiRecipeModIngredientConverter#convertToIngredient} から写した(出典は {@code HoverIngredient})。
 *
 * <p>クライアントだけの機能(EMI の画面の問い合わせ)。
 */
public final class RsEmiHoverFix implements Feature {
    public static final String ID = "rs_emi_hover_fix";

    @Override
    public String id() {
        return ID;
    }

    /** EMI の統合は読んだ版から 1.0 の系列の終わりまで。Refined Storage は 2.0 の系列(資源の型を読む)。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(
                Requirement.of("refinedstorage_emi_integration", "[1.0.0,1.1)"),
                Requirement.of("refinedstorage", "[2.0,2.1)"),
                Requirement.of("emi", "[1.1,1.2)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    /** 遊ぶ人には見せない(持ち主の決定)。設定のファイルでは切れる。 */
    @Override
    public boolean shownInClientSettings() {
        return false;
    }
}
