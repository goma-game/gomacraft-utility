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
            return SearchText.of(item.toItemStack(), modId);
        }
        if (modId) {
            return key instanceof FluidResource fluid ? SearchText.modOf(fluid.fluid()) : null;
        }
        return resource.getName();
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
