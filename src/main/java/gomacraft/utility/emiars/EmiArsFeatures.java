package gomacraft.utility.emiars;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;

/**
 * EMI と Ars Nouveau の保管の書見台の機能(#97)。AE2 の側({@code emiae.EmiAeFeatures})・Refined Storage の側
 * ({@code emirs.EmiRsFeatures})と同じ形で、AE2 と Refined Storage のクラスには依らない(どちらも無いパックでも動く)。
 *
 * <p>⚠ ほかの側と同じく、書見台の中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに開いている書見台の写しから
 * 読むだけにする。
 */
public final class EmiArsFeatures {
    /** EMI の一覧に、Ars Nouveau の保管の書見台が見せている在庫数を出す(書見台を開いている間だけ)。 */
    public static final String STOCK = "emi_ars_stock";
    /** 書見台を開いたまま、EMI の一覧の品を Alt + クリックで書見台から取り出す。 */
    public static final String QUICK_TAKE = "emi_ars_quick_take";
    /**
     * {@link #QUICK_TAKE} の続き(#108): 書見台に無い品の Alt + クリックで、書見台の作業台の格子へ作業台のレシピの材料を
     * 並べる(設定で作るところまで)。AE2・Integrated Terminals・Refined Storage の側と同じ動き。#97 の「格子への運びは
     * Ars Nouveau 自身の EMI の『+』に任せ、重ねない」は、端末ごとに操作を覚え分けなくてよいように変えた(持ち主の決定。
     * EMI の「+」はそのまま使える)。
     */
    public static final String GRID_CRAFT = "emi_ars_grid_craft";
    /** 書見台の作業台の出力の欄を Shift + クリックで作ったとき、そのレシピを EMI のクラフト履歴に足す。 */
    public static final String CRAFT_HISTORY = "emi_ars_craft_history";
    /** 書見台の検索欄の名前の検索に、英語名を足す(EMI に依らない)。 */
    public static final String ENGLISH_SEARCH = "ars_english_search";

    /** Ars Nouveau の版。5.13.5 から 5.14 の系列まで(既存の Ars の機能と同じ範囲。画面の側の field と通信を使うので、系列が変われば切る。
     * 5.14.0 は、書見台の画面・メニューと使う通信のクラスが 5.13.5 と同じ中身)。 */
    static final List<Requirement> ARS = List.of(Requirement.of("ars_nouveau", "[5.13.5,5.15)"));
    /** 上に加えて EMI の 1.1 の系列。 */
    static final List<Requirement> ARS_AND_EMI =
            List.of(Requirement.of("ars_nouveau", "[5.13.5,5.15)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiArsFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, ARS_AND_EMI, context -> gomacraft.utility.emiars.client.ArsStockBadges.init()),
                feature(QUICK_TAKE, ARS_AND_EMI,
                        context -> gomacraft.utility.emiars.client.ArsQuickTake.init(context.modBus())),
                feature(GRID_CRAFT, ARS_AND_EMI, context -> gomacraft.utility.emiars.client.ArsGridCraft.init()),
                feature(CRAFT_HISTORY, ARS_AND_EMI, context -> gomacraft.utility.emiars.client.ArsCraftHistory.init()),
                // 検索は EMI に依らない(書見台の検索欄)
                feature(ENGLISH_SEARCH, ARS,
                        context -> {
                            gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH);
                            gomacraft.utility.Features.registry().onActiveChange(ENGLISH_SEARCH,
                                    active -> gomacraft.utility.emiars.client.ArsEnglishSearch.clear());
                        }));
    }

    /** どれも画面の機能(専用サーバでは off)。 */
    private static Feature feature(String id, List<Requirement> requirements, Consumer<FeatureContext> init) {
        return new Feature() {
            @Override
            public void init(FeatureContext context) {
                init.accept(context);
            }

            @Override
            public String id() {
                return id;
            }

            @Override
            public List<Requirement> requirements() {
                return requirements;
            }

            @Override
            public boolean clientOnly() {
                return true;
            }
        };
    }
}
