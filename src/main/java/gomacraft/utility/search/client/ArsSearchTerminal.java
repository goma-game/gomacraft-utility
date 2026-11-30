package gomacraft.utility.search.client;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalScreen;
import com.hollingsworth.arsnouveau.client.gui.NoShadowTextField;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.mixin.ars_search_sync_toggle.CraftingTerminalScreenSyncAccessor;
import gomacraft.utility.search.SearchFeatures;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

/**
 * Ars Nouveau の保管の書見台({@code CraftingTerminalScreen})の検索の機能(#116。Ars Nouveau 5.13.5 の jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄は protected の欄で、画面の部品に入っている({@code addRenderableWidget})。部品から型({@link NoShadowTextField})
 *       で探す(F キーと履歴に mixin を持たせない)。値を入れると、次の tick の {@code updateSearch} が一覧を絞り直す。</li>
 *   <li>一覧の品の上では、{@code getSlotUnderMouse} が menu に無い仮の枠(package-private の {@code FakeSlot})を返す。
 *       menu の枠に無いことで、一覧の品と持ち物の枠を見分ける。</li>
 *   <li>「EMI と同期」は Ars Nouveau そのものの設定(検索の形のボタン。{@code searchType} が 1。書見台の設定として
 *       サーバに送る)。入なら、検索語が変わったときに EMI へ写す(AE2 の端末の同期と同じ向き。逆向きは無い)。同期の
 *       一時反転は、{@code updateSearch} がこの値を読むところだけで読み替える(設定は変えない)。</li>
 *   <li>⚠ 書見台は開いたときに検索欄へ focus を置く。F キーは、欄の外を押して focus を外してから効く(入力中は何もしない
 *       決まり。AE2 の端末の自動の focus と同じ)。</li>
 * </ul>
 */
public final class ArsSearchTerminal implements SearchTerminal {
    static final ArsSearchTerminal INSTANCE = new ArsSearchTerminal();
    /** Ars Nouveau の「EMI(と JEI)と同期する」検索の形の値。 */
    private static final int SYNC = 1;

    private ArsSearchTerminal() {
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

    /** {@code updateSearch} が読む検索の形(mixin が、設定の値をこれで読み替える)。反転していなければ設定のまま。 */
    public static int searchType(int configured) {
        if (!TerminalSearchSyncToggle.inverted(SearchFeatures.ARS_SEARCH_SYNC_TOGGLE)) {
            return configured;
        }
        return configured == SYNC ? 0 : SYNC;
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.ARS_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.ARS_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.ARS_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        if (!(screen instanceof CraftingTerminalScreen)) {
            return null;
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof NoShadowTextField field) {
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
        if (!(screen instanceof CraftingTerminalScreen)) {
            return null;
        }
        Slot slot = screen.getSlotUnderMouse();
        if (slot == null || !slot.hasItem() || screen.getMenu().slots.contains(slot)) {
            return null;
        }
        return SearchText.of(slot.getItem(), modId);
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        return screen instanceof CraftingTerminalScreenSyncAccessor accessor
                && accessor.gomacraftUtility$searchType() == SYNC;
    }
}
