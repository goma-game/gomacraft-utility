package gomacraft.utility.mixin.extendedae_terminal;

import appeng.client.gui.widgets.AETextField;
import com.glodblock.github.extendedae.client.gui.GuiExPatternTerminal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 拡張パターンアクセスターミナルの検索欄と、その右の検索の向き(入力・出力)のボタン(どちらも private)を読む。欄に値を
 * 入れると、ExtendedAE の responder が検索を走らせる。
 *
 * <p>AE2 の端末の検索語の履歴と F キーの機能が、この accessor で欄を引く(画面が accessor を持つか —— {@code instanceof} ——
 * で見分けるので、ExtendedAE の class を名前で持たない)。英語名の検索({@code extendedae_search})とは別の機能に置く:
 * 英語名の mixin が当て損ねて FAILED になっても、履歴と F キーは残る。
 */
@Mixin(GuiExPatternTerminal.class)
public interface GuiExPatternTerminalAccessor {
    @Accessor("searchField")
    AETextField gomacraftUtility$exSearchField();

    /** 検索の向きのボタン(履歴のウィンドウを、このボタンの右に置く)。 */
    @Accessor("searchMode")
    GuiExPatternTerminal.SearchButton gomacraftUtility$exSearchMode();
}
