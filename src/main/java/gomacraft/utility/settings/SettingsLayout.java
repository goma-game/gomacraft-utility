package gomacraft.utility.settings;

import gomacraft.utility.chatimage.ChatImageFeatures;
import gomacraft.utility.emiae.CraftablesSettings;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.emiae.QuickCraftSettings;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.ItQuickCraftSettings;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.RsQuickCraftSettings;
import gomacraft.utility.features.ae2_repo_sort_cache.Ae2RepoSortCache;
import gomacraft.utility.features.ae2_repo_update_batch.Ae2RepoUpdateBatch;
import gomacraft.utility.features.emi_search_tooltip_cache.EmiSearchTooltipCache;
import gomacraft.utility.features.ars_emi_enchantable_cache.ArsEmiEnchantableCache;
import gomacraft.utility.features.emi_crafting_remainders.EmiCraftingRemainders;
import gomacraft.utility.features.emi_recipe_table_size.EmiRecipeTableSize;
import gomacraft.utility.features.emi_tag_ingredient_index.EmiTagIngredientIndex;
import gomacraft.utility.features.merrymaking_shape_cache.MerrymakingShapeCache;
import gomacraft.utility.features.dh_server_switch.DhServerSwitch;
import gomacraft.utility.features.server_switch_channels.ServerSwitchChannels;
import gomacraft.utility.features.server_switch_logout.ServerSwitchLogout;
import gomacraft.utility.features.sophisticated_replaced_recipe_index.SophisticatedReplacedRecipeIndex;
import gomacraft.utility.features.minecolonies_jei_filter_cache.MinecoloniesJeiFilterCache;
import gomacraft.utility.features.botanypots_recipe_cache.BotanyPotsRecipeCache;
import gomacraft.utility.features.transparent_block_entities.TransparentBlockEntities;
import gomacraft.utility.features.ttf_glyph_lock.TtfGlyphLock;
import gomacraft.utility.features.vanilla_server_join.VanillaServerJoin;
import gomacraft.utility.features.vanilla_server_join_adastra_gravity.VanillaServerJoinAdAstraGravity;
import gomacraft.utility.features.vanilla_server_join_filter_lock.VanillaServerJoinFilterLock;
import gomacraft.utility.features.vanilla_server_join_map_read.VanillaServerJoinMapRead;
import gomacraft.utility.features.vanilla_server_join_read_guard.VanillaServerJoinReadGuard;
import gomacraft.utility.features.vanilla_server_join_send_guard.VanillaServerJoinSendGuard;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import gomacraft.utility.screenshot.ShareSettings;
import gomacraft.utility.search.CompassFilterSettings;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.SearchHistorySettings;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 設定の画面の並び(タブと、その中の木 —— 実機の確かめ)。Minecraft に依らない
 * (試験はここを見る)。
 *
 * <p>木の親子は「親が切なら子は効かない」の関係で決める(子は親の下に字下げして出し、親が切なら薄く出す)。
 * 設定の項目が属する機能({@link ClientSettings.Setting#feature} —— toml の節)とは別に持つ: 履歴の件数は
 * {@code [ae2_search_history]} の節に書くが、EMI とコンパスの履歴にも効く。
 *
 * <p>タブは 4 つ(ストレージと EMI・検索・共有と表示・開発者 —— #115。タブが増えると帯が窮屈になるので、
 * 新しいまとまりはタブでなく見出し({@link GroupNode})で足す)。
 *
 * <p>ここに置き忘れた機能・項目は、{@link #OTHER} のタブに並ぶ(画面から消えない)。
 */
public final class SettingsLayout {
    /** ストレージの Mod(AE2・RS・IT・Ars・Mekanism の QIO・Occultism・Create の Stock Keeper・RFTools Storage)と EMI をつなぐ機能。Mod ごとの見出しの下に、今の親子のまま並べる。 */
    public static final String STORAGE_EMI = "storage_emi";
    public static final String SEARCH = "search";
    /** 共有と表示: スクショ・チャットの画像・文字。 */
    public static final String SHARE = "share";
    public static final String DEV = "dev";
    public static final String OTHER = "other";

    /** 1 行の幅・字下げ・右の操作の幅(画面と、名前の長さの試験が使う)。 */
    public static final int ROW_WIDTH = 320;
    public static final int INDENT = 12;
    public static final int CONTROL_WIDTH = 90;
    /** 名前と操作の間と、行の左の余白。 */
    public static final int GAP = 6;

    /** 1 つのタブ。 */
    public record Tab(String id, List<Node> nodes) {
        public String labelKey() {
            return "gomacraft_utility.settings.tab." + id;
        }
    }

    /** 木の 1 つ。 */
    public sealed interface Node permits FeatureNode, SettingNode, GroupNode {
        List<Node> children();

        String labelKey();

        /** ツールチップの訳の鍵(無ければ null)。 */
        String tooltipKey();
    }

    /** 機能の入り切り。 */
    public record FeatureNode(String featureId, List<Node> children) implements Node {
        @Override
        public String labelKey() {
            return "gomacraft_utility.feature." + featureId;
        }

        @Override
        public String tooltipKey() {
            return labelKey() + ".tooltip";
        }
    }

    /** 設定の項目。入り切りの項目なら、切のとき子は効かない。 */
    public record SettingNode(ClientSettings.Setting<?> setting, List<Node> children) implements Node {
        @Override
        public String labelKey() {
            return setting.translationKey();
        }

        @Override
        public String tooltipKey() {
            return labelKey() + ".tooltip";
        }
    }

    /**
     * 入り切りの無いまとまり(見出し)。{@code anyOf} が空でなければ、その機能のどれかが入のときだけ中身の項目が効く
     * (中の機能の入り切りそのものは、いつも触れる)。
     */
    public record GroupNode(String id, List<String> anyOf, List<Node> children) implements Node {
        @Override
        public String labelKey() {
            return "gomacraft_utility.settings.group." + id;
        }

        @Override
        public String tooltipKey() {
            return null;
        }
    }

    private SettingsLayout() {
    }

    private static FeatureNode feature(String id, Node... children) {
        return new FeatureNode(id, List.of(children));
    }

    private static SettingNode setting(ClientSettings.Setting<?> setting, Node... children) {
        return new SettingNode(setting, List.of(children));
    }

    private static GroupNode group(String id, List<String> anyOf, Node... children) {
        return new GroupNode(id, anyOf, List.of(children));
    }

    /** 並び(画面に出すかどうかで絞る前)。 */
    public static List<Tab> declared() {
        List<String> histories = List.of(SearchFeatures.AE2_SEARCH_HISTORY, SearchFeatures.EMI_SEARCH_HISTORY,
                SearchFeatures.COMPASS_SEARCH_HISTORY, SearchFeatures.RS_SEARCH_HISTORY,
                SearchFeatures.IT_SEARCH_HISTORY, SearchFeatures.ARS_SEARCH_HISTORY, SearchFeatures.QIO_SEARCH_HISTORY,
                SearchFeatures.OCC_SEARCH_HISTORY, SearchFeatures.CREATE_SEARCH_HISTORY,
                SearchFeatures.RFT_SEARCH_HISTORY);
        return List.of(
                new Tab(STORAGE_EMI, List.of(
                        group("ae2", List.of(),
                                feature(EmiAeFeatures.STOCK,
                                        feature(EmiAeFeatures.STOCK_QUERY)),
                                feature(EmiAeFeatures.CRAFT_CONFIRM),
                                feature(EmiAeFeatures.QUICK_CRAFT,
                                        setting(QuickCraftSettings.ALT_CLICK,
                                                setting(QuickCraftSettings.SKIP_CONFIRM),
                                                feature(EmiAeFeatures.GRID_CRAFT,
                                                        setting(QuickCraftSettings.GRID_ACTION),
                                                        feature(EmiAeFeatures.SIDEBAR_CRAFT)))),
                                feature(EmiAeFeatures.CRAFT_HISTORY),
                                feature(EmiAeFeatures.CRAFTABLES,
                                        setting(CraftablesSettings.WIRELESS))),
                        group("rs", List.of(),
                                feature(EmiRsFeatures.STOCK,
                                        feature(EmiRsFeatures.STOCK_QUERY)),
                                feature(EmiRsFeatures.QUICK_CRAFT,
                                        setting(RsQuickCraftSettings.ALT_CLICK,
                                                setting(RsQuickCraftSettings.SKIP_CONFIRM),
                                                feature(EmiRsFeatures.GRID_CRAFT,
                                                        setting(RsQuickCraftSettings.GRID_ACTION)))),
                                feature(EmiRsFeatures.CRAFT_HISTORY)),
                        group("it", List.of(),
                                feature(EmiItFeatures.STOCK),
                                feature(EmiItFeatures.QUICK_CRAFT,
                                        setting(ItQuickCraftSettings.ALT_CLICK,
                                                feature(EmiItFeatures.GRID_CRAFT,
                                                        setting(ItQuickCraftSettings.GRID_ACTION)))),
                                feature(EmiItFeatures.CRAFT_HISTORY)),
                        group("ars", List.of(),
                                feature(gomacraft.utility.emiars.EmiArsFeatures.STOCK),
                                feature(gomacraft.utility.emiars.EmiArsFeatures.QUICK_TAKE,
                                        feature(gomacraft.utility.emiars.EmiArsFeatures.GRID_CRAFT,
                                                setting(gomacraft.utility.emiars.ArsGridCraftSettings.GRID_ACTION))),
                                feature(gomacraft.utility.emiars.EmiArsFeatures.CRAFT_HISTORY)),
                        group("qio", List.of(),
                                feature(gomacraft.utility.emiqio.EmiQioFeatures.STOCK,
                                        feature(gomacraft.utility.emiqio.EmiQioFeatures.STOCK_QUERY)),
                                feature(gomacraft.utility.emiqio.EmiQioFeatures.QUICK_TAKE,
                                        feature(gomacraft.utility.emiqio.EmiQioFeatures.GRID_CRAFT,
                                                setting(gomacraft.utility.emiqio.QioGridCraftSettings.GRID_ACTION))),
                                feature(gomacraft.utility.emiqio.EmiQioFeatures.CRAFT_HISTORY)),
                        group("occultism", List.of(),
                                feature(gomacraft.utility.emiocc.EmiOccFeatures.STOCK,
                                        feature(gomacraft.utility.emiocc.EmiOccFeatures.STOCK_QUERY)),
                                feature(gomacraft.utility.emiocc.EmiOccFeatures.QUICK_TAKE,
                                        feature(gomacraft.utility.emiocc.EmiOccFeatures.GRID_CRAFT,
                                                setting(gomacraft.utility.emiocc.OccGridCraftSettings.GRID_ACTION))),
                                feature(gomacraft.utility.emiocc.EmiOccFeatures.CRAFT_HISTORY)),
                        group("create", List.of(),
                                feature(gomacraft.utility.emicreate.EmiCreateFeatures.STOCK),
                                feature(gomacraft.utility.emicreate.EmiCreateFeatures.ORDER)),
                        group("rftools", List.of(),
                                feature(gomacraft.utility.emirft.EmiRftFeatures.STOCK,
                                        feature(gomacraft.utility.emirft.EmiRftFeatures.STOCK_QUERY)),
                                feature(gomacraft.utility.emirft.EmiRftFeatures.QUICK_TAKE,
                                        feature(gomacraft.utility.emirft.EmiRftFeatures.GRID_CRAFT,
                                                setting(gomacraft.utility.emirft.RftGridCraftSettings.GRID_ACTION))),
                                feature(gomacraft.utility.emirft.EmiRftFeatures.CRAFT_HISTORY)))),
                new Tab(SEARCH, List.of(
                        group("english_name", List.of(),
                                feature(SearchFeatures.AE2_ENGLISH_SEARCH),
                                feature(SearchFeatures.EXTENDEDAE_SEARCH),
                                feature(EmiRsFeatures.ENGLISH_SEARCH),
                                feature(EmiItFeatures.ENGLISH_SEARCH),
                                feature(gomacraft.utility.emiars.EmiArsFeatures.ENGLISH_SEARCH),
                                feature(gomacraft.utility.emiqio.EmiQioFeatures.ENGLISH_SEARCH),
                                feature(gomacraft.utility.emiocc.EmiOccFeatures.ENGLISH_SEARCH),
                                feature(gomacraft.utility.emicreate.EmiCreateFeatures.ENGLISH_SEARCH),
                                feature(gomacraft.utility.emirft.EmiRftFeatures.ENGLISH_SEARCH),
                                feature(SearchFeatures.NATURESCOMPASS_SEARCH,
                                        setting(CompassFilterSettings.NATURES)),
                                feature(SearchFeatures.EXPLORERSCOMPASS_SEARCH,
                                        setting(CompassFilterSettings.EXPLORERS))),
                        group("history", List.of(),
                                feature(SearchFeatures.AE2_SEARCH_HISTORY),
                                feature(SearchFeatures.EMI_SEARCH_HISTORY),
                                feature(SearchFeatures.COMPASS_SEARCH_HISTORY),
                                feature(SearchFeatures.RS_SEARCH_HISTORY),
                                feature(SearchFeatures.IT_SEARCH_HISTORY),
                                feature(SearchFeatures.ARS_SEARCH_HISTORY),
                                feature(SearchFeatures.QIO_SEARCH_HISTORY),
                                feature(SearchFeatures.OCC_SEARCH_HISTORY),
                                feature(SearchFeatures.CREATE_SEARCH_HISTORY),
                                feature(SearchFeatures.RFT_SEARCH_HISTORY),
                                group("history_rows", histories,
                                        setting(SearchHistorySettings.COLLAPSED_ROWS),
                                        setting(SearchHistorySettings.VISIBLE_ROWS),
                                        setting(SearchHistorySettings.KEEP))),
                        group("search_key", List.of(),
                                feature(SearchFeatures.AE2_SEARCH_KEY),
                                feature(SearchFeatures.RS_SEARCH_KEY),
                                feature(SearchFeatures.IT_SEARCH_KEY),
                                feature(SearchFeatures.ARS_SEARCH_KEY),
                                feature(SearchFeatures.QIO_SEARCH_KEY),
                                feature(SearchFeatures.OCC_SEARCH_KEY),
                                feature(SearchFeatures.CREATE_SEARCH_KEY),
                                feature(SearchFeatures.RFT_SEARCH_KEY)),
                        group("search_sync", List.of(),
                                feature(SearchFeatures.AE2_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.RS_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.IT_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.ARS_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.QIO_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.OCC_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.CREATE_SEARCH_SYNC_TOGGLE),
                                feature(SearchFeatures.RFT_SEARCH_SYNC_TOGGLE)),
                        group("pattern_access", List.of(),
                                feature(SearchFeatures.AE2_PATTERN_MOD_SEARCH),
                                feature(SearchFeatures.EXTENDEDAE_TERMINAL)))),
                new Tab(SHARE, List.of(
                        group("screenshot", List.of(),
                                feature(ScreenshotFeatures.SHARE,
                                        setting(ShareSettings.AUTO_POST),
                                        setting(ShareSettings.CONFIRM_AUTO_POST),
                                        setting(ShareSettings.CONFIRM_CLICK),
                                        setting(ShareSettings.DEFAULT_TARGET),
                                        setting(ShareSettings.CHOOSER_MODIFIER))),
                        group("chat", List.of(),
                                feature(ChatImageFeatures.VIEWER),
                                feature(ChatImageFeatures.LINK)),
                        group("location", List.of(),
                                feature(gomacraft.utility.location.LocationFeatures.SHARE)),
                        group("recipe_view", List.of(),
                                feature(gomacraft.utility.oresurvey.OreSurvey.ID)),
                        group("text", List.of(),
                                feature(SearchFeatures.MCJTYLIB_TEXT)))),
                // 遊ぶ人が触らなくてよいもの: 重さと不具合の直し(困ったときに切るためのもの)
                new Tab(DEV, List.of(
                        group("fixes", List.of(),
                                feature(SearchFeatures.AE2_TOOLTIP_SEARCH_CACHE),
                                feature(Ae2RepoSortCache.ID),
                                feature(Ae2RepoUpdateBatch.ID),
                                feature(EmiSearchTooltipCache.ID),
                                feature(ArsEmiEnchantableCache.ID),
                                feature(MerrymakingShapeCache.ID),
                                feature(SophisticatedReplacedRecipeIndex.ID),
                                feature(MinecoloniesJeiFilterCache.ID),
                                feature(BotanyPotsRecipeCache.ID),
                                feature(EmiTagIngredientIndex.ID),
                                feature(EmiCraftingRemainders.ID),
                                feature(EmiRecipeTableSize.ID),
                                feature(TtfGlyphLock.ID),
                                feature(TransparentBlockEntities.ID)),
                        group("connection", List.of(),
                                feature(VanillaServerJoin.ID),
                                feature(VanillaServerJoinSendGuard.ID),
                                feature(VanillaServerJoinReadGuard.ID),
                                feature(VanillaServerJoinFilterLock.ID),
                                feature(VanillaServerJoinMapRead.ID),
                                feature(VanillaServerJoinAdAstraGravity.ID),
                                feature(ServerSwitchLogout.ID),
                                feature(ServerSwitchChannels.ID),
                                feature(DhServerSwitch.ID)))));
    }

    /**
     * 画面に出す並び。出さない機能(一覧に無い・手元の設定に出さないもの)と宣言されていない項目を除き、空になった
     * まとまり・タブを除く。並びに無い機能・項目は {@link #OTHER} のタブの終わりに足す。{@link #DEV} のタブは、
     * 中身が無くても残す(起動時の状態を画面が足す)。
     */
    public static List<Tab> build(List<String> shownFeatures, List<ClientSettings.Setting<?>> settings) {
        Set<String> features = new HashSet<>(shownFeatures);
        Set<String> settingKeys = new HashSet<>();
        for (ClientSettings.Setting<?> s : settings) {
            settingKeys.add(key(s));
        }
        Set<String> placed = new HashSet<>();
        List<Tab> out = new ArrayList<>();
        for (Tab tab : declared()) {
            List<Node> nodes = filter(tab.nodes(), features, settingKeys, placed);
            if (!nodes.isEmpty() || tab.id().equals(DEV)) {
                out.add(new Tab(tab.id(), nodes));
            }
        }
        List<Node> rest = new ArrayList<>();
        for (String id : shownFeatures) {
            if (!placed.contains("f:" + id)) {
                rest.add(new FeatureNode(id, List.of()));
            }
        }
        for (ClientSettings.Setting<?> s : settings) {
            if (!placed.contains("s:" + key(s))) {
                rest.add(new SettingNode(s, List.of()));
            }
        }
        if (!rest.isEmpty()) {
            out.add(new Tab(OTHER, List.copyOf(rest)));
        }
        return List.copyOf(out);
    }

    private static String key(ClientSettings.Setting<?> s) {
        return s.feature() + "." + s.key();
    }

    private static List<Node> filter(List<Node> nodes, Set<String> features, Set<String> settings,
            Set<String> placed) {
        List<Node> out = new ArrayList<>();
        for (Node node : nodes) {
            List<Node> children = filter(node.children(), features, settings, placed);
            switch (node) {
                case FeatureNode f -> {
                    if (features.contains(f.featureId())) {
                        placed.add("f:" + f.featureId());
                        out.add(new FeatureNode(f.featureId(), children));
                    } else {
                        // 親の機能を出さないなら、子は親の段へ上げる(消さない)
                        out.addAll(children);
                    }
                }
                case SettingNode s -> {
                    if (settings.contains(key(s.setting()))) {
                        placed.add("s:" + key(s.setting()));
                        out.add(new SettingNode(s.setting(), children));
                    } else {
                        out.addAll(children);
                    }
                }
                case GroupNode g -> {
                    if (!children.isEmpty()) {
                        out.add(new GroupNode(g.id(), g.anyOf(), children));
                    }
                }
            }
        }
        return List.copyOf(out);
    }

    /** 木の深さ(いちばん上は 0)ごとに数える。 */
    public static void walk(List<Node> nodes, int depth, java.util.function.ObjIntConsumer<Node> visit) {
        for (Node node : nodes) {
            visit.accept(node, depth);
            walk(node.children(), depth + 1, visit);
        }
    }
}
