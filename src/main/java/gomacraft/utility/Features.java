package gomacraft.utility;

import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import java.util.ArrayList;
import java.util.List;
import gomacraft.utility.search.SearchFeatures;
import java.util.Set;
import java.util.function.Supplier;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 機能の一覧(ここに足す)と、ゲームの中で 1 つだけ持つ {@link FeatureRegistry}。
 *
 * <p>状態は、最初に問われたとき(mixin の当否を決める時点か、Mod の組み立て)に決まる。
 */
public final class Features {
    /** 起動の自己検査のときだけ true にする(build.gradle の gameTestServer)。配る jar では使わない。 */
    public static final String SELFTEST_PROPERTY = "gomacraft_utility.selftest";

    /**
     * 起動の自己検査のための、わざと壊した機能。どれも自己検査のときだけ一覧に入るので、配った jar の中では
     * mixin も当たらない。壊し方は {@code gomacraft.utility.mixin.<名前>} の mixin を見る。
     */
    public static final List<String> SELFTEST_FEATURES =
            List.of("selftest_broken", "selftest_at", "selftest_missing_class");

    /**
     * 長時間の確かめ(配布側のクライアントの起動の箱で、ワールドに入ったまま置く確かめ)のときだけ {@code hold} にする。
     * 配る jar を普通に起動したときは無いので、開発用の機能({@link #DEV_FEATURES})は一覧に入らない。
     */
    public static final String SOAK_PROPERTY = "gomacraft_utility.soak";

    /** 開発用の機能。⚠ 当て先が組み立ての依存に無いので、当て先の試験(MixinTargetsTest)は見ない。 */
    public static final List<String> DEV_FEATURES = List.of(
            gomacraft.utility.features.soak_hold.SoakHold.ID);

    static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    private static volatile FeatureRegistry registry;

    private Features() {
    }

    /** 機能の一覧。 */
    public static List<Feature> catalog(boolean selftest) {
        List<Feature> features = new ArrayList<>();
        // 段 1(検索まわり)。どれも画面の機能(clientOnly)で、専用サーバでは off
        features.addAll(SearchFeatures.all());
        // 段 2(EMI と AE2)
        features.addAll(EmiAeFeatures.all());
        // EMI と Ars Nouveau の保管の書見台(#97。開いている書見台の写しだけを読む)
        features.addAll(gomacraft.utility.emiars.EmiArsFeatures.all());
        // EMI と Refined Storage(#89。AE2 の側と同じ形)
        features.addAll(gomacraft.utility.emirs.EmiRsFeatures.all());
        // EMI と Integrated Terminals(#94。開いている端末の写しだけを読む)
        features.addAll(gomacraft.utility.emiit.EmiItFeatures.all());
        // EMI と Mekanism の QIO(#121。開いている QIO の画面の写しだけを読む)
        features.addAll(gomacraft.utility.emiqio.EmiQioFeatures.all());
        // EMI と Occultism の倉庫の端末(#124。開いている端末の写しだけを読む)
        features.addAll(gomacraft.utility.emiocc.EmiOccFeatures.all());
        // EMI と Create の Stock Keeper(#125。開いている画面の写しだけを読む。注文へ足すだけで送らない)
        features.addAll(gomacraft.utility.emicreate.EmiCreateFeatures.all());
        // EMI と RFTools Storage のストレージ スキャナー(#132。在庫の数はサーバへ問い合わせる)
        features.addAll(gomacraft.utility.emirft.EmiRftFeatures.all());
        // 鉱石が実際にどの高さにどれだけ在るかを、サーバが数えて EMI に出す(#237)
        features.add(new gomacraft.utility.oresurvey.OreSurvey());
        // 段 3(動作まわり)。専用サーバでだけ当てる直し
        features.add(new gomacraft.utility.features.mekagun_server.MekaGunServerFix());
        // サーバの重さ: EnderDrives の代表のセルの答えを同じ tick の中で使い回す。専用サーバだけ
        features.add(new gomacraft.utility.features.enderdrives_primary_cache.EnderDrivesPrimaryCache());
        // サーバの重さ: Sophisticated 系のコントローラの、スロットの番号から倉庫を探す処理を軽くする。専用サーバだけ
        features.add(new gomacraft.utility.features.sophisticated_slot_index.SophisticatedSlotIndex());
        // サーバの重さ: 誰も居ない間、チャンクの保存を自動の保存だけに任せる。専用サーバだけ(#243)
        features.add(new gomacraft.utility.features.idle_chunk_autosave.IdleChunkAutosave());
        // 段 3(重さと見た目)。TTF のグリフの読み込みを FreeType の lock で並べる
        features.add(new gomacraft.utility.features.ttf_glyph_lock.TtfGlyphLock());
        // 接続(#76)。NeoForge でないサーバ(バニラの物だけのサーバ)へ、パックのクライアントのまま入る
        features.add(new gomacraft.utility.features.vanilla_server_join.VanillaServerJoin());
        // その子の手当て(#169)。Mod の通信を符号にできない・読めないときに切断しない。当て先が NeoForge の版で
        // 変わって当て損ねても本体を巻き込まないよう、別の機能に分けた
        features.add(new gomacraft.utility.features.vanilla_server_join_send_guard.VanillaServerJoinSendGuard());
        features.add(new gomacraft.utility.features.vanilla_server_join_read_guard.VanillaServerJoinReadGuard());
        // その子の手当て(#208)。入る途中の、NeoForge の通信の絞りの入れ替えが 2 つの thread で重なる切断を防ぐ
        features.add(new gomacraft.utility.features.vanilla_server_join_filter_lock.VanillaServerJoinFilterLock());
        // その子の手当て(#171)。地図の通信を、ほかの Mod が広げた形でなく素の形で読み書きする(当て先が別なので機能を分けた)
        features.add(new gomacraft.utility.features.vanilla_server_join_map_read.VanillaServerJoinMapRead());
        // その子の手当て。Ad Astra の重力を、惑星のデータが届かない間は地球の値にする(地上で跳べない件)
        features.add(new gomacraft.utility.features.vanilla_server_join_adastra_gravity.VanillaServerJoinAdAstraGravity());
        // 接続。プロキシの中でサーバを移るとき、前のサーバについての状態を持ち越さない(ログアウトの event と、名乗られた
        // 口の記録)。サーバの種類によらず効く。片方だけ切れるよう機能を分けた
        features.add(new gomacraft.utility.features.server_switch_logout.ServerSwitchLogout());
        features.add(new gomacraft.utility.features.server_switch_channels.ServerSwitchChannels());
        // その並び。Distant Horizons の遠景に、前のサーバの地形が混ざるのを防ぐ(#214)
        features.add(new gomacraft.utility.features.dh_server_switch.DhServerSwitch());
        // 段 3(重さ)。AE2 の端末の一覧の並べ直しを軽くする。鍵の作り置きと、並べ直しのまとめ
        // (まとめは並べ直す時点を遅らせるので、それだけを切れるよう機能を分けた)
        features.add(new gomacraft.utility.features.ae2_repo_sort_cache.Ae2RepoSortCache());
        features.add(new gomacraft.utility.features.ae2_repo_update_batch.Ae2RepoUpdateBatch());
        // 段 3(重さ)。EMI の検索の焼き付けのツールチップの文を作り置き、次の読み込みで読み直す(#75)
        features.add(new gomacraft.utility.features.emi_search_tooltip_cache.EmiSearchTooltipCache());
        // 段 3(重さ)。EMI の作り直しの中の Ars Nouveau の「エンチャントできる品」の一覧づくりを軽くする(#75)
        features.add(new gomacraft.utility.features.ars_emi_enchantable_cache.ArsEmiEnchantableCache());
        // 段 3(重さ)。起動の Mod の組み立ての中の Merrymaking のブロックの形の計算を使い回す(#84)。サーバとクライアントの両方
        features.add(new gomacraft.utility.features.merrymaking_shape_cache.MerrymakingShapeCache());
        // 段 3(重さ)。EMI の作り直しの中の Sophisticated 系の「置き換えるレシピ」の判定を表から引く(#82)
        features.add(new gomacraft.utility.features.sophisticated_replaced_recipe_index.SophisticatedReplacedRecipeIndex());
        // 段 3(重さ)。MineColonies の JEI の plugin のレシピの一覧づくりで、職のタグの規則の答えを使い回す(#75)
        features.add(new gomacraft.utility.features.minecolonies_jei_filter_cache.MinecoloniesJeiFilterCache());
        // 段 3(動作)。Refined Storage の EMI の統合が、JEI の統合と並ぶと品の問い合わせで例外を投げるのを止める(#117)
        features.add(new gomacraft.utility.features.rs_emi_hover_fix.RsEmiHoverFix());
        // 段 3(動作)。上の逆の向き: JEI の統合が EMI の統合の答えを JEI へ渡して例外を投げるのを止める
        features.add(new gomacraft.utility.features.rs_jei_hover_fix.RsJeiHoverFix());
        // 段 3(重さ)。Botany Pots の植木鉢の候補の作り(ログインと /reload のたび)を軽くする(#87)
        features.add(new gomacraft.utility.features.botanypots_recipe_cache.BotanyPotsRecipeCache());
        // 段 3(重さ)。EMI が品の並びをタグにまとめる処理で、調べるタグをまとめうるものだけにする(#75)
        features.add(new gomacraft.utility.features.emi_tag_ingredient_index.EmiTagIngredientIndex());
        // 段 3(重さ)。EMI が作業台のレシピの残る品を調べる処理を、既定の形のレシピでは格子を組まずに行う(#75)
        features.add(new gomacraft.utility.features.emi_crafting_remainders.EmiCraftingRemainders());
        // 重さ: EMI のレシピの準備の終わりの表の写しで、写し先の大きさを先に合わせる(#245)
        features.add(new gomacraft.utility.features.emi_recipe_table_size.EmiRecipeTableSize());
        // 不具合: Sodium が在ると見えない、Draconic Evolution のリアクターのコアなどを描く(#254)
        features.add(new gomacraft.utility.features.transparent_block_entities.TransparentBlockEntities());
        // 段 4(スクショの Discord への投稿)
        features.addAll(ScreenshotFeatures.all());
        // チャットの Discord の画像をゲームの中で見る・チャットの URL をリンクにする(#47)
        features.addAll(gomacraft.utility.chatimage.ChatImageFeatures.all());
        // NeoForge でないサーバの渡す絵文字の一覧を、Emojiful の表へ入れる(#206)
        features.add(new gomacraft.utility.emoji.EmojifulServerList());
        // Emojiful の一覧の検索で、ふつうの絵文字を日本語でも探せるようにする(#216)
        features.add(new gomacraft.utility.emoji.EmojifulJapaneseSearch());
        // 座標の共有に、写しやすい値と Web の地図のリンクを足す(#183)
        features.addAll(gomacraft.utility.location.LocationFeatures.all());
        if (selftest) {
            for (String id : SELFTEST_FEATURES) {
                features.add(() -> id);
            }
        }
        // 長時間の確かめの開発用の保持。⚠ 起動の引数で頼まれたときだけ一覧に入る
        if ("hold".equals(System.getProperty(SOAK_PROPERTY))) {
            features.add(new gomacraft.utility.features.soak_hold.SoakHold());
        }
        return features;
    }

    /** lock を取らずに読める(できた後は何百万回呼ばれても軽い)。作るのは最初の 1 回だけ lock の中。 */
    public static FeatureRegistry registry() {
        FeatureRegistry r = registry;
        return r != null ? r : create();
    }

    private static synchronized FeatureRegistry create() {
        if (registry == null) {
            registry = boot();
        }
        return registry;
    }

    /** 機能の中身(mixin の中・event の listener)を守って走らせる({@link FeatureRegistry#guard})。 */
    public static boolean guard(String feature, Runnable body) {
        return registry().guard(feature, body);
    }

    /** 値を返す形の {@link #guard(String, Runnable)}。 */
    public static <T> T guard(String feature, Supplier<T> body, T fallback) {
        return registry().guard(feature, body, fallback);
    }

    private static FeatureRegistry boot() {
        List<Feature> features = catalog(Boolean.getBoolean(SELFTEST_PROPERTY));
        FeatureConfig config;
        try {
            config = FeatureConfig.load(FMLPaths.CONFIGDIR.get(), features);
            Set<String> unknown = config.unknownKeys(features);
            if (!unknown.isEmpty()) {
                LOGGER.warn("gomacraft_utility: 設定に知らない機能の名前がある(書き間違い?無視する): {}", unknown);
            }
        } catch (Exception e) {
            // 設定を読めなくても起動は止めない。人が切ったつもりの機能を黙って有効にしないよう、全部切る
            LOGGER.warn("gomacraft_utility: 設定を読めないので全部の機能を切る: {}", FeatureRegistry.describe(e));
            config = FeatureConfig.unreadable();
        }
        return FeatureRegistry.evaluate(
                features, FmlModLookup.INSTANCE, config, LOGGER::info, FMLEnvironment.dist.isDedicatedServer());
    }
}
