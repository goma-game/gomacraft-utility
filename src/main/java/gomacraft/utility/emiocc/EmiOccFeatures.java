package gomacraft.utility.emiocc;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;

/**
 * EMI と Occultism の倉庫の端末(ストレージ アクチュエーター・次元の倉庫の端末・携帯の端末)の機能(#124)。Ars Nouveau の
 * 側({@code emiars.EmiArsFeatures})と同じ形で、AE2・Refined Storage のクラスには依らない。
 *
 * <p>⚠ ほかの側と同じく、端末の中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに開いている端末の写しから読むだけ。
 * ⚠ Occultism は自身の EMI の recipe handler(格子へ並べる・足りない品の注文)を持つ。ここでは EMI の handler を
 * もう 1 つ登録しない(Alt + クリックの格子は、Occultism 自身の格子を埋める通信を送るだけ)。
 */
public final class EmiOccFeatures {
    /** EMI の一覧に、開いている Occultism の端末の在庫数を出す(端末を開いている間だけ)。 */
    public static final String STOCK = "emi_occ_stock";
    /**
     * 端末を閉じているときの在庫数の問い合わせ(サーバが答え、画面が問う)と、「作れるもの」の網の一覧(#93 の形)。サーバは
     * Occultism だけが要る。⚠ 答えるのは、その人が持ち物か Curios の欄に持つストレージリモートが開いたら見せる倉庫だけ。
     */
    public static final String STOCK_QUERY = "occ_stock_query";
    /** 端末を開いたまま、EMI の一覧の品を Alt + クリックで端末から取り出す。 */
    public static final String QUICK_TAKE = "emi_occ_quick_take";
    /**
     * {@link #QUICK_TAKE} の続き: 端末に無い品の Alt + クリックで、端末の作業台の格子へ作業台のレシピの材料を並べる(設定で
     * 作るところまで)。AE2・Refined Storage・Integrated Terminals・Ars Nouveau の側と同じ動き(端末によって同じ操作の
     * 結果が変わらないように)。
     */
    public static final String GRID_CRAFT = "emi_occ_grid_craft";
    /** 端末の作業台の出力の欄を Shift + クリックで作ったとき、そのレシピを EMI のクラフト履歴に足す。 */
    public static final String CRAFT_HISTORY = "emi_occ_craft_history";
    /** 端末の検索欄の名前の検索に、英語名を足す(EMI に依らない)。 */
    public static final String ENGLISH_SEARCH = "occ_english_search";

    /**
     * Occultism の版。1.227.0 から 2 の前まで。Occultism は版ごとに真ん中の数を上げる(1.x の中で数が進む)ので、
     * 真ん中の数で切ると版を上げるたびに全部の機能が止まる。画面・通信の形が変わったら、mixin の当て損ねと、呼び出しの
     * 失敗(guard が FAILED にする)で止まる。
     */
    static final Requirement OCCULTISM = Requirement.of("occultism", "[1.227.0,2)");
    static final List<Requirement> OCC = List.of(OCCULTISM);
    /** 上に加えて EMI の 1.1 の系列(OCC は EMI に依らない機能・サーバでも動く機能)。 */
    static final List<Requirement> OCC_AND_EMI = List.of(OCCULTISM, Requirement.of("emi", "[1.1,1.2)"));

    private EmiOccFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, OCC_AND_EMI, context -> gomacraft.utility.emiocc.client.OccStockBadges.init()),
                // サーバと画面の両方: 通信の口(サーバは答え、画面は問う。どちらも optional)
                feature(STOCK_QUERY, OCC, false,
                        context -> gomacraft.utility.emiocc.net.OccServerStock.init(context.modBus())),
                feature(QUICK_TAKE, OCC_AND_EMI,
                        context -> gomacraft.utility.emiocc.client.OccQuickTake.init(context.modBus())),
                feature(GRID_CRAFT, OCC_AND_EMI, context -> gomacraft.utility.emiocc.client.OccGridCraft.init()),
                feature(CRAFT_HISTORY, OCC_AND_EMI, context -> gomacraft.utility.emiocc.client.OccCraftHistory.init()),
                // 検索は EMI に依らない(端末の検索欄)
                feature(ENGLISH_SEARCH, OCC,
                        context -> {
                            gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH);
                            gomacraft.utility.Features.registry().onActiveChange(ENGLISH_SEARCH,
                                    active -> gomacraft.utility.emiocc.client.OccEnglishSearch.clear());
                        }));
    }

    /** 画面の機能(専用サーバでは off)。 */
    private static Feature feature(String id, List<Requirement> requirements, Consumer<FeatureContext> init) {
        return feature(id, requirements, true, init);
    }

    private static Feature feature(String id, List<Requirement> requirements, boolean clientOnly,
            Consumer<FeatureContext> init) {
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
                return clientOnly;
            }
        };
    }
}
