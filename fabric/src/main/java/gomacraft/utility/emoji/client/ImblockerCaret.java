package gomacraft.utility.emoji.client;

import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import io.github.reserveword.imblocker.common.IMManager;

/**
 * IMBlocker に、変換中の小窓の場所を測り直させる。IMBlocker は、文・カーソル・出し始めが変わったときだけ測るので、欄の文を絵に
 * 替えただけでは、文字のままの幅で測った場所が残る(書きかけの文が入った欄を開いた直後)。
 */
public final class ImblockerCaret {
    private ImblockerCaret() {
    }

    /** IMBlocker が無ければ何もしない(機能が有効にならない)。 */
    public static void measureAgain() {
        // ⚠ メソッド参照にしない: IMBlocker の無い所で、作るときにクラスを探しに行く
        Features.guard(EmojiFeatures.INPUT_IMBLOCKER, () -> IMManager.updateCaretPosition());
    }
}
