package gomacraft.utility.search.client;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalScreen;
import com.hollingsworth.arsnouveau.client.gui.NoShadowTextField;
import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.mixin.ars_search_sync_toggle.CraftingTerminalScreenSyncAccessor;
import gomacraft.utility.search.SearchFeatures;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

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
 *   <li>書見台は開いたときに検索欄へ focus を置いたまま、入力中かを欄の {@code active} で分ける({@link #typing})。</li>
 * </ul>
 */
public final class ArsSearchTerminal implements SearchTerminal {
    static final ArsSearchTerminal INSTANCE = new ArsSearchTerminal();
    /** Ars Nouveau の「EMI(と JEI)と同期する」検索の形の値。 */
    private static final int SYNC = 1;

    /** {@code active == false} の間に検索欄を左クリックされた記録(履歴ウィンドウを開くため)。 */
    private static EditBox clickedField;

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
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonPressed.Pre.class,
                event -> Features.guard(SearchFeatures.ARS_SEARCH_HISTORY, () -> onHistoryMousePress(event)));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Closing.class,
                event -> Features.guard(SearchFeatures.ARS_SEARCH_HISTORY, ArsSearchTerminal::forgetClicked));
        Features.registry().onActiveChange(SearchFeatures.ARS_SEARCH_HISTORY, active -> {
            if (!active) {
                forgetClicked();
            }
        });
    }

    private static void onHistoryMousePress(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }
        double mouseX = event.getMouseX();
        double mouseY = event.getMouseY();
        if (SearchHistoryOverlay.isOverShownWindow(mouseX, mouseY)) {
            return;
        }
        Screen screen = event.getScreen();
        EditBox field = INSTANCE.field(screen);
        if (field != null && field.isVisible() && SearchTerminal.contains(INSTANCE.frame(field), mouseX, mouseY)
                && !INSTANCE.covered(screen, mouseX, mouseY)) {
            clickedField = field;
        } else {
            clickedField = null;
        }
    }

    private static void forgetClicked() {
        clickedField = null;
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

    /**
     * 書見台は開いたときに欄へ focus を置き、{@code active} を偽にする(打ち始めるまでは入力中でない —— 5.13.5 の
     * {@code init} と {@code keyPressed})。focus だけでは入力中かを分けられないので、focus に加えて {@code active} で答える。
     */
    @Override
    public boolean typing(EditBox field) {
        return field.isFocused() && field.active;
    }

    @Override
    public boolean historyFocused(EditBox field) {
        return typing(field) || (field.isFocused() && field == clickedField);
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。Ars Nouveau 5.13.5: 欄は画面の左上から (115, 6)、幅 60・高さ 9、
     * 枠無し(NoShadowTextField)。見えている枠は検索の紙(textures/gui/search_paper.png を (102, 3) に等倍)の紙の外形
     * (102, 3) から (173, 15) まで(縁が波打つので、紙を囲む箱。下の端の 1 点の飛び出しは含めない)。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x - 13, y - 3, w + 12, h + 4);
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
        if (slot == null || screen.getMenu().slots.contains(slot)) {
            return null;
        }
        // 一覧の空いた枠の上なら何もしない(EMI の一覧の品の問い合わせへ落とさない)
        String text = slot.hasItem() ? SearchText.of(slot.getItem(), modId) : null;
        return text == null ? "" : text;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        return screen instanceof CraftingTerminalScreenSyncAccessor accessor
                && accessor.gomacraftUtility$searchType() == SYNC;
    }
}
