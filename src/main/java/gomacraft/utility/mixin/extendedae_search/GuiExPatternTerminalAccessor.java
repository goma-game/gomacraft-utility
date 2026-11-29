package gomacraft.utility.mixin.extendedae_search;

import appeng.client.gui.widgets.AETextField;
import com.glodblock.github.extendedae.client.gui.GuiExPatternTerminal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 拡張パターンアクセスターミナルの検索欄と、その右の検索の向き(入力・出力)のボタン(どちらも private)を読む。欄に値を
 * 入れると、ExtendedAE の responder が検索を走らせる。
 *
 * <p>AE2 の端末の検索語の履歴と F キーの機能も、この accessor で欄を引く(画面が accessor を持つか —— {@code instanceof} ——
 * で見分けるので、ExtendedAE の class を名前で持たない)。この機能が起動のときに有効でなければ、拡張パターンアクセスターミナル
 * では、それらも出ない。
 */
@Mixin(GuiExPatternTerminal.class)
public interface GuiExPatternTerminalAccessor {
    @Accessor("searchField")
    AETextField gomacraftUtility$exSearchField();

    /** 検索の向きのボタン(履歴のウィンドウを、このボタンの右に置く)。 */
    @Accessor("searchMode")
    GuiExPatternTerminal.SearchButton gomacraftUtility$exSearchMode();
}
