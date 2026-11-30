package gomacraft.utility.emiqio;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;

/**
 * EMI と Mekanism の QIO(QIO ダッシュボード・携帯の QIO)の機能(#121)。AE2 の側({@code emiae.EmiAeFeatures})・Ars Nouveau の
 * 側({@code emiars.EmiArsFeatures})と同じ形で、ほかの仕組みのクラスには依らない(どれも無いパックでも動く)。
 *
 * <p>⚠ ほかの側と同じく、QIO の中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに開いている QIO の画面の写しから
 * 読むだけにする。QIO には自動クラフトが無いので、「クラフト可」の印と、数を決めて作る操作は無い。
 *
 * <p>QIO に無い品の Alt + クリックで、作業台の窓へ作業台のレシピの材料を並べる({@link #GRID_CRAFT})。並べる中身は
 * Mekanism 自身の EMI の転送(レシピの「+」の {@code EmiQIOCraftingTransferHandler})に任せ、この Mod は呼ぶだけにする
 * (RS・IT・Ars の端末と、操作の覚え方を揃える —— #121 の持ち主の決定)。
 */
public final class EmiQioFeatures {
    /** EMI の一覧に、開いている QIO の画面が見せている在庫数を出す(画面を開いている間だけ)。 */
    public static final String STOCK = "emi_qio_stock";
    /** QIO の画面を開いたまま、EMI の一覧の品を Alt + クリックで QIO から取り出す。 */
    public static final String QUICK_TAKE = "emi_qio_quick_take";
    /** QIO の画面の作業台の窓の出力の欄から取ったとき、そのレシピを EMI のクラフト履歴に足す。 */
    public static final String CRAFT_HISTORY = "emi_qio_craft_history";
    /**
     * QIO の画面を閉じているときの在庫数の問い合わせ(サーバが答え、画面が問う)と、「作れるもの」の網の一覧(#93 の形)。
     * サーバは Mekanism だけが要る。⚠ 答えるのは、その人が持ち物か Curios の欄に持つ携帯の QIO が開いたら見せる周波数だけ。
     */
    public static final String STOCK_QUERY = "qio_stock_query";
    /**
     * {@link #QUICK_TAKE} の続き: QIO に無い品の Alt + クリックで、選んでいる作業台の窓へ作業台のレシピの材料を並べる(設定で
     * 作るところまで)。RS・IT・Ars の側({@code emi_*_grid_craft})と同じ動き。
     */
    public static final String GRID_CRAFT = "emi_qio_grid_craft";
    /** QIO の画面の検索で、品の英語名でも引けるようにする(表示の言語が英語でないとき。EMI に依らない)。 */
    public static final String ENGLISH_SEARCH = "qio_english_search";

    /**
     * Mekanism の版(mod の版。jar の名前の {@code 1.21.1-} は付かない)は 10.7 の系列(QIO の画面の側の field と Mekanism 自身の
     * 通信を使うので、系列が変われば切る)と、EMI の 1.1 の系列。
     */
    static final List<Requirement> QIO_AND_EMI =
            List.of(Requirement.of("mekanism", "[10.7,10.8)"), Requirement.of("emi", "[1.1,1.2)"));
    /** 上の Mekanism だけ(EMI に依らない機能・サーバでも動く機能)。 */
    static final List<Requirement> QIO = List.of(Requirement.of("mekanism", "[10.7,10.8)"));

    private EmiQioFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, QIO_AND_EMI, context -> gomacraft.utility.emiqio.client.QioStockBadges.init()),
                // サーバと画面の両方: 通信の口(サーバは答え、画面は問う。どちらも optional)
                feature(STOCK_QUERY, QIO, false,
                        context -> gomacraft.utility.emiqio.net.QioServerStock.init(context.modBus())),
                feature(QUICK_TAKE, QIO_AND_EMI,
                        context -> gomacraft.utility.emiqio.client.QioQuickTake.init(context.modBus())),
                feature(GRID_CRAFT, QIO_AND_EMI, context -> gomacraft.utility.emiqio.client.QioGridCraft.init()),
                feature(CRAFT_HISTORY, QIO_AND_EMI, context -> gomacraft.utility.emiqio.client.QioCraftHistory.init()),
                // 検索は EMI に依らない(QIO の画面の検索欄)
                feature(ENGLISH_SEARCH, QIO, context -> {
                    gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH);
                    gomacraft.utility.emiqio.client.QioEnglishSearch.init();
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
