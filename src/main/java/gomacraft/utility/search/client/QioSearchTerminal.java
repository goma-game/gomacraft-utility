package gomacraft.utility.search.client;

import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.search.SearchFeatures;
import java.lang.reflect.Field;
import java.util.Optional;
import mekanism.client.gui.GuiMekanism;
import mekanism.client.gui.element.scroll.GuiSlotScroll;
import mekanism.client.gui.element.text.GuiTextField;
import mekanism.client.gui.qio.GuiQIOItemViewer;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Mekanism の QIO の画面({@code GuiQIOItemViewer}。QIO ダッシュボード・携帯の QIO)の検索の機能(#121。Mekanism 10.7.19 の
 * jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄は Mekanism の部品 {@code GuiTextField}(画面の private の欄 {@code searchField})で、中にバニラの
 *       {@link EditBox}(private の欄 {@code textField}。型は package-private の {@code ClearingEditBox})を持つ。中の
 *       {@link EditBox} は画面の座標に置かれ、値を入れると Mekanism の受け手が一覧を絞り直す
 *       ({@code QIOItemViewerContainer#updateSearch})。中の欄の型を名指せないので accessor では引けず(mixin の
 *       accessor は欄の型の一致を求める)、2 つの欄を reflection で読む(欄の名前と型は {@code QioSearchFieldsTest} が
 *       組み立ての版の jar で見る)。</li>
 *   <li>一覧は Mekanism の部品 {@link GuiSlotScroll}(画面の部品に入っている)。マウスの下の品は、Mekanism が EMI などへ
 *       答える口 {@code getIngredient}(画面の座標)で引く。Mekanism の窓(作業台の窓など)が一覧・検索欄に重なっている
 *       ところでは、窓の下の品・欄を拾わない({@link #covered}・{@code isMouseOverCheckWindows})。</li>
 *   <li>QIO の画面には「EMI と同期する」設定が無い。同期の一時反転は、元の値を「同期しない」として、反転した間だけ、
 *       QIO の検索語が変わるたびに EMI の検索欄へ写す(Ars Nouveau の書見台の同期と同じ向き。逆向きは無い)。</li>
 *   <li>入力中かは欄の focus(Mekanism の「検索欄に自動で focus を置く」設定が入なら、欄の外を押すまで入力中)。</li>
 * </ul>
 */
public final class QioSearchTerminal implements SearchTerminal {
    static final QioSearchTerminal INSTANCE = new QioSearchTerminal();
    /** 画面の検索欄の部品と、その中の入力欄の名前({@code QioSearchFieldsTest} が見る)。 */
    static final String SEARCH_FIELD = "searchField";
    static final String TEXT_FIELD = "textField";

    private static Field searchField;
    private static Field textField;

    /** 同期を反転している間に、最後に見た QIO の検索語(画面が替わったら捨てる)。 */
    private static Screen syncScreen;
    private static String syncSeen;

    private QioSearchTerminal() {
    }

    public static void initKey(FeatureContext context) {
        TerminalSearchKey.init(context, INSTANCE);
    }

    public static void initSync(FeatureContext context) {
        TerminalSearchSyncToggle.init(INSTANCE);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class,
                event -> Features.guard(SearchFeatures.QIO_SEARCH_SYNC_TOGGLE, () -> copyToEmi(event.getScreen())));
        // 閉じた画面を持ち続けない
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Closing.class,
                event -> Features.guard(SearchFeatures.QIO_SEARCH_SYNC_TOGGLE, QioSearchTerminal::forgetSync));
        Features.registry().onActiveChange(SearchFeatures.QIO_SEARCH_SYNC_TOGGLE, active -> forgetSync());
    }

    private static void forgetSync() {
        syncScreen = null;
        syncSeen = null;
    }

    public static void initHistory(FeatureContext context) throws Exception {
        TerminalSearchHistory.init(INSTANCE);
    }

    /** 同期を反転している間、QIO の検索語が変わったら EMI の検索欄へ写す(描画のたびに見る。比べるのは文字だけ)。 */
    private static void copyToEmi(Screen screen) {
        EditBox field = INSTANCE.field(screen);
        if (field == null) {
            syncScreen = null;
            syncSeen = null;
            return;
        }
        String value = field.getValue();
        if (screen != syncScreen) {
            // 開いた・作り直した画面: 今の語は写さない(反転してから打った語だけを写す)
            syncScreen = screen;
            syncSeen = value;
            return;
        }
        if (value.equals(syncSeen)) {
            return;
        }
        syncSeen = value;
        if (TerminalSearchSyncToggle.inverted(SearchFeatures.QIO_SEARCH_SYNC_TOGGLE)
                && EmiBridge.searchField() != null) {
            EmiBridge.setSearchText(value);
        }
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.QIO_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.QIO_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.QIO_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        if (!(screen instanceof GuiQIOItemViewer<?>)) {
            return null;
        }
        try {
            if (searchField == null || textField == null) {
                Field outer = GuiQIOItemViewer.class.getDeclaredField(SEARCH_FIELD);
                outer.setAccessible(true);
                Field inner = GuiTextField.class.getDeclaredField(TEXT_FIELD);
                inner.setAccessible(true);
                searchField = outer;
                textField = inner;
            }
            Object box = searchField.get(screen);
            return box == null ? null : (EditBox) textField.get(box);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("QIO の検索欄を読めない", e);
        }
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。Mekanism 10.7.19: 返す欄は GuiTextField の中の EditBox(外の部品から右へ 2・下へ 1、枠無し)。見えている枠は外の
     * 部品が element_holder.png で描く箱(外の部品の 1 つ外。欄から見て左へ 3・上へ 2、幅は欄 + 2、高さは欄 + 2)。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x - 3, y - 2, w + 2, h + 2);
    }

    @Override
    public void apply(Screen screen, EditBox field, String text) {
        // 中の欄へ入れると、Mekanism の受け手(GuiTextField の受け手を通る)が一覧を絞り直す
        field.setValue(text);
        field.moveCursorToEnd(false);
    }

    @Override
    public String hoveredListText(AbstractContainerScreen<?> screen, boolean modId) {
        if (!(screen instanceof GuiQIOItemViewer<?>)) {
            return null;
        }
        double[] mouse = SearchKeys.mouse();
        for (GuiEventListener child : screen.children()) {
            // 一覧の上に Mekanism の窓(作業台の窓など)が重なっていれば、窓の下の品は拾わない
            if (child instanceof GuiSlotScroll scroll && scroll.isMouseOverCheckWindows(mouse[0], mouse[1])) {
                // 一覧の空いた枠の上なら何もしない(EMI の一覧の品の問い合わせへ落とさない)
                Optional<?> ingredient = scroll.getIngredient(mouse[0], mouse[1]);
                String text = ingredient.orElse(null) instanceof ItemStack stack && !stack.isEmpty()
                        ? SearchText.of(stack, modId) : null;
                return text == null ? "" : text;
            }
        }
        return null;
    }

    /** Mekanism の画面の窓(作業台の窓など)が、その位置に重なっているか。 */
    @Override
    public boolean covered(Screen screen, double mouseX, double mouseY) {
        return screen instanceof GuiMekanism<?> mekanism && mekanism.getWindowHovering(mouseX, mouseY) != null;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        // QIO の画面には EMI との同期の設定が無い
        return false;
    }
}
