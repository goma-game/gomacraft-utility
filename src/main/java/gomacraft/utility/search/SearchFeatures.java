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
     * ExtendedAE の拡張パターンアクセスターミナルの検索で、英語名でも当たるようにする。この画面は AE2 の端末と別の作りで
     * (親は {@code AEBaseScreen})、ExtendedAE が無ければ当て先のクラスが無いので、AE2 の機能と分ける(AE2 の機能に
     * 入れると、ExtendedAE の無い組で AE2 の英語名の検索ごと FAILED になる)。検索欄の accessor もここに置き、AE2 の
     * 端末の検索語の履歴と F キーが、この画面の欄を引くのに使う({@code isLoaded} で問う)。
     */
    public static final String EXTENDEDAE_SEARCH = "extendedae_search";
    /**
     * マウスの下のアイテムの名前を、キー(既定は F)で検索欄へ送る(ターミナルのアイテムの欄のアイテムは EMI の検索欄へ)。EMI の検索語を
     * AE2 の検索欄へ写す形(EMI の検索欄の上で F。専用のキーは既定で割り当てなし)も持つ。
     */
    public static final String AE2_SEARCH_KEY = "ae2_search_key";
    /** AE2 の端末の検索欄のダブルクリックで、EMI の検索との同期をその場だけ反転する。 */
    public static final String AE2_SEARCH_SYNC_TOGGLE = "ae2_search_sync_toggle";
    /** AE2 の端末のツールチップの検索({@code $})のキャッシュを端末をまたいで持ち、先に作る(軽くする)。 */
    public static final String AE2_TOOLTIP_SEARCH_CACHE = "ae2_tooltip_search_cache";
    /** AE2 の端末の検索語の履歴(検索欄の左にウィンドウを出す。EMI の検索欄の語も同じ履歴に記す)。 */
    public static final String AE2_SEARCH_HISTORY = "ae2_search_history";
    /**
     * EMI の検索欄の検索語の履歴(欄の左にウィンドウを出す。帳は AE2 の端末と同じ)。EMI の中の欄
     * ({@code EmiScreenManager.search})と押す・キーの入口に当てるので、EMI の系列で切る。
     */
    public static final String EMI_SEARCH_HISTORY = "emi_search_history";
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

    private SearchFeatures() {
    }

    /** どれも画面の機能({@link Feature#clientOnly})。専用サーバでは {@code off(client only)} になる。 */
    public static List<Feature> all() {
        return List.of(
                feature(AE2_ENGLISH_SEARCH, List.of(Requirement.of("ae2", AE2_RANGE)),
                        context -> gomacraft.utility.search.client.EnglishNames.install(context, AE2_ENGLISH_SEARCH)),
                // ExtendedAE の版は Maven の形でない(1.21-2.2.43-neoforge)ので、範囲を書かない(当て先が変われば FAILED で気付く)
                feature(EXTENDEDAE_SEARCH, List.of(Requirement.of("ae2", AE2_RANGE), Requirement.of("extendedae")),
                        context -> gomacraft.utility.search.client.EnglishNames.install(context, EXTENDEDAE_SEARCH)),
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
                // 要る Mod は書かない(どちらかのコンパスがあれば出す —— 中で、有効なコンパスの検索の機能だけを使う)
                feature(COMPASS_SEARCH_HISTORY, List.of(),
                        context -> gomacraft.utility.search.client.CompassSearchHistory.init(context)),
                feature(MCJTYLIB_TEXT, List.of(Requirement.of("mcjtylib")), context -> {
                }));
    }

    @FunctionalInterface
    interface Init {
        void run(FeatureContext context) throws Exception;
    }

    private static Feature feature(String id, List<Requirement> requirements, Init init) {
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
