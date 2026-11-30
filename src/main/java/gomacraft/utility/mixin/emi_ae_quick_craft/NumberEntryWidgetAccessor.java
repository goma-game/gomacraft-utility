package gomacraft.utility.mixin.emi_ae_quick_craft;

import appeng.client.gui.widgets.ConfirmableTextField;
import appeng.client.gui.widgets.NumberEntryWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** AE2 の数の入力欄の文字の欄(private)を読む。数の画面で止めるとき、すぐ打ち替えられるように焦点を置く。 */
@Mixin(NumberEntryWidget.class)
public interface NumberEntryWidgetAccessor {
    @Accessor("textField")
    ConfirmableTextField gomacraftUtility$textField();
}
