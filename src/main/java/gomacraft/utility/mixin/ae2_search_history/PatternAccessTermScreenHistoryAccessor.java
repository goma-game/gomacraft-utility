package gomacraft.utility.mixin.ae2_search_history;

import appeng.client.gui.me.patternaccess.PatternAccessTermScreen;
import appeng.client.gui.widgets.AETextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** パターンアクセスターミナルの検索欄(private)を読む。値を入れると、AE2 の responder が検索を走らせる。 */
@Mixin(PatternAccessTermScreen.class)
public interface PatternAccessTermScreenHistoryAccessor {
    @Accessor("searchField")
    AETextField gomacraftUtility$historyPatternSearchField();
}
