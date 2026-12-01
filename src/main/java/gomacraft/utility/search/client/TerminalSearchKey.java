package gomacraft.utility.search.client;

import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * AE2 でない端末({@link SearchTerminal})の検索のキー。AE2 の端末の F キー({@code Ae2SearchKey})と同じ振る舞い(#116)。
 *
 * <ul>
 *   <li>端末の一覧の品の上で F → その品の名前を <b>EMI の</b>検索欄へ。Alt + F なら {@code @<Mod の名前空間>}。</li>
 *   <li>端末の検索欄の上で F(入力中でないとき)→ 端末の検索語を EMI の検索欄へ。欄が空なら何もしない。</li>
 *   <li>持ち物の枠・EMI の一覧の品の上で F / Alt + F → 端末の検索欄へ名前 / {@code @<Mod の名前空間>}。</li>
 *   <li>EMI の検索欄の上で F(と、専用のキー。既定は割り当てなし)→ EMI の検索語を端末の検索欄へ。</li>
 * </ul>
 *
 * <p>文字を打っている最中(端末の検索欄が入力中・ほかの入力欄か EMI の検索欄に focus がある)は何もしない。端末の検索欄が
 * 入力中かは端末に問う({@link SearchTerminal#typing})。ふつうは欄の focus なので、開いたときに検索欄へ focus を置く設定の
 * 端末では、欄の外を押して focus を外すまで効かない(AE2 の端末の自動の focus と同じ)。Ars Nouveau の書見台は focus を
 * 欄に置いたまま、打ち始めるまでは入力中としない。
 * 送ったときは、続けて届くそのキーの文字を捨てる(どこかの入力欄に入らないように)。
 */
final class TerminalSearchKey {
    private final SearchTerminal terminal;
    private Screen swallowCharFor;
    private KeyMapping swallowKey;

    private TerminalSearchKey(SearchTerminal terminal) {
        this.terminal = terminal;
    }

    static void init(FeatureContext context, SearchTerminal terminal) {
        TerminalSearchKey key = new TerminalSearchKey(terminal);
        String feature = terminal.keyFeature();
        context.modBus().addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(feature, () -> SearchKeys.register(event)));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.KeyPressed.Pre.class,
                event -> Features.guard(feature, () -> key.onKey(event)));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.CharacterTyped.Pre.class,
                event -> Features.guard(feature, () -> key.onChar(event)));
    }

    private void onKey(ScreenEvent.KeyPressed.Pre event) {
        swallowCharFor = null;
        swallowKey = null;
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) {
            return;
        }
        EditBox field = terminal.field(screen);
        if (field == null) {
            return;
        }
        boolean fill = SearchKeys.pressed(SearchKeys.FILL, event);
        boolean copy = !fill && SearchKeys.pressed(SearchKeys.COPY_EMI, event);
        if ((!fill && !copy) || typing(screen, field)) {
            return;
        }
        double[] mouse = SearchKeys.mouse();
        if (fill && EmiBridge.isMouseOverSearch(mouse[0], mouse[1])) {
            // F を EMI の検索欄の上で押したら、EMI の検索語を端末の検索欄へ写す
            fill = false;
            copy = true;
        }
        boolean alt = (event.getModifiers() & GLFW.GLFW_MOD_ALT) != 0;
        String text;
        if (fill && !alt && field.isVisible() && SearchTerminal.contains(terminal.frame(field), mouse[0], mouse[1])
                && !terminal.covered(screen, mouse[0], mouse[1])) {
            // F を端末の検索欄の上で押したら、欄の語を EMI の検索欄へ入れる(EMI の検索欄の上の F の逆)。欄が空・EMI の
            // 検索欄が出ていないときは何もしない(キーも止めない)
            text = field.getValue();
            if (EmiBridge.searchField() == null || text == null || text.isBlank()) {
                return;
            }
            EmiBridge.setSearchText(text);
        } else if (fill) {
            text = terminal.hoveredListText(screen, alt);
            if (text != null) {
                if (text.isEmpty()) {
                    // 一覧の品の上だが語を作れない(EMI の一覧の品の問い合わせへは落とさない)
                    return;
                }
                // 端末で見つけた品のレシピを EMI で引く
                EmiBridge.setSearchText(text);
            } else {
                text = hoveredOtherText(screen, alt);
                if (text == null || text.isEmpty() || !field.isVisible()) {
                    return;
                }
                terminal.apply(screen, field, text);
            }
        } else {
            text = EmiBridge.getSearchText();
            if (text == null || text.isBlank() || !field.isVisible()) {
                return;
            }
            terminal.apply(screen, field, text);
        }
        TerminalSearchHistory.recordFromOtherFeature(terminal, text);
        swallowCharFor = screen;
        // 捨てる文字は、押したキーの文字(EMI の検索欄の上の F で写したときも F)
        swallowKey = SearchKeys.pressed(SearchKeys.FILL, event) ? SearchKeys.FILL : SearchKeys.COPY_EMI;
        event.setCanceled(true);
    }

    /** 持ち物の枠の品、無ければ EMI の一覧の品(端末の一覧の品は先に見てある)。 */
    private static String hoveredOtherText(AbstractContainerScreen<?> screen, boolean modId) {
        Slot slot = screen.getSlotUnderMouse();
        if (slot != null && slot.hasItem()) {
            return SearchText.of(slot.getItem(), modId);
        }
        return EmiBridge.hoveredSearchText(modId);
    }

    private void onChar(ScreenEvent.CharacterTyped.Pre event) {
        Screen screen = swallowCharFor;
        KeyMapping key = swallowKey;
        swallowCharFor = null;
        swallowKey = null;
        if (screen != null && key != null && screen == event.getScreen()
                && Character.toLowerCase(event.getCodePoint()) == Character.toLowerCase(SearchKeys.keyChar(key))) {
            event.setCanceled(true);
        }
    }

    private boolean typing(Screen screen, EditBox field) {
        // 端末の検索欄が入力中かは端末に問う(Ars Nouveau の書見台は、欄に focus を置いたまま入力中でないことがある)
        if (screen.getFocused() instanceof EditBox box && box != field && box.isFocused()) {
            return true;
        }
        if (terminal.typing(field)) {
            return true;
        }
        return EmiBridge.isSearchFocused();
    }
}
