package gomacraft.utility.search.client;

import com.klikli_dev.occultism.api.common.data.StorageControllerGuiMode;
import com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase;
import com.klikli_dev.occultism.integration.jei.JeiSettings;
import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.mixin.occ_search_history.StorageControllerGuiHistoryAccessor;
import gomacraft.utility.mixin.occ_search_key.StorageControllerGuiKeyAccessor;
import gomacraft.utility.mixin.occ_search_sync_toggle.StorageControllerGuiSyncAccessor;
import gomacraft.utility.search.SearchFeatures;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Occultism の倉庫の端末({@code StorageControllerGuiBase}。ストレージ アクチュエーター・次元の倉庫の端末・携帯の端末)の
 * 検索の機能(#124。#116 の形。1.227.0 の jar で確かめた)。
 *
 * <ul>
 *   <li>検索欄は protected の欄で、画面の部品に入っていない(端末が自分で描き、キーと文字を渡す)。だから欄は accessor で
 *       引く。accessor は機能ごとに持ち(F キー・同期の反転・履歴)、当たっている方から引く(どれかを切って起動しても、
 *       ほかの機能が欄を引ける)。</li>
 *   <li>一覧の品の上かは、端末が描くたびに書く {@code stackUnderMouse}(一覧の品の上でなければ空)で見る。</li>
 *   <li>「EMI と同期」は Occultism そのものの手元の設定({@code JeiSettings#isJeiSearchSynced}。端末のボタンで切り替える)。
 *       入なら、端末を開いたときに EMI の検索語を端末の欄へ写し、欄に打つたびに欄の語を EMI へ写す。同期の一時反転は、
 *       その写すところだけで読み替える(設定は変えない)。</li>
 *   <li>欄に語を入れる({@link #apply})と、端末は次に描くときに一覧を絞り直す(検索語で覚えた絞り込みを語が変われば作り
 *       直す)。打ったときと違い EMI へは写らないので、同期が(反転の後で)入なら、ここで EMI へも入れる。</li>
 * </ul>
 */
public final class OccSearchTerminal implements SearchTerminal {
    static final OccSearchTerminal INSTANCE = new OccSearchTerminal();

    private OccSearchTerminal() {
    }

    public static void initKey(FeatureContext context) {
        TerminalSearchKey.init(context, INSTANCE);
    }

    public static void initSync(FeatureContext context) {
        TerminalSearchSyncToggle.init(INSTANCE);
    }

    public static void initHistory(FeatureContext context) throws Exception {
        TerminalSearchHistory.init(INSTANCE);
        // Occultism は画面のどのクリックでも、画面の出来事({@code ScreenEvent.MouseButtonPressed.Pre})で検索欄の focus を
        // 外す(1.227.0 の StorageControllerGuiBase#onScreenMouseClickedPre。欄の上なら、その後の mouseClicked が付け
        // 直す)。履歴のウィンドウは「欄で入力中」のときだけ出て、行のクリックも同じ出来事で受けるので、Occultism が先に
        // 呼ばれると行を押せない。だからクリックの出来事のいちばん先で、押す前に欄が入力中だったかを控え、同じ出来事の
        // 間は入力中と答える(いちばん後で控えを捨てる)
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ScreenEvent.MouseButtonPressed.Pre.class,
                event -> Features.guard(SearchFeatures.OCC_SEARCH_HISTORY, () -> {
                    EditBox field = INSTANCE.field(event.getScreen());
                    focusedAtPress = field != null && field.isFocused() ? field : null;
                }));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, ScreenEvent.MouseButtonPressed.Pre.class,
                event -> focusedAtPress = null);
    }

    /** 今のクリックの出来事の前に入力中だった検索欄(クリックの出来事の間だけ。主の糸だけが触る)。 */
    private static EditBox focusedAtPress;

    @Override
    public boolean typing(EditBox field) {
        return field.isFocused() || field == focusedAtPress;
    }

    /** 端末が写すところで読む同期の設定(mixin が、設定の値をこれで読み替える)。反転していなければ設定のまま。 */
    public static boolean synced(boolean configured) {
        return TerminalSearchSyncToggle.inverted(SearchFeatures.OCC_SEARCH_SYNC_TOGGLE) != configured;
    }

    @Override
    public String keyFeature() {
        return SearchFeatures.OCC_SEARCH_KEY;
    }

    @Override
    public String syncFeature() {
        return SearchFeatures.OCC_SEARCH_SYNC_TOGGLE;
    }

    @Override
    public String historyFeature() {
        return SearchFeatures.OCC_SEARCH_HISTORY;
    }

    @Override
    public EditBox field(Screen screen) {
        if (!(screen instanceof StorageControllerGuiBase<?>)) {
            return null;
        }
        // 当たっている accessor から引く(起動のときに切ってあった機能の accessor は当たっていない)
        if (screen instanceof StorageControllerGuiHistoryAccessor history) {
            return history.gomacraftUtility$historySearchBar();
        }
        if (screen instanceof StorageControllerGuiKeyAccessor key) {
            return key.gomacraftUtility$keySearchBar();
        }
        if (screen instanceof StorageControllerGuiSyncAccessor sync) {
            return sync.gomacraftUtility$syncSearchBar();
        }
        return null;
    }

    /**
     * 見えている枠({@link SearchTerminal#frame})。Occultism 1.227.0: 欄は画面の上の背景から (57, 7)、幅 90・高さ 9、枠無し。見えている枠は
     * storage_controller_top.png の (55, 5) から (144, 16) までの箱(欄の当たりの右の端は箱より 2 外に出る)。
     */
    @Override
    public Rect2i frame(EditBox field) {
        int x = field.getX();
        int y = field.getY();
        int w = field.getWidth();
        int h = field.getHeight();
        return new Rect2i(x - 2, y - 2, w, h + 3);
    }

    @Override
    public void apply(Screen screen, EditBox field, String text) {
        field.setValue(text);
        field.moveCursorToEnd(false);
        // 端末は打ったときだけ EMI へ写すので、同期が入ならここで写す(反転の後の値で見る)
        // (履歴の機能は EMI が無くても動くので、EMI の部品は EMI が在るときだけ呼ぶ)
        if (ModList.get().isLoaded("emi") && synced(JeiSettings.isJeiSearchSynced())) {
            EmiBridge.setSearchText(text);
        }
    }

    @Override
    public String hoveredListText(AbstractContainerScreen<?> screen, boolean modId) {
        if (!(screen instanceof StorageControllerGuiBase<?> gui) || !(screen instanceof StorageControllerGuiKeyAccessor key)
                || gui.guiMode != StorageControllerGuiMode.INVENTORY) {
            // 機械の一覧(AUTOCRAFTING)を見ている間は、品の欄を描かないので、控えの品は古い
            return null;
        }
        ItemStack stack = key.gomacraftUtility$stackUnderMouse();
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        String text = SearchText.of(stack, modId);
        return text == null ? "" : text;
    }

    @Override
    public boolean nativeSynced(Screen screen) {
        return JeiSettings.isJeiSearchSynced();
    }
}
