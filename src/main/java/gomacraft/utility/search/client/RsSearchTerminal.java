package gomacraft.utility.search.client;

import com.refinedmods.refinedstorage.common.api.grid.GridSynchronizer;
import com.refinedmods.refinedstorage.common.api.grid.view.GridResource;
import com.refinedmods.refinedstorage.common.grid.AbstractGridContainerMenu;
import com.refinedmods.refinedstorage.common.grid.NoopGridSynchronizer;
import com.refinedmods.refinedstorage.common.grid.screen.AbstractGridScreen;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import com.refinedmods.refinedstorage.common.support.widget.SearchFieldWidget;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.search.SearchFeatures;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * Refined Storage の格子({@code AbstractGridScreen}。作業台の格子を含む)の検索の機能(#116。Refined Storage 2.0.9 の
 * jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄は {@code AbstractGridScreen} の package-private の欄(型も package-private)なので、mixin で引かずに画面の
 *       部品から public の親の型({@link SearchFieldWidget})で探す。値を入れると、欄の listener が一覧を絞り直す。</li>
 *   <li>「EMI と同期」は Refined Storage そのものの設定(格子の横の同期のボタン。どの synchronizer を使うかを
 *       設定のファイルに持つ)。EMI の synchronizer は Refined Storage の公式の EMI 連携の Mod が登録する。同期の一時反転は、
 *       格子が synchronizer を引くところ({@code trySynchronizeFromGrid}・{@code trySynchronizeToGrid})だけで読み替える:
 *       設定が「切」なら、AE2 の端末の同期と同じ意味(格子の検索語を EMI へ写す。逆向きは無し)の synchronizer を返し、
 *       「入」(片向きでも両向きでも)なら何もしない synchronizer を返す。設定のファイルは変えない。</li>
 *   <li>検索の履歴は、Refined Storage 自身の履歴(↑↓)をこの Mod の履歴に置き換える(持ち主の決定。
 *       {@code mixin.rs_search_history})。</li>
 * </ul>
 */
public final class RsSearchTerminal implements SearchTerminal {
    static final RsSearchTerminal INSTANCE = new RsSearchTerminal();

    private RsSearchTerminal() {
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

    /**
     * 格子が使う synchronizer(mixin が、格子が menu から引いた値をこれで読み替える)。反転していなければ設定のまま。
     */
    public static GridSynchronizer synchronizer(GridSynchronizer configured) {
        if (!TerminalSearchSyncToggle.inverted(SearchFeatures.RS_SEARCH_SYNC_TOGGLE)) {
            return configured;
        }
        return configured instanceof NoopGridSynchronizer ? EmiOneWay.INSTANCE : NoopGridSynchronizer.INSTANCE;
    }

    /**
     * Refined Storage 自身の検索の履歴(↑↓)を止めるか(mixin が問う)。今の画面が格子のとき(この Mod の履歴のウィンドウを
     * 出す所)だけ。呼ぶのは履歴の機能の guard の中(機能が切れていれば止めない)。
     */
    public static boolean replacesOwnHistory() {
        return net.minecraft.client.Minecraft.getInstance().screen instanceof AbstractGridScreen<?>;
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.RS_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.RS_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.RS_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        if (!(screen instanceof AbstractGridScreen<?>)) {
            return null;
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof SearchFieldWidget field) {
                return field;
            }
        }
        return null;
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。Refined Storage 2.0.9: 欄は画面の左上から (95, 7)、幅 67・高さ 9、枠無し(SearchFieldWidget)。見えている枠は格子の
     * 背景の絵(textures/gui/grid.png の上の 19 行。左上に等倍で描く)の (93, 5) から (168, 16) までの箱(縁の線を含む)。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x - 2, y - 2, w + 9, h + 3);
    }

    @Override
    public void apply(Screen screen, EditBox field, String text) {
        field.setValue(text);
        field.moveCursorToEnd(false);
    }

    @Override
    public String hoveredListText(AbstractContainerScreen<?> screen, boolean modId) {
        if (!(screen instanceof AbstractGridScreen<?> grid)) {
            return null;
        }
        GridResource resource = grid.getCurrentGridResource();
        if (resource == null) {
            return null;
        }
        var key = resource.getResourceForRecipeMods();
        if (key instanceof ItemResource item) {
            String text = SearchText.of(item.toItemStack(), modId);
            return text == null ? "" : text;
        }
        // 格子の品の上で語を作れない資源(品でも液体でもない —— Mod の足した資源の種類)は、空の文字で「何もしない」に
        // する(EMI の一覧の品の問い合わせへ落とすと、格子の品を EMI に問うことになる)
        String text;
        if (modId) {
            text = key instanceof FluidResource fluid ? SearchText.modOf(fluid.fluid()) : null;
        } else {
            text = resource.getName();
        }
        return text == null ? "" : text;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        return screen instanceof AbstractGridScreen<?> grid
                && grid.getMenu() instanceof AbstractGridContainerMenu menu
                && !(menu.getSynchronizer() instanceof NoopGridSynchronizer);
    }

    /** 格子の検索語を EMI の検索欄へ写す(AE2 の端末の「EMI の検索と同期」と同じ向き)。格子の画面の部品には出さない。 */
    private static final class EmiOneWay implements GridSynchronizer {
        static final EmiOneWay INSTANCE = new EmiOneWay();

        @Override
        public MutableComponent getTitle() {
            return Component.literal("EMI");
        }

        @Override
        public Component getHelpText() {
            return Component.empty();
        }

        @Override
        public void synchronizeFromGrid(String text) {
            EmiBridge.setSearchText(text);
        }

        @Override
        public String getTextToSynchronizeToGrid() {
            return null;
        }

        @Override
        public ResourceLocation getSprite() {
            return NoopGridSynchronizer.ON;
        }
    }
}
