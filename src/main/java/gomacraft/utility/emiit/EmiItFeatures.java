package gomacraft.utility.emiit;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;

/**
 * EMI と Integrated Terminals の機能(#94)。AE2 の側({@code emiae.EmiAeFeatures})・Refined Storage の側
 * ({@code emirs.EmiRsFeatures})と同じ形で、AE2 と Refined Storage のクラスには依らない(どちらも無いパックでも動く)。
 *
 * <p>⚠ ほかの側と同じく、端末の中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに開いている端末の写しから
 * 読むだけにする。
 */
public final class EmiItFeatures {
    /** EMI の一覧に、Integrated Terminals の端末が見せているネットワークの在庫数と「クラフト可」の印を出す(端末を開いている間だけ)。 */
    public static final String STOCK = "emi_it_stock";

    /**
     * EMI の一覧の品を、Integrated Terminals の端末を開いたまま 1 回の操作で手持ちへ(在れば取り出し、無ければクラフトの画面を
     * 開く)。操作のキーは AE2・Refined Storage の側と共有し、開いている端末で分ける。
     */
    public static final String QUICK_CRAFT = "emi_it_quick_craft";

    /**
     * {@link #QUICK_CRAFT} の続き(#106): 在庫もクラフトの候補も無い品の Alt + クリックで、作業台つきのタブの格子へ
     * 作業台のレシピの材料を並べる(設定で作るところまで)。AE2 の側の {@code emi_ae_grid_craft} と同じ動き。EMI の欄
     * (クラフト履歴・お気に入りなど)のレシピの項目は、先にその項目のレシピで試す(AE2 の側の {@code emi_ae_sidebar_craft}
     * に当たる分も、ここで持つ)。
     */
    public static final String GRID_CRAFT = "emi_it_grid_craft";

    /** Integrated Terminals の作業台つきのタブの出力の欄を Shift + クリックしたときに、そのレシピを EMI のクラフト履歴に足す。 */
    public static final String CRAFT_HISTORY = "emi_it_craft_history";

    /** Integrated Terminals の端末の検索で、品の英語名でも引けるようにする(表示の言語が英語でないとき)。 */
    public static final String ENGLISH_SEARCH = "it_english_search";

    /** 当てる先の版。Integrated Terminals は 1.11 の系列(内部のクラスを読むので、系列が変われば切る)、EMI は 1.1 の系列。 */
    static final List<Requirement> IT = List.of(Requirement.of("integratedterminals", "[1.11,1.12)"));
    static final List<Requirement> IT_AND_EMI =
            List.of(Requirement.of("integratedterminals", "[1.11,1.12)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiItFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, IT_AND_EMI, true, bus -> gomacraft.utility.emiit.client.ItStockBadges.init()),
                feature(QUICK_CRAFT, IT_AND_EMI, true, bus -> gomacraft.utility.emiit.client.ItQuickCraft.init(bus)),
                feature(GRID_CRAFT, IT_AND_EMI, true, bus -> gomacraft.utility.emiit.client.ItGridCraft.init()),
                feature(CRAFT_HISTORY, IT_AND_EMI, true, bus -> gomacraft.utility.emiit.client.ItCraftHistory.init()),
                // 検索は EMI に依らない(Integrated Terminals の端末の検索欄)
                withContext(ENGLISH_SEARCH, IT, true, context -> {
                    gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH);
                    gomacraft.utility.emiit.client.ItEnglishSearch.init();
                }));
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
