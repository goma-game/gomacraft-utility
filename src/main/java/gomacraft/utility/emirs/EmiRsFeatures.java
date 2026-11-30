package gomacraft.utility.emirs;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;

/**
 * EMI と Refined Storage の機能(#89)。AE2 の側({@code emiae.EmiAeFeatures})と同じ形で、AE2 のクラスには依らない
 * (AE2 の無いパックでも動く)。
 *
 * <p>⚠ AE2 の側と同じく、Refined Storage のネットワークの中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに
 * 格子の端末の写し(またはサーバへ問い合わせた答え)から読むだけにする。
 */
public final class EmiRsFeatures {
    /** EMI の一覧に、Refined Storage のネットワークの在庫数と「クラフト可」の印を出す(閉じている間は {@link #STOCK_QUERY} で問う)。 */
    public static final String STOCK = "emi_rs_stock";

    /**
     * 格子の端末を閉じているときの在庫数の問い合わせ(サーバが答え、画面が問う)。サーバは Refined Storage だけが要る。
     * ⚠ 答えるのは、その人のワイヤレスの格子が今つながるネットワークだけ(つながるかは Refined Storage 自身の判定)。
     */
    public static final String STOCK_QUERY = "rs_stock_query";

    /**
     * EMI の一覧の品を、Refined Storage の格子を開いたまま 1 回の操作で手持ちへ(在れば取り出し、無ければ自動クラフトを頼む)。
     * 操作のキーは AE2 の側({@code emi_ae_quick_craft})と共有し、開いている端末で分ける。
     */
    public static final String QUICK_CRAFT = "emi_rs_quick_craft";

    /**
     * {@link #QUICK_CRAFT} の続き(#108): 在庫も自動クラフトも無い品の Alt + クリックで、作業台の格子(Crafting Grid)へ
     * 作業台のレシピの材料を並べる(設定で作るところまで)。AE2・Integrated Terminals の側と同じ動き。
     */
    public static final String GRID_CRAFT = "emi_rs_grid_craft";

    /** Refined Storage の作業台の格子の出力の欄をクリックしたときに、そのレシピを EMI のクラフト履歴に足す。 */
    public static final String CRAFT_HISTORY = "emi_rs_craft_history";

    /** Refined Storage の格子の端末の検索で、品の英語名でも引けるようにする(表示の言語が英語でないとき)。 */
    public static final String ENGLISH_SEARCH = "rs_english_search";

    /** 当てる先の版。Refined Storage は 2.0 の系列(内部のクラスを読むので、系列が変われば切る)、EMI は 1.1 の系列。 */
    static final List<Requirement> RS = List.of(Requirement.of("refinedstorage", "[2.0,2.1)"));
    static final List<Requirement> RS_AND_EMI =
            List.of(Requirement.of("refinedstorage", "[2.0,2.1)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiRsFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, RS_AND_EMI, true, bus -> gomacraft.utility.emirs.client.RsStockBadges.init()),
                // サーバと画面の両方: 通信の口(サーバは答え、画面は問う。どちらも optional)
                feature(STOCK_QUERY, RS, false, bus -> gomacraft.utility.emirs.net.RsServerStock.init(bus)),
                feature(QUICK_CRAFT, RS_AND_EMI, true, bus -> gomacraft.utility.emirs.client.RsQuickCraft.init(bus)),
                feature(GRID_CRAFT, RS_AND_EMI, true, bus -> gomacraft.utility.emirs.client.RsGridCraft.init()),
                feature(CRAFT_HISTORY, RS_AND_EMI, true, bus -> gomacraft.utility.emirs.client.RsCraftHistory.init()),
                // 検索は EMI に依らない(Refined Storage の格子の検索欄)
                withContext(ENGLISH_SEARCH, RS, true, context ->
                        gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH)));
    }

    private static Feature feature(String id, List<Requirement> requirements, boolean clientOnly,
            Consumer<IEventBus> init) {
        return withContext(id, requirements, clientOnly, context -> init.accept(context.modBus()));
    }

    private static Feature withContext(String id, List<Requirement> requirements, boolean clientOnly,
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
