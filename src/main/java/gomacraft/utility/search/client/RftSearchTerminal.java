package gomacraft.utility.search.client;

import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.search.SearchFeatures;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import mcjty.lib.gui.Window;
import mcjty.lib.gui.widgets.AbstractContainerWidget;
import mcjty.lib.gui.widgets.BlockRender;
import mcjty.lib.gui.widgets.TextField;
import mcjty.lib.gui.widgets.Widget;
import mcjty.rftoolsstorage.modules.scanner.client.GuiStorageScanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * RFTools Storage のストレージ スキャナーの画面({@code GuiStorageScanner}。携帯のタブレットで開いた画面も同じ)の検索の
 * 機能(#132。#116 の形。RFTools Storage 1.21-6.0.5 と mcjtylib 1.21-9.0.22 の jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄はバニラの {@link EditBox} でなく、mcjtylib の部品 {@link TextField}(画面の private の欄 {@code searchField})。
 *       共通の部品({@link SearchTerminal}・履歴の窓)は {@link EditBox} で欄を扱うので、mcjtylib の欄へ読み書きを渡す
 *       {@link EditBox} の子({@link Box})を挟む。値は mcjtylib の欄の文字、入力中かは mcjtylib の窓の文字の focus、
 *       位置は mcjtylib の部品の木を上から辿って足した画面の座標(部品の位置は親からの相対)。</li>
 *   <li>欄に語を入れる({@link #apply})と、スキャナーの画面は次に描くときに一覧を絞り直す(画面は描くたびに欄の語で絞る ——
 *       {@code GuiStorageScanner#renderBg} から {@code updateContentsList})。打ったときと違い、サーバの倉庫の探し(当たった
 *       倉庫を光らせる)は走らない。</li>
 *   <li>一覧の品の上かは、mcjtylib の窓のマウスの下の部品が品を描く部品({@link BlockRender})かで見る。</li>
 *   <li>スキャナーの画面には「EMI と同期する」設定が無い。同期の一時反転は QIO の側({@link QioSearchTerminal} の形)と同じく、
 *       元の値を「同期しない」として、反転した間だけ、スキャナーの検索語が変わるたびに EMI の検索欄へ写す(逆向きは無い)。</li>
 * </ul>
 */
public final class RftSearchTerminal implements SearchTerminal {
    static final RftSearchTerminal INSTANCE = new RftSearchTerminal();
    /** 画面の検索欄の名前({@code RftSearchFieldsTest} が組み立ての版の jar で見る)。 */
    static final String SEARCH_FIELD = "searchField";

    private static Field searchField;
    /**
     * 今のスキャナーの画面と、その欄を渡す箱(1 組だけ。箱は mcjtylib の窓を、窓は画面を持つので、画面を鍵にした弱い表には
     * 置けない —— 値から鍵へ届いて消えない)。スキャナーでない画面で問われたら捨てる。
     */
    private static Screen boxScreen;
    private static Box box;

    /** 同期を反転している間に、最後に見たスキャナーの検索語(画面が替わったら捨てる)。 */
    private static Screen syncScreen;
    private static String syncSeen;

    private RftSearchTerminal() {
    }

    public static void initKey(FeatureContext context) {
        TerminalSearchKey.init(context, INSTANCE);
        registerCleanup(SearchFeatures.RFT_SEARCH_KEY, false);
    }

    public static void initSync(FeatureContext context) {
        TerminalSearchSyncToggle.init(INSTANCE);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class,
                event -> Features.guard(SearchFeatures.RFT_SEARCH_SYNC_TOGGLE, () -> copyToEmi(event.getScreen())));
        registerCleanup(SearchFeatures.RFT_SEARCH_SYNC_TOGGLE, true);
    }

    public static void initHistory(FeatureContext context) throws Exception {
        TerminalSearchHistory.init(INSTANCE);
        registerCleanup(SearchFeatures.RFT_SEARCH_HISTORY, false);
    }

    private static void registerCleanup(String feature, boolean includeSync) {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Closing.class,
                event -> Features.guard(feature, () -> {
                    if (event.getScreen() == boxScreen) {
                        forgetBox();
                    }
                    if (includeSync && event.getScreen() == syncScreen) {
                        forgetSync();
                    }
                }));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(feature, () -> {
                    forgetBox();
                    if (includeSync) {
                        forgetSync();
                    }
                }));
        Features.registry().onActiveChange(feature, active -> {
            if (!active) {
                forgetBox();
                if (includeSync) {
                    forgetSync();
                }
            }
        });
    }

    private static void forgetBox() {
        boxScreen = null;
        box = null;
    }

    private static void forgetSync() {
        syncScreen = null;
        syncSeen = null;
    }

    /** 同期を反転している間、スキャナーの検索語が変わったら EMI の検索欄へ写す(描画のたびに見る。比べるのは文字だけ)。 */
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
        if (TerminalSearchSyncToggle.inverted(SearchFeatures.RFT_SEARCH_SYNC_TOGGLE)
                && EmiBridge.searchField() != null) {
            EmiBridge.setSearchText(value);
        }
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.RFT_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.RFT_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.RFT_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        if (!(screen instanceof GuiStorageScanner gui)) {
            boxScreen = null;
            box = null;
            return null;
        }
        TextField text = textField(gui);
        if (text == null || gui.getWindow() == null) {
            return null;
        }
        Box current = box;
        if (current == null || boxScreen != screen || current.text != text) {
            current = new Box(gui.getWindow(), text);
            box = current;
            boxScreen = screen;
        }
        current.locate();
        return current;
    }

    private static TextField textField(GuiStorageScanner gui) {
        try {
            if (searchField == null) {
                Field f = GuiStorageScanner.class.getDeclaredField(SEARCH_FIELD);
                f.setAccessible(true);
                searchField = f;
            }
            return (TextField) searchField.get(gui);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("スキャナーの検索欄を読めない", e);
        }
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。RFTools Storage 6.0.5 / McJtyLib 9.0.22: 欄(この Mod の代わりの欄)は McJtyLib の TextField の当たりと同じ。TextField
     * は当たりの右と下の 1 つ内側までに枠を描く(RenderHelper.drawThickBeveledBox に端を含めて渡す)。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x, y, w - 1, h - 1);
    }

    @Override
    public void apply(Screen screen, EditBox field, String text) {
        field.setValue(text);
    }

    @Override
    public String hoveredListText(AbstractContainerScreen<?> screen, boolean modId) {
        if (!(screen instanceof GuiStorageScanner gui) || gui.getWindow() == null) {
            return null;
        }
        double[] mouse = SearchKeys.mouse();
        Widget<?> under = gui.getWindow().getWidgetAtPosition(mouse[0], mouse[1]);
        if (!(under instanceof BlockRender render)) {
            return null;
        }
        // 品を描く部品の上だが品が無い・語を作れない: 何もしない(EMI の一覧の品の問い合わせへ落とさない)
        String text = render.getRenderItem() instanceof ItemStack stack && !stack.isEmpty()
                ? SearchText.of(stack, modId) : null;
        return text == null ? "" : text;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        // スキャナーの画面には EMI との同期の設定が無い
        return false;
    }

    /**
     * mcjtylib の検索欄を、共通の部品から {@link EditBox} として扱わせる箱。読み書きと focus は mcjtylib の欄へ渡し、位置は
     * {@link #locate} で mcjtylib の部品の木から写す(箱そのものは描かず、画面の部品にも入れない)。
     */
    static final class Box extends EditBox {
        private final Window window;
        final TextField text;

        Box(Window window, TextField text) {
            super(Minecraft.getInstance().font, 0, 0, 0, 0, Component.empty());
            this.window = window;
            this.text = text;
        }

        /** 欄の画面の座標を写す(部品の位置は親からの相対なので、窓の部品の木を上から辿って足す)。見つからなければ見えない扱い。 */
        void locate() {
            Rectangle at = absolute(window.getToplevel(), 0, 0);
            if (at == null) {
                visible = false;
                return;
            }
            visible = text.isVisible();
            setX(at.x);
            setY(at.y);
            setWidth(at.width);
            height = at.height;
        }

        private Rectangle absolute(Widget<?> widget, int dx, int dy) {
            if (widget == null) {
                return null;
            }
            Rectangle b = widget.getBounds();
            if (b == null) {
                return null;
            }
            if (widget == text) {
                return new Rectangle(dx + b.x, dy + b.y, b.width, b.height);
            }
            if (widget instanceof AbstractContainerWidget<?> container) {
                for (Widget<?> child : container.getChildren()) {
                    Rectangle found = absolute(child, dx + b.x, dy + b.y);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        @Override
        public String getValue() {
            String value = text.getText();
            return value == null ? "" : value;
        }

        @Override
        public void setValue(String value) {
            text.text(value);
        }

        @Override
        public void moveCursorToEnd(boolean select) {
            // mcjtylib の欄の入力位置は、次に打ったときに欄が合わせる
        }

        @Override
        public boolean isFocused() {
            return window.getTextFocus() == text;
        }

        @Override
        public void setFocused(boolean focused) {
            if (focused) {
                window.setTextFocus(text);
            } else if (window.getTextFocus() == text) {
                window.setTextFocus(null);
            }
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return visible && mouseX >= getX() && mouseX < getX() + getWidth() && mouseY >= getY()
                    && mouseY < getY() + getHeight();
        }
    }
}
