package gomacraft.utility.features.rs_jei_hover_fix;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Refined Storage の JEI の統合(refinedstorage-jei-integration)が、EMI の統合と並ぶと、格子と資源の欄の品に
 * カーソルを載せたときに例外を投げるのを止める。{@code rs_emi_hover_fix}(#117)の逆の向き。
 *
 * <p>なぜ: Refined Storage の「レシピ Mod の材料への変換」({@code RefinedStorageApi.getIngredientConverter()
 * .convertToIngredient})は、登録された変換を順に問い、最初に答えたものを返す(Refined Storage 2.0.9 の
 * {@code CompositeRecipeModIngredientConverter})。どちらの統合の変換が先に答えるかは登録の順で決まる。EMI の統合の
 * 変換が先だと、EMI の品({@code ItemEmiStack} など)が返り、JEI の統合の {@code GridGuiContainerHandler}・
 * {@code ResourceGuiContainerHandler} がそれを確かめずに JEI の {@code IIngredientManager#getIngredientHelper} へ渡して
 * {@code IllegalArgumentException: Unknown ingredient class} が出る。EMI は JEI の画面の手(container handler)を
 * EMI の JEI 互換の層から呼ぶので、カーソルを載せるたびに EMI の「Error rendering tooltip」になる。
 * 逆の順(JEI の変換が先)だと、EMI の統合の側が壊れる({@code rs_emi_hover_fix} が直す)。
 *
 * <p>形: JEI の統合の中の {@code convertToIngredient} の呼び出しを包み、答えが EMI の品のときだけ、資源の鍵から
 * JEI の材料(品は {@code ItemStack}、液体は NeoForge の {@code FluidStack})を作り直す。作れない種類は「答え無し」に
 * する。ほかの答え(JEI の変換の答え、ほかの統合の答え)は何もせずに通す(上流が直れば素通り)。
 *
 * <p>⚠ 版の限り: 当て先は refinedstorage-jei-integration 1.0.0(NeoForge)を読んで決めた。範囲は 1.0 の系列にする。
 *
 * <p>クライアントだけの機能(JEI の画面の手)。
 */
public final class RsJeiHoverFix implements Feature {
    public static final String ID = "rs_jei_hover_fix";

    @Override
    public String id() {
        return ID;
    }

    /** JEI の統合は読んだ版から 1.0 の系列の終わりまで。EMI の品の型を見分けるので EMI も要る。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(
                Requirement.of("refinedstorage_jei_integration", "[1.0.0,1.1)"),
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
