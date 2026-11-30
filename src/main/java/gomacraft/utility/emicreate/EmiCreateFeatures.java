package gomacraft.utility.emicreate;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;

/**
 * EMI と Create の Stock Keeper(在庫の要求の画面 {@code StockKeeperRequestScreen})の機能(#125)。AE2 の側
 * ({@code emiae.EmiAeFeatures})・Mekanism の QIO の側({@code emiqio.EmiQioFeatures})と同じ形で、ほかの仕組みのクラスには
 * 依らない(どれも無いパックでも動く)。
 *
 * <p>Create の端末は「注文して、荷物で配達される」作りで、ほかの端末と違って手元へ即時に取り出す口が無い。だから EMI の
 * 一覧からの操作は「その品を注文の欄へ足す」だけにし、送るのは Create の画面の送信のボタン(か Shift + Enter)をプレイヤーが
 * 押したときだけにする({@link #ORDER})。
 *
 * <p>足さないもの(Create 6.0.10 と EMI 1.1.24 の jar で確かめた。理由は #125):
 * <ul>
 *   <li>EMI のレシピの「+」で注文へ材料を並べる転送: Create の JEI の転送({@code StockKeeperTransferHandler}。JEI の
 *       universal の転送として登録)は、JEI が積まれていれば EMI の JEI の橋(EMI の {@code EmiRecipeFiller} の
 *       {@code extraHandlers} → JEI の転送の表 → universal)で EMI の「+」に届く。重ねない(持ち主の決定)。</li>
 *   <li>クラフトの履歴: EMI の「+」で並べたときに、EMI 自身がそのレシピを履歴に足す({@code EmiRecipeFiller#performFill})。</li>
 *   <li>「クラフト可」の印: Create の画面の作れる数({@code updateCraftableAmounts})は、注文に入れたレシピだけの答えで、
 *       一覧の全部の品に付ける答えが無い。</li>
 * </ul>
 */
public final class EmiCreateFeatures {
    /** EMI の一覧に、開いている Stock Keeper の画面が見せている在庫数を出す(画面を開いている間だけ)。 */
    public static final String STOCK = "emi_create_stock";
    /** Stock Keeper の画面を開いたまま、EMI の一覧の品を Alt + クリックで注文の欄へ足す(送らない)。 */
    public static final String ORDER = "emi_create_order";
    /** Stock Keeper の画面の検索欄の名前の検索に、英語名を足す(EMI に依らない)。 */
    public static final String ENGLISH_SEARCH = "create_english_search";

    /** Create の版。6.0 の系列(画面の側の field を読むので、系列が変われば切る)。 */
    static final List<Requirement> CREATE = List.of(Requirement.of("create", "[6.0,6.1)"));
    /** 上に加えて EMI の 1.1 の系列。 */
    static final List<Requirement> CREATE_AND_EMI =
            List.of(Requirement.of("create", "[6.0,6.1)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiCreateFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(
                feature(STOCK, CREATE_AND_EMI, context -> gomacraft.utility.emicreate.client.CreateStockBadges.init()),
                feature(ORDER, CREATE_AND_EMI,
                        context -> gomacraft.utility.emicreate.client.CreateQuickOrder.init(context.modBus())),
                // 検索は EMI に依らない(Stock Keeper の検索欄)
                feature(ENGLISH_SEARCH, CREATE,
                        context -> {
                            gomacraft.utility.search.client.EnglishNames.install(context, ENGLISH_SEARCH);
                            gomacraft.utility.Features.registry().onActiveChange(ENGLISH_SEARCH,
                                    active -> gomacraft.utility.emicreate.client.CreateEnglishSearch.clear());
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
