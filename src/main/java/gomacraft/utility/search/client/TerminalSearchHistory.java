package gomacraft.utility.search.client;

import gomacraft.utility.Features;
import gomacraft.utility.search.HistoryLayout;
import gomacraft.utility.search.SearchHistorySettings;
import gomacraft.utility.settings.Settings;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

/**
 * AE2 でない端末({@link SearchTerminal})の検索欄の横に出す検索語の履歴(#116)。ウィンドウの形と操作は
 * {@link SearchHistoryOverlay}、帳は AE2 の端末と EMI の検索欄と同じ(どれもアイテムの名前の語 —— 端末をまたいで同じ語を
 * 引き直せる)。出す件数と持つ件数の設定も AE2 の端末の履歴と共通。
 */
final class TerminalSearchHistory {
    private static final Map<String, SearchHistoryOverlay> BY_FEATURE = new ConcurrentHashMap<>();

    private TerminalSearchHistory() {
    }

    static void init(SearchTerminal terminal) throws Exception {
        Settings.client().register(SearchHistorySettings.COLLAPSED_ROWS);
        Settings.client().register(SearchHistorySettings.VISIBLE_ROWS);
        Settings.client().register(SearchHistorySettings.KEEP);
        SearchHistoryOverlay.loadStore();
        SearchHistoryOverlay overlay = new SearchHistoryOverlay(terminal.historyFeature(), "", List.of(
                new SearchHistoryOverlay.Host() {
                    @Override
                    public EditBox field(Screen screen) {
                        return terminal.field(screen);
                    }

                    @Override
                    public void apply(Screen screen, EditBox field, String text) {
                        terminal.apply(screen, field, text);
                    }

                    @Override
                    public boolean focused(EditBox field) {
                        return terminal.historyFocused(field);
                    }

                    @Override
                    public HistoryLayout.Rect bounds(EditBox field) {
                        Rect2i frame = terminal.frame(field);
                        return new HistoryLayout.Rect(frame.getX(), frame.getY(), frame.getWidth(), frame.getHeight());
                    }

                    @Override
                    public boolean over(EditBox field, double mouseX, double mouseY) {
                        // 欄の active を見ない(Ars Nouveau の書見台の欄は active にしないまま入力させる)
                        return SearchTerminal.contains(terminal.frame(field), mouseX, mouseY);
                    }

                    @Override
                    public HistoryLayout.Mode mode() {
                        // AE2 の端末と同じ置き方(欄の左。狭ければ欄の上か端末の外へ倒す —— HistoryLayout)
                        return HistoryLayout.Mode.TERMINAL;
                    }
                }));
        overlay.register();
        BY_FEATURE.put(terminal.historyFeature(), overlay);
    }

    /** ほかの機能(F キー)が検索語を入れたときに記す。その端末の履歴の機能が切れていれば何もしない。 */
    static void recordFromOtherFeature(SearchTerminal terminal, String text) {
        Features.guard(terminal.historyFeature(), () -> {
            SearchHistoryOverlay overlay = BY_FEATURE.get(terminal.historyFeature());
            if (overlay != null) {
                overlay.record(text);
            }
        });
    }
}
