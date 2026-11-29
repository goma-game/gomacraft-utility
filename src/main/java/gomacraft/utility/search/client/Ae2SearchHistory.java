package gomacraft.utility.search.client;

import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.widgets.AETextField;
import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.mixin.ae2_search_history.MEStorageScreenHistoryAccessor;
import gomacraft.utility.mixin.ae2_search_history.PatternAccessTermScreenHistoryAccessor;
import gomacraft.utility.mixin.extendedae_terminal.GuiExPatternTerminalAccessor;
import gomacraft.utility.search.HistoryLayout;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.SearchHistorySettings;
import gomacraft.utility.settings.Settings;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * AE2 の端末の検索語の履歴。ウィンドウの形と操作は {@link SearchHistoryOverlay}(コンパスと共通)。
 *
 * <ul>
 *   <li>出す端末は、AE2 の端末({@code MEStorageScreen}。パターンエンコーディングターミナルを含む)・パターンアクセス
 *       ターミナル・ExtendedAE の拡張パターンアクセスターミナル。どの端末も同じ帳を使う(どれもアイテムの名前の語で、
 *       EMI の検索欄の語とも同じ帳 —— 端末をまたいで同じ語を引き直せる)。</li>
 *   <li>出す件数(空のとき・広げたとき)と持つ件数は設定の画面({@code ClientSettings}。既定は 3・10・100)で変えられ、
 *       すぐ効く(持つ件数は次に記すときから)。コンパスの履歴も同じ値を使う。</li>
 *   <li>記すのは、ウィンドウの決まり(focus が外れたとき・Enter・欄の外を押したとき・閉じたとき —— {@code FocusRecorder})
 *       に加えて、F キーで送ったとき。</li>
 *   <li>EMI の検索欄の語も同じ帳に記す(AE2 と EMI の履歴を 1 つにする)。記すのは EMI の欄の履歴の機能
 *       ({@code emi_search_history})のウィンドウの決まり。その機能が切れているときだけ、ここが EMI の欄から focus が
 *       外れたのを見て記す({@link #watchEmi})。</li>
 *   <li>帳はプレイヤーの帳そのまま(前からの履歴を引き継ぐ)。</li>
 * </ul>
 */
public final class Ae2SearchHistory {
    private static SearchHistoryOverlay overlay;
    /** 前の tick に EMI の検索欄に focus があったか。 */
    private static boolean emiFocused;

    private Ae2SearchHistory() {
    }

    public static void init(FeatureContext context) throws Exception {
        Settings.client().register(SearchHistorySettings.COLLAPSED_ROWS);
        Settings.client().register(SearchHistorySettings.VISIBLE_ROWS);
        Settings.client().register(SearchHistorySettings.KEEP);
        SearchHistoryOverlay.loadStore();
        // 端末ごとに置き方を変える(欄の位置が違う)。帳は 1 つ(どの端末の語も、同じアイテムの名前の語なので混ぜてよい)
        overlay = new SearchHistoryOverlay(SearchFeatures.AE2_SEARCH_HISTORY, "", List.of(
                new TerminalHost(Ae2SearchHistory::storageField),
                new TerminalHost(Ae2SearchHistory::patternAccessField),
                new ExtendedPatternAccessHost()));
        overlay.register();
        if (ModList.get().isLoaded("emi")) {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> guard(Ae2SearchHistory::watchEmi));
        }
    }

    private static void guard(Runnable body) {
        Features.guard(SearchFeatures.AE2_SEARCH_HISTORY, body);
    }

    /** ほかの機能(F キー・EMI から写すキー)が検索語を入れたときに記す。履歴の機能が切れていれば何もしない。 */
    static void recordFromOtherFeature(String text) {
        guard(() -> {
            if (overlay != null) {
                overlay.record(text);
            }
        });
    }

    /** AE2 の端末の形(欄の左の見出しの所に出す)。 */
    private static class TerminalHost implements SearchHistoryOverlay.Host {
        private final Function<Screen, AETextField> lookup;

        TerminalHost(Function<Screen, AETextField> lookup) {
            this.lookup = lookup;
        }

        @Override
        public EditBox field(Screen screen) {
            return lookup.apply(screen);
        }

        @Override
        public void apply(Screen screen, EditBox field, String text) {
            Ae2Search.apply(field, text);
        }

        @Override
        public HistoryLayout.Mode mode() {
            return HistoryLayout.Mode.TERMINAL;
        }

        @Override
        public HistoryLayout.Rect bounds(EditBox field) {
            // AE2 の欄の見た目の枠(字の位置より 2 ずつ外。AETextField#getTooltipArea)
            Rect2i area = ((AETextField) field).getTooltipArea();
            return new HistoryLayout.Rect(area.getX(), area.getY(), area.getWidth(), area.getHeight());
        }
    }

    /**
     * 拡張パターンアクセスターミナルの形。欄は見出しの下の左の端にあり、左に見出しの空きが無い(AE2 の端末の形では左が狭くて
     * 欄の上か端末の左の外に倒れ、背の高い端末では小さい形と広げた形が別の所に出る)。欄の右の検索の向きのボタンのさらに右、
     * スクロールバーの手前までの見出しの空きに 1 行で出し、広げたらパターンの一覧の上へ下に伸ばす(AE2 の端末で、広げた形が
     * アイテムの欄に重なるのと同じ)。
     */
    private static final class ExtendedPatternAccessHost extends TerminalHost {
        /** 端末の左の端からスクロールバーの左の端まで(ExtendedAE の ex_pattern_access_terminal.json の scrollbar の left)。 */
        private static final int SCROLLBAR_LEFT = 175;

        ExtendedPatternAccessHost() {
            super(Ae2SearchHistory::extendedPatternAccessField);
        }

        @Override
        public HistoryLayout.Mode mode() {
            return HistoryLayout.Mode.RIGHT;
        }

        @Override
        public HistoryLayout.Rect bounds(EditBox field) {
            HistoryLayout.Rect area = super.bounds(field);
            // 欄と検索の向きのボタンを 1 つの枠と見る(ウィンドウをボタンの右に置き、ボタンに重ねない)
            Screen screen = net.minecraft.client.Minecraft.getInstance().screen;
            if (!(screen instanceof GuiExPatternTerminalAccessor accessor)) {
                return area;
            }
            var button = accessor.gomacraftUtility$exSearchMode();
            if (button == null || !button.visible) {
                return area;
            }
            int right = Math.max(area.right(), button.getX() + button.getWidth());
            int bottom = Math.max(area.bottom(), button.getY() + button.getHeight());
            int top = Math.min(area.y(), button.getY());
            return new HistoryLayout.Rect(area.x(), top, right - area.x(), bottom - top);
        }

        @Override
        public int sideRight(Screen screen) {
            return screen instanceof AbstractContainerScreen<?> container
                    ? container.getGuiLeft() + SCROLLBAR_LEFT - 1
                    : screen.width;
        }
    }

    private static AETextField storageField(Screen screen) {
        if (!(screen instanceof MEStorageScreen<?>)) {
            return null;
        }
        return ((MEStorageScreenHistoryAccessor) screen).gomacraftUtility$historySearchField();
    }

    private static AETextField patternAccessField(Screen screen) {
        return screen instanceof PatternAccessTermScreenHistoryAccessor accessor
                ? accessor.gomacraftUtility$historyPatternSearchField()
                : null;
    }

    /**
     * 拡張パターンアクセスターミナルの欄は、機能 {@code extendedae_terminal} の accessor で引く(その機能を設定の画面で
     * 止めたら、この端末では出さない —— isOn で問う。起動のときに切ってあれば accessor が当たっておらず、isOn も偽)。
     * 画面が accessor を持つか({@code instanceof})で見分けるので、ExtendedAE の class を名前で持たない。
     */
    private static AETextField extendedPatternAccessField(Screen screen) {
        return Features.registry().isOn(SearchFeatures.EXTENDEDAE_TERMINAL)
                && screen instanceof GuiExPatternTerminalAccessor accessor
                ? accessor.gomacraftUtility$exSearchField()
                : null;
    }

    /** EMI の欄の履歴の機能が切れているとき、EMI の検索欄から focus が外れたら、その語を記す(どの画面でも)。 */
    private static void watchEmi() {
        // EMI の検索欄の履歴の機能が有効なら、そちらのウィンドウが focus の見張りで記すので、ここは何もしない
        // (同じ帳へ 2 度記さない)。切れているときだけ、ここが EMI の欄の語を記す
        if (Features.registry().isOn(SearchFeatures.EMI_SEARCH_HISTORY)) {
            emiFocused = false;
            return;
        }
        boolean focused = EmiBridge.isSearchFocused();
        if (emiFocused && !focused && overlay != null) {
            overlay.record(EmiBridge.getSearchText());
        }
        emiFocused = focused;
    }
}
