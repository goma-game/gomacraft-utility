package gomacraft.utility.search.client;

import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.search.SearchFeatures;
import java.util.List;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.cyclops.integratedterminals.api.terminalstorage.ITerminalStorageSlot;
import org.cyclops.integratedterminals.api.terminalstorage.ITerminalStorageTabClient;
import org.cyclops.integratedterminals.client.gui.container.ContainerScreenTerminalStorage;
import org.cyclops.integratedterminals.core.terminalstorage.slot.TerminalStorageSlotIngredient;
import org.cyclops.integratedterminalscompat.modcompat.common.button.TerminalButtonItemStackCraftingGridSearchSync;

/**
 * Integrated Terminals のストレージターミナル({@code ContainerScreenTerminalStorage})の検索の機能(#116。
 * Integrated Terminals 1.11.1 の jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄は public の {@code getFieldSearch()}。値を入れただけでは一覧が絞られない(絞るのは打った文字の出来事)ので、
 *       選んだタブの {@code setInstanceFilter} も呼ぶ(Integrated Terminals の EMI 連携が EMI の語を写すときと同じ形)。</li>
 *   <li>「EMI と同期」は Integrated Terminals そのものの設定(タブの横の同期のボタン。端末の状態に持つ)。入なら、
 *       端末の検索語を EMI へ写し、EMI の検索欄で打った語を端末へ写す(両向き)。同期の一時反転は、Integrated Terminals の
 *       EMI 連携が設定を読むところだけで読み替える(反転して入にしたときも、同じ両向きの同期になる)。</li>
 * </ul>
 */
public final class ItSearchTerminal implements SearchTerminal {
    static final ItSearchTerminal INSTANCE = new ItSearchTerminal();

    private ItSearchTerminal() {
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

    /** Integrated Terminals の EMI 連携が読む「同期するか」(mixin が、設定の値をこれで読み替える)。 */
    public static boolean synced(boolean configured) {
        return configured != TerminalSearchSyncToggle.inverted(SearchFeatures.IT_SEARCH_SYNC_TOGGLE);
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.IT_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.IT_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.IT_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        return screen instanceof ContainerScreenTerminalStorage<?, ?> terminal ? terminal.getFieldSearch() : null;
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。Integrated Terminals 1.11.1: 欄は画面の左上から (103, 27)、幅は検索の幅 - 10・高さ 20、枠無し。見えている枠は
     * part_terminal_storage.png のタブの背景の検索の帯(画面の左上から (102, 25)、幅は検索の幅 + 1・高さ 12)。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x - 1, y - 2, w + 11, 12);
    }

    @Override
    public void apply(Screen screen, EditBox field, String text) {
        field.setValue(text);
        field.moveCursorToEnd(false);
        if (screen instanceof ContainerScreenTerminalStorage<?, ?> terminal) {
            int channel = terminal.getMenu().getSelectedChannel();
            terminal.getSelectedClientTab().ifPresent(tab -> tab.setInstanceFilter(channel, text));
        }
    }

    @Override
    public String hoveredListText(AbstractContainerScreen<?> screen, boolean modId) {
        if (!(screen instanceof ContainerScreenTerminalStorage<?, ?> terminal)) {
            return null;
        }
        double[] mouse = SearchKeys.mouse();
        int index = terminal.getStorageSlotIndexAtPosition(mouse[0], mouse[1]);
        if (index < 0) {
            return null;
        }
        ITerminalStorageTabClient<?> tab = terminal.getSelectedClientTab().orElse(null);
        if (tab == null) {
            return null;
        }
        List<? extends ITerminalStorageSlot> slots = tab.getSlots(terminal.getMenu().getSelectedChannel(), index, 1);
        // 一覧の枠の上で語を作れない(空いた枠・品でも液体でもない —— エネルギーなど)なら、空の文字で「何もしない」
        String text = null;
        if (!slots.isEmpty() && slots.get(0) instanceof TerminalStorageSlotIngredient<?, ?> slot) {
            Object instance = slot.getInstance();
            if (instance instanceof ItemStack stack) {
                text = SearchText.of(stack, modId);
            } else if (instance instanceof FluidStack stack) {
                text = SearchText.of(stack, modId);
            }
        }
        return text == null ? "" : text;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        return screen instanceof ContainerScreenTerminalStorage<?, ?> terminal
                && terminal.getSelectedClientTab()
                        .map(TerminalButtonItemStackCraftingGridSearchSync::isSearchSynced).orElse(false);
    }
}
