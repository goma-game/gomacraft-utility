package gomacraft.utility.search;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import gomacraft.utility.settings.Settings;
import java.util.List;

/**
 * 段 1(検索まわり)の機能の一覧。どれもクライアントだけで動く。
 *
 * <p>このクラスはサーバでも読まれうるので、クライアントのクラスを名前で持たない。中身は
 * {@code gomacraft.utility.search.client} に置き、{@link Feature#init} の中から呼ぶ(呼ばれるのはクライアントだけ)。
 */
public final class SearchFeatures {
    /** AE2 の端末(パターン端末を含む)の名前の検索で、英語名でも当たるようにする。 */
    public static final String AE2_ENGLISH_SEARCH = "ae2_english_search";
    /**
     * ExtendedAE の拡張パターンアクセスターミナルの検索で、英語名と {@code @<Mod>} でも当たるようにする。この画面は AE2 の
     * 端末と別の作りで(親は {@code AEBaseScreen})、ExtendedAE が無ければ当て先のクラスが無いので、AE2 の機能と分ける
     * (AE2 の機能に入れると、ExtendedAE の無い組で AE2 の機能ごと FAILED になる)。
     */
    public static final String EXTENDEDAE_SEARCH = "extendedae_search";
    /**
     * ExtendedAE の拡張パターンアクセスターミナルでも、AE2 の端末の検索語の履歴と F キーを使えるようにする(中身は検索欄の
     * accessor だけ。履歴と F キーの機能が、この機能が有効なときに引く)。英語名の検索と分けるのは、英語名の mixin が
     * 当て損ねて FAILED になっても、履歴と F キーを残すため。
     */
    public static final String EXTENDEDAE_TERMINAL = "extendedae_terminal";
    /**
     * AE2 のパターンアクセスターミナルの検索で、{@code @<Mod>} を Mod の照合として効かせる(AE2 のこの画面の検索は、
     * パターンの出力の名前の文を含むかだけを見る。AE2 の端末の {@code @} と同じ照合にする)。英語名の検索の機能と分けるのは、
     * こちらが当て損ねても、AE2 の端末の英語名の検索を止めないため。
     */
    public static final String AE2_PATTERN_MOD_SEARCH = "ae2_pattern_mod_search";
    /**
     * マウスの下のアイテムの名前を、キー(既定は F)で検索欄へ送る(ターミナルのアイテムの欄のアイテムは EMI の検索欄へ)。EMI の検索語を
     * AE2 の検索欄へ写す形(EMI の検索欄の上で F。専用のキーは既定で割り当てなし)も持つ。
     */
    public static final String AE2_SEARCH_KEY = "ae2_search_key";
    /** AE2 の端末の検索欄のダブルクリックで、EMI の検索との同期をその場だけ反転する。 */
    public static final String AE2_SEARCH_SYNC_TOGGLE = "ae2_search_sync_toggle";
    /** AE2 の端末のツールチップの検索({@code $})のキャッシュを端末をまたいで持ち、先に作る(軽くする)。 */
    public static final String AE2_TOOLTIP_SEARCH_CACHE = "ae2_tooltip_search_cache";
    /**
     * AE2 の端末(パターンアクセスターミナルを含む)の検索語の履歴(検索欄の横にウィンドウを出す。置き方は端末の形で変わる。
     * EMI の検索欄の語も同じ履歴に記す)。
     */
    public static final String AE2_SEARCH_HISTORY = "ae2_search_history";
    /**
     * EMI の検索欄の検索語の履歴(欄の左にウィンドウを出す。帳は AE2 の端末と同じ)。EMI の中の欄
     * ({@code EmiScreenManager.search})と押す・キーの入口に当てるので、EMI の系列で切る。
     */
    public static final String EMI_SEARCH_HISTORY = "emi_search_history";
    /**
     * Refined Storage の格子・Integrated Terminals のストレージターミナル・Ars Nouveau の保管の書見台の検索の機能(#116)。
     * AE2 の端末の 3 つ({@link #AE2_SEARCH_KEY}・{@link #AE2_SEARCH_SYNC_TOGGLE}・{@link #AE2_SEARCH_HISTORY})と同じ
     * 振る舞いを、端末ごとに同じ 3 つの単位で持つ(同期の一時反転だけが端末の中に mixin を当てるので、それが当て損ねても
     * F キーと履歴を残す。どれも AE2 に依らない —— 中身は {@code search.client} の {@code SearchTerminal} の実装)。
     */
    public static final String RS_SEARCH_KEY = "rs_search_key";
    public static final String RS_SEARCH_SYNC_TOGGLE = "rs_search_sync_toggle";
    public static final String RS_SEARCH_HISTORY = "rs_search_history";
    public static final String IT_SEARCH_KEY = "it_search_key";
    public static final String IT_SEARCH_SYNC_TOGGLE = "it_search_sync_toggle";
    public static final String IT_SEARCH_HISTORY = "it_search_history";
    public static final String ARS_SEARCH_KEY = "ars_search_key";
    public static final String ARS_SEARCH_SYNC_TOGGLE = "ars_search_sync_toggle";
    public static final String ARS_SEARCH_HISTORY = "ars_search_history";
    /**
     * Mekanism の QIO の画面(QIO ダッシュボード・携帯の QIO)の検索の機能(#121)。上の 3 つと同じ単位。QIO の画面には
     * 「EMI と同期する」設定が無いので、同期の一時反転は「同期しない」を元の値として、反転した間だけ QIO の検索語を EMI へ写す。
     */
    public static final String QIO_SEARCH_KEY = "qio_search_key";
    public static final String QIO_SEARCH_SYNC_TOGGLE = "qio_search_sync_toggle";
    public static final String QIO_SEARCH_HISTORY = "qio_search_history";
    /**
     * Occultism の倉庫の端末の検索の機能(#124)。上の 3 つの端末と同じ単位で持つ(同期の反転は端末の中に mixin を当てる。
     * 検索欄が画面の部品に無いので、どれも欄を読む accessor をそれぞれの包みに持つ)。
     */
    public static final String OCC_SEARCH_KEY = "occ_search_key";
    public static final String OCC_SEARCH_SYNC_TOGGLE = "occ_search_sync_toggle";
    public static final String OCC_SEARCH_HISTORY = "occ_search_history";
    /** Create の Stock Keeper の画面の検索の機能(#125。上の端末と同じ 3 つの単位)。 */
    public static final String CREATE_SEARCH_KEY = "create_search_key";
    public static final String CREATE_SEARCH_SYNC_TOGGLE = "create_search_sync_toggle";
    public static final String CREATE_SEARCH_HISTORY = "create_search_history";
    /**
     * RFTools Storage のストレージ スキャナーの検索の機能(#132)。上の端末と同じ単位で持つ(欄は mcjtylib の部品なので、
     * 共通の部品へは {@code RftSearchTerminal} の箱を通して渡す。mixin は持たない)。
     */
    public static final String RFT_SEARCH_KEY = "rft_search_key";
    public static final String RFT_SEARCH_SYNC_TOGGLE = "rft_search_sync_toggle";
    public static final String RFT_SEARCH_HISTORY = "rft_search_history";
    /** Nature's Compass の検索で、英語名でも当たるようにする。 */
    public static final String NATURESCOMPASS_SEARCH = "naturescompass_search";
    /** Explorer's Compass の検索で、英語名でも当たるようにする。 */
    public static final String EXPLORERSCOMPASS_SEARCH = "explorerscompass_search";
    /**
     * コンパス(Nature's / Explorer's)の検索語の履歴(AE2 の端末と同じウィンドウ。帳は別)。それぞれのコンパスの検索の機能が
     * 有効なコンパスだけに出す(欄はその機能の accessor で引く)。
     */
    public static final String COMPASS_SEARCH_HISTORY = "compass_search_history";
    /** mcjtylib の画面(RFTools 系・XNet など)の、英語で直に書かれた文言に訳を当てる差し込み口。 */
    public static final String MCJTYLIB_TEXT = "mcjtylib_text";

    /** AE2 の版の範囲。当て先が変わったときは、版ではなく mixin の当て損ね(FAILED)で気付く。 */
    static final String AE2_RANGE = "[19.2,20)";
    /** 端末の Mod と EMI の版の範囲(端末の英語名の検索の機能と同じ。内部のクラスを読むので、系列が変われば切る)。 */
    private static final Requirement RS = Requirement.of("refinedstorage", "[2.0,2.1)");
    private static final Requirement IT = Requirement.of("integratedterminals", "[1.11,1.12)");
    private static final Requirement ARS = Requirement.of("ars_nouveau", "[5.13.5,5.15)");
    private static final Requirement EMI = Requirement.of("emi", "[1.1,1.2)");
    /** Mekanism(mod の版。QIO の画面の欄と一覧の部品を読むので、系列が変われば切る)。 */
    private static final Requirement QIO = Requirement.of("mekanism", "[10.7,10.8)");
    /** Occultism の版の範囲(EMI の側の機能と同じ。理由は {@code emiocc.EmiOccFeatures#OCCULTISM})。 */
    private static final Requirement OCC = Requirement.of("occultism", "[1.227.0,2)");
    private static final Requirement CREATE = Requirement.of("create", "[6.0,6.1)");
    /**
     * JEI。Create の Stock Keeper の画面は検索の同期を JEI とだけ行い(JEI が無ければ何もしない)、EMI の検索欄へは EMI の JEI の
     * 橋を通って届く。無ければ同期の反転は見かけだけになる。中のクラスは読まないので、版の範囲は書かない。
     */
    private static final Requirement JEI = Requirement.of("jei");
    /** RFTools Storage(版は Maven の形でないので範囲を書かない。理由は {@code emirft.EmiRftFeatures#RFTOOLS})。 */
    private static final Requirement RFT = Requirement.of("rftoolsstorage");
    /**
     * Refined Storage の公式の EMI 連携。格子は、EMI などの synchronizer が 1 つも登録されていないと、検索欄に同期の
     * listener を付けない(2.0.9 の {@code AbstractGridScreen#init})ので、無ければ同期の反転は見かけだけになる。
     * 中のクラスは読まないので、版の範囲は書かない。
     */
    private static final Requirement RS_EMI = Requirement.of("refinedstorage_emi_integration");

    private SearchFeatures() {
    }

    /** どれも画面の機能({@link Feature#clientOnly})。専用サーバでは {@code off(client only)} になる。 */
    public static List<Feature> all() {
        return List.of(
                feature(AE2_ENGLISH_SEARCH, List.of(Requirement.of("ae2", AE2_RANGE)),
                        context -> gomacraft.utility.search.client.EnglishNames.install(context, AE2_ENGLISH_SEARCH)),
                feature(AE2_PATTERN_MOD_SEARCH, List.of(Requirement.of("ae2", AE2_RANGE)), context -> {
                }),
                // ExtendedAE の版は Maven の形でないので、範囲を書かない(当て先が変われば FAILED で気付く)
                feature(EXTENDEDAE_SEARCH, List.of(Requirement.of("ae2", AE2_RANGE), Requirement.of("extendedae")),
                        context -> gomacraft.utility.search.client.EnglishNames.install(context, EXTENDEDAE_SEARCH)),
                feature(EXTENDEDAE_TERMINAL, List.of(Requirement.of("ae2", AE2_RANGE), Requirement.of("extendedae")),
                        context -> {
                        }),
                feature(AE2_SEARCH_KEY, List.of(Requirement.of("ae2", AE2_RANGE)),
                        context -> gomacraft.utility.search.client.Ae2SearchKey.init(context)),
                feature(AE2_SEARCH_SYNC_TOGGLE, List.of(Requirement.of("ae2", AE2_RANGE)),
                        context -> gomacraft.utility.search.client.Ae2SearchSyncToggle.init(context)),
                feature(AE2_TOOLTIP_SEARCH_CACHE, List.of(Requirement.of("ae2", AE2_RANGE)),
                        context -> gomacraft.utility.search.client.TooltipSearchCache.init(context)),
                feature(AE2_SEARCH_HISTORY, List.of(Requirement.of("ae2", AE2_RANGE)),
                        context -> gomacraft.utility.search.client.Ae2SearchHistory.init(context)),
                feature(EMI_SEARCH_HISTORY, List.of(Requirement.of("emi", "[1.1,1.2)")),
                        context -> gomacraft.utility.search.client.EmiSearchHistory.init(context)),
                // F キーと同期の反転は EMI との間の操作なので EMI が要る。履歴は端末だけで出せる
                feature(RS_SEARCH_KEY, List.of(RS, EMI),
                        context -> gomacraft.utility.search.client.RsSearchTerminal.initKey(context)),
                feature(RS_SEARCH_SYNC_TOGGLE, List.of(RS, EMI, RS_EMI),
                        context -> gomacraft.utility.search.client.RsSearchTerminal.initSync(context)),
                feature(RS_SEARCH_HISTORY, List.of(RS),
                        context -> gomacraft.utility.search.client.RsSearchTerminal.initHistory(context)),
                feature(IT_SEARCH_KEY, List.of(IT, EMI),
                        context -> gomacraft.utility.search.client.ItSearchTerminal.initKey(context)),
                feature(IT_SEARCH_SYNC_TOGGLE, List.of(IT, EMI),
                        context -> gomacraft.utility.search.client.ItSearchTerminal.initSync(context)),
                feature(IT_SEARCH_HISTORY, List.of(IT),
                        context -> gomacraft.utility.search.client.ItSearchTerminal.initHistory(context)),
                feature(ARS_SEARCH_KEY, List.of(ARS, EMI),
                        context -> gomacraft.utility.search.client.ArsSearchTerminal.initKey(context)),
                feature(ARS_SEARCH_SYNC_TOGGLE, List.of(ARS, EMI),
                        context -> gomacraft.utility.search.client.ArsSearchTerminal.initSync(context)),
                feature(ARS_SEARCH_HISTORY, List.of(ARS),
                        context -> gomacraft.utility.search.client.ArsSearchTerminal.initHistory(context)),
                feature(QIO_SEARCH_KEY, List.of(QIO, EMI),
                        context -> gomacraft.utility.search.client.QioSearchTerminal.initKey(context)),
                feature(QIO_SEARCH_SYNC_TOGGLE, List.of(QIO, EMI),
                        context -> gomacraft.utility.search.client.QioSearchTerminal.initSync(context)),
                feature(QIO_SEARCH_HISTORY, List.of(QIO),
                        context -> gomacraft.utility.search.client.QioSearchTerminal.initHistory(context)),
                feature(OCC_SEARCH_KEY, List.of(OCC, EMI),
                        context -> gomacraft.utility.search.client.OccSearchTerminal.initKey(context)),
                feature(OCC_SEARCH_SYNC_TOGGLE, List.of(OCC, EMI),
                        context -> gomacraft.utility.search.client.OccSearchTerminal.initSync(context)),
                feature(OCC_SEARCH_HISTORY, List.of(OCC),
                        context -> gomacraft.utility.search.client.OccSearchTerminal.initHistory(context)),
                feature(CREATE_SEARCH_KEY, List.of(CREATE, EMI),
                        context -> gomacraft.utility.search.client.CreateSearchTerminal.initKey(context)),
                feature(CREATE_SEARCH_SYNC_TOGGLE, List.of(CREATE, EMI, JEI),
                        context -> gomacraft.utility.search.client.CreateSearchTerminal.initSync(context)),
                feature(CREATE_SEARCH_HISTORY, List.of(CREATE),
                        context -> gomacraft.utility.search.client.CreateSearchTerminal.initHistory(context)),
                feature(RFT_SEARCH_KEY, List.of(RFT, EMI),
                        context -> gomacraft.utility.search.client.RftSearchTerminal.initKey(context)),
                feature(RFT_SEARCH_SYNC_TOGGLE, List.of(RFT, EMI),
                        context -> gomacraft.utility.search.client.RftSearchTerminal.initSync(context)),
                feature(RFT_SEARCH_HISTORY, List.of(RFT),
                        context -> gomacraft.utility.search.client.RftSearchTerminal.initHistory(context)),
                // コンパスと mcjtylib の版は Maven の形でないので、範囲を書かない(当て先が変われば FAILED で気付く)
                feature(NATURESCOMPASS_SEARCH, List.of(Requirement.of("naturescompass")),
                        context -> {
                            gomacraft.utility.search.client.EnglishNames.install(context, NATURESCOMPASS_SEARCH);
                            Settings.client().register(CompassFilterSettings.NATURES);
                        }),
                feature(EXPLORERSCOMPASS_SEARCH, List.of(Requirement.of("explorerscompass")),
                        context -> {
                            gomacraft.utility.search.client.EnglishNames.install(context, EXPLORERSCOMPASS_SEARCH);
                            Settings.client().register(CompassFilterSettings.EXPLORERS);
                        }),
                // どちらかのコンパスがあれば出す(中で、有効なコンパスの検索の機能だけを使う)
                feature(COMPASS_SEARCH_HISTORY, List.of(), List.of("naturescompass", "explorerscompass"),
                        context -> gomacraft.utility.search.client.CompassSearchHistory.init(context)),
                feature(MCJTYLIB_TEXT, List.of(Requirement.of("mcjtylib")), context -> {
                }));
    }

    @FunctionalInterface
    interface Init {
        void run(FeatureContext context) throws Exception;
    }

    private static Feature feature(String id, List<Requirement> requirements, Init init) {
        return feature(id, requirements, List.of(), init);
    }

    private static Feature feature(String id, List<Requirement> requirements, List<String> anyOfMods, Init init) {
        return new Feature() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public List<Requirement> requirements() {
                return requirements;
            }

            @Override
            public List<String> anyOfMods() {
                return anyOfMods;
            }

            @Override
            public boolean clientOnly() {
                return true;
            }

            @Override
            public void init(FeatureContext context) throws Exception {
                init.run(context);
            }
        };
    }
}
