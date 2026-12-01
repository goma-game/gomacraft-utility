package gomacraft.utility.search.client;

import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen.SearchSyncMode;
import com.simibubi.create.infrastructure.config.AllConfigs;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.search.SearchFeatures;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Create の Stock Keeper の画面(在庫の要求の画面 {@code StockKeeperRequestScreen})の検索の機能(#125。#116 の形。
 * Create 6.0.10 と EMI 1.1.24 の jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄は public の {@code searchBox}。値を入れただけでは一覧が絞られないので、画面の「次の tick で絞り直す」印
 *       ({@code refreshSearchNextTick}・{@code moveToTopNextTick})も立てる。Create は打った文字・右クリックの消去のたびに
 *       検索語を同期の先へ写す({@code syncJEI(false)})ので、同期が「両向き」か「Stock Keeper から」なら(反転の後の値で
 *       見る)、ここでも EMI の検索欄へ写す(Occultism の端末と同じ形)。</li>
 *   <li>「EMI と同期」は Create そのものの設定(検索欄の左の同期のボタン。Create のクライアントの設定
 *       {@code syncRecipeViewerSearch}。両向き・JEI から・Stock Keeper から・切の 4 つ)。Create はこれを JEI の検索欄との間で
 *       行うが、EMI は JEI の画面の部品(検索欄・一覧)を自分のものに差し替える(EMI の JEI の橋)ので、JEI が積まれていれば
 *       EMI の検索欄との同期になる。だから同期そのものは足さず、ダブルクリックの一時反転だけを足す。</li>
 *   <li>一時反転は、Create が同期の設定を読むところ({@code syncJEI} の中)だけで読み替える(設定は変えない。同期のボタンの
 *       絵も変えない)。4 つの値を「同期しているか」の 2 つに畳む: 切なら両向きに、それ以外(両向き・片向き)なら切にする。</li>
 *   <li>一覧の品・注文の欄の品・注文に入れたレシピの品の上では、Create の {@code getHoveredIngredient}(JEI と EMI が品を
 *       問う口)で品を引く。</li>
 * </ul>
 */
public final class CreateSearchTerminal implements SearchTerminal {
    static final CreateSearchTerminal INSTANCE = new CreateSearchTerminal();

    private CreateSearchTerminal() {
    }

    public static void initKey(FeatureContext context) {
        TerminalSearchKey.init(context, INSTANCE);
    }

    public static void initSync(FeatureContext context) {
        TerminalSearchSyncToggle.init(INSTANCE);
    }

    public static void initHistory(FeatureContext context) throws Exception {
        TerminalSearchHistory.init(INSTANCE);
    }

    /** {@code syncJEI} が読む同期の形(mixin が、設定の値をこれで読み替える)。反転していなければ設定のまま。 */
    public static Object syncMode(Object configured) {
        if (!(configured instanceof SearchSyncMode mode)
                || !TerminalSearchSyncToggle.inverted(SearchFeatures.CREATE_SEARCH_SYNC_TOGGLE)) {
            return configured;
        }
        return mode == SearchSyncMode.NONE ? SearchSyncMode.SYNC_BOTH : SearchSyncMode.NONE;
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.CREATE_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.CREATE_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.CREATE_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        return screen instanceof StockKeeperRequestScreen stockKeeper ? stockKeeper.searchBox : null;
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。Create 6.0.10: 欄は画面の左上から (71, 22)、幅 100・高さ 9、枠無し。見えている枠は Stock Keeper の検索の帯
     * (stock_keeper.png の STOCK_KEEPER_REQUEST_SEARCH)の、虫眼鏡を含む窪み (49, 18) から (176, 33) まで。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x - 22, y - 4, w + 28, h + 7);
    }

    @Override
    public void apply(Screen screen, EditBox field, String text) {
        field.setValue(text);
        field.moveCursorToEnd(false);
        if (screen instanceof StockKeeperRequestScreen stockKeeper) {
            stockKeeper.refreshSearchNextTick = true;
            stockKeeper.moveToTopNextTick = true;
        }
        // Create は打ったときだけ同期の先へ写すので、同期が Stock Keeper から EMI への向きを含むならここで写す
        // (履歴の機能は EMI が無くても動くので、EMI の部品は EMI が在るときだけ呼ぶ)
        if (ModList.get().isLoaded("emi") && syncMode(AllConfigs.client().syncRecipeViewerSearch.get())
                instanceof SearchSyncMode mode && mode.isBothOr(SearchSyncMode.SYNC_FROM_STOCK_KEEPER)) {
            EmiBridge.setSearchText(text);
        }
    }

    @Override
    public String hoveredListText(AbstractContainerScreen<?> screen, boolean modId) {
        if (!(screen instanceof StockKeeperRequestScreen stockKeeper)) {
            return null;
        }
        double[] mouse = SearchKeys.mouse();
        var hovered = stockKeeper.getHoveredIngredient((int) mouse[0], (int) mouse[1]);
        if (hovered.isEmpty()) {
            return null;
        }
        ItemStack stack = hovered.get().getFirst();
        // 一覧の品の上だが語を作れないなら、空の文字で「何もしない」(EMI の一覧の品の問い合わせへ落とさない)
        String text = stack == null || stack.isEmpty() ? null : SearchText.of(stack, modId);
        return text == null ? "" : text;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        return screen instanceof StockKeeperRequestScreen
                && AllConfigs.client().syncRecipeViewerSearch.get() != SearchSyncMode.NONE;
    }
}
