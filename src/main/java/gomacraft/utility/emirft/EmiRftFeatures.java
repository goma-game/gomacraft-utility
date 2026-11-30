package gomacraft.utility.emirft;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;

/**
 * EMI と RFTools Storage のストレージ スキャナー(#132)の機能。ほかの端末の側({@code emiocc.EmiOccFeatures} など)と同じ形で、
 * AE2・Refined Storage などのクラスには依らない。
 *
 * <p>⚠ ほかの側と同じく、スキャナーの中身を EMI の「手持ち」へ流さない。スキャナーの画面は、選んだ倉庫の中身か、
 * 「全部」を選んだときの経路に入れた倉庫の合計しか持たない(全体の写しが画面の側に無い)ので、在庫の数はサーバへ問い合わせる
 * ({@link #STOCK_QUERY})。
 *
 * <p>⚠ 格子へ並べるのは、RFTools 自身の「格子を埋める」通信(JEI の転送の口が送るもの)を送るだけで、EMI の recipe handler は
 * 登録しない(元から有る転送に重ねない)。
 */
public final class EmiRftFeatures {
    /**
     * EMI の一覧に、スキャナーの在庫数と「クラフト可」の印を出す(画面を開いている間はそのスキャナー、閉じている間は持って
     * いるタブレットのスキャナー)。
     */
    public static final String STOCK = "emi_rft_stock";
    /** 在庫数の問い合わせの口(サーバと画面の両方。サーバは数え、画面は問う)。 */
    public static final String STOCK_QUERY = "emi_rft_stock_query";
    /** スキャナーの画面を開いたまま、EMI の一覧の品を Alt + クリックで取り出す(在庫に無くて作れるなら作らせる)。 */
    public static final String QUICK_TAKE = "emi_rft_quick_take";
    /** {@link #QUICK_TAKE} の続き: 在庫にも作れる品にも無い品の Alt + クリックで、スキャナーの作業台の格子へレシピを並べる。 */
    public static final String GRID_CRAFT = "emi_rft_grid_craft";
    /** スキャナーの作業台の「作る」ボタンで作ったとき、そのレシピを EMI のクラフト履歴に足す。 */
    public static final String CRAFT_HISTORY = "emi_rft_craft_history";
    /** スキャナーの検索欄の名前の検索に、英語名を足す(EMI に依らない)。 */
    public static final String ENGLISH_SEARCH = "rft_english_search";

    /**
     * RFTools Storage の版は jar の版({@code 1.21-6.0.5} の形)で、Maven の形でないので範囲を書かない(mcjtylib の側と同じ。
     * 画面・通信の形が変われば、mixin の当て損ねと、呼び出しの失敗 —— guard が FAILED にする —— で止まる)。
     */
    static final Requirement RFTOOLS = Requirement.of("rftoolsstorage");
    static final List<Requirement> RFT = List.of(RFTOOLS);
    /** 上に加えて EMI の 1.1 の系列。 */
    static final List<Requirement> RFT_AND_EMI = List.of(RFTOOLS, Requirement.of("emi", "[1.1,1.2)"));

    private EmiRftFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, RFT_AND_EMI, true, context -> gomacraft.utility.emirft.client.RftStockBadges.init()),
                // サーバと画面の両方: 通信の口(サーバは答え、画面は問う。どちらも optional)
                feature(STOCK_QUERY, RFT, false,
                        context -> gomacraft.utility.emirft.net.RftServerStock.init(context.modBus())),
                feature(QUICK_TAKE, RFT_AND_EMI, true,
                        context -> gomacraft.utility.emirft.client.RftQuickTake.init(context.modBus())),
                feature(GRID_CRAFT, RFT_AND_EMI, true, context -> gomacraft.utility.emirft.client.RftGridCraft.init()),
                feature(CRAFT_HISTORY, RFT_AND_EMI, true,
                        context -> gomacraft.utility.emirft.client.RftCraftHistory.init()),
                // 検索は EMI に依らない(スキャナーの検索欄)
                feature(ENGLISH_SEARCH, RFT, true,
                        context -> {
                            gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH);
                            gomacraft.utility.Features.registry().onActiveChange(ENGLISH_SEARCH,
                                    active -> gomacraft.utility.emirft.client.RftEnglishSearch.clear());
                        }));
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
