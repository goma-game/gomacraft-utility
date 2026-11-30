package gomacraft.utility.emiae;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;

/**
 * 段 2(EMI と AE2)の機能。
 *
 * <p>⚠ {@link #CRAFTABLES} のほかは、AE2 のネットワークの中身を EMI の「手持ち」({@code EmiPlayerInventory})へ
 * 流さない。そのまま流すと EMI がネットワークの中身の変わるたびに「作れるレシピ」を作り直し、端末が重くなる
 * (EMI Link を外した理由と同じ重さ)。在庫の数は、この Mod が持つ索引から描画のときに読むだけにする。
 * {@link #CRAFTABLES} だけは流すが、作り直しを間引き(写しを読むのは間隔を置いて、数は頭打ちにして比べる)、重い部分を
 * 別の糸で回す(#72。中身は {@code client/NetworkCraftables})。
 */
public final class EmiAeFeatures {
    /** EMI の一覧に、AE のネットワークの在庫数と「クラフト可」の印を出す(閉じている間は {@link #STOCK_QUERY} で問う)。 */
    public static final String STOCK = "emi_ae_stock";
    /** AE2 のクラフト計画の画面(CraftConfirmScreen)でも EMI の一覧を出す。 */
    public static final String CRAFT_CONFIRM = "emi_ae_craft_confirm";
    /** EMI の一覧の品を、1 回の操作で手持ちへ(在れば取り出し、無ければ AE2 の自動クラフトを始める)。 */
    public static final String QUICK_CRAFT = "emi_ae_quick_craft";
    /**
     * {@link #QUICK_CRAFT} の続き: パターンは無いが、ネットワークの材料で作業台のレシピから作れる品を、クラフト端末の枠に
     * 並べる(設定で、作って持ち物へ入れるところまで —— 持ち主の決定)。AE2 の連携の部品(レシピ移し)を使うので、別に切れるようにする。
     */
    public static final String GRID_CRAFT = "emi_ae_grid_craft";
    /**
     * AE2 のクラフトターミナルの出力の欄をクリックしたときに、そのレシピを EMI のクラフト履歴に足す(EMI がバニラの
     * 作業台で足すのと同じレシピの引き方。足すのはクリックの時点で、手持ちへ取れないと分かるクリックでは足さない)。
     */
    public static final String CRAFT_HISTORY = "emi_ae_craft_history";
    /**
     * AE2 のクラフト端末を開いている間、EMI の「作れるもの」の判定に、ネットワークの在庫を数える(#72)。端末を開いていない
     * ときも、今つながるワイヤレスの端末(AE2・Refined Storage)を持っていれば、その網の在庫を数える(#93。設定
     * {@link CraftablesSettings#WIRELESS}。網の一覧は {@link #STOCK_QUERY} と Refined Storage の側の同じ通信の機能が運ぶ)。
     * 自動クラフトできる品は材料として数えない(在庫が 1 以上の品だけ)。
     */
    public static final String CRAFTABLES = "emi_ae_craftables";
    /**
     * {@link #GRID_CRAFT} の続き: クラフト履歴・作れるもの・お気に入りのレシピの欄で Alt + クリックしたとき(動きは一覧と
     * 同じ)、格子に並べるところで、その項目のレシピを先に使う(#72)。
     */
    public static final String SIDEBAR_CRAFT = "emi_ae_sidebar_craft";

    /**
     * 端末を閉じているときの在庫数の問い合わせ(サーバが答え、画面が問う)。サーバは AE2 だけが要る。
     * ⚠ 答えるのは、その人のワイヤレスの端末が今つながるネットワークだけ(範囲の外では答えない)。
     */
    public static final String STOCK_QUERY = "ae_stock_query";

    /** 当てる先の版。AE2 は 19.2 の系列、EMI は 1.1 の系列(内部の描画のクラスに当てるので、系列が変われば切る)。 */
    static final List<Requirement> AE2 = List.of(Requirement.of("ae2", "[19.2,19.3)"));
    static final List<Requirement> AE2_AND_EMI =
            List.of(Requirement.of("ae2", "[19.2,19.3)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiAeFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照 QuickCraft::init にしない)。メソッド参照は一覧を作る時点で
        // クラスを引くので、専用サーバでも画面のクラス(KeyMapping など)を読み込んでしまう
        return List.of(
                feature(STOCK, AE2_AND_EMI, true, bus -> gomacraft.utility.emiae.client.StockBadges.init()),
                feature(CRAFT_CONFIRM, AE2_AND_EMI, true, bus -> { }),
                feature(QUICK_CRAFT, AE2_AND_EMI, true, bus -> gomacraft.utility.emiae.client.QuickCraft.init(bus)),
                feature(GRID_CRAFT, AE2_AND_EMI, true, bus -> gomacraft.utility.emiae.client.GridCraft.init(bus)),
                feature(CRAFT_HISTORY, AE2_AND_EMI, true, bus -> gomacraft.utility.emiae.client.CraftHistory.init()),
                feature(CRAFTABLES, AE2_AND_EMI, true, bus -> gomacraft.utility.emiae.client.NetworkCraftables.init()),
                feature(SIDEBAR_CRAFT, AE2_AND_EMI, true, bus -> { }),
                // サーバと画面の両方: 通信の口(サーバは答え、画面は問う。どちらも optional)
                feature(STOCK_QUERY, AE2, false, bus -> gomacraft.utility.emiae.net.ServerStock.init(bus)));
    }

    /**
     * @param clientOnly 画面にだけ効くか(専用サーバでは切る)
     * @param init       有効なときに、Mod の組み立ての中で 1 回呼ぶもの
     */
    private static Feature feature(String id, List<Requirement> requirements, boolean clientOnly,
            Consumer<IEventBus> init) {
        return new Feature() {
            @Override
            public void init(FeatureContext context) {
                init.accept(context.modBus());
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
