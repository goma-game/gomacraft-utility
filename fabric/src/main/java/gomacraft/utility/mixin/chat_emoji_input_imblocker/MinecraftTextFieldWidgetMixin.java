package gomacraft.utility.mixin.chat_emoji_input_imblocker;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.emoji.client.EmojiInput;
import io.github.reserveword.imblocker.common.gui.mc.MinecraftTextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * IMBlocker は、日本語の変換中の小窓の場所を、入力欄の素の文の幅から自分で決める。絵文字を絵にした欄では、絵での幅を渡す。
 */
@Mixin(value = MinecraftTextFieldWidget.class, remap = false)
public interface MinecraftTextFieldWidgetMixin {
    @Group(name = "gomacraft_utility$chat_emoji_input_imblocker$caret", min = 1)
    @WrapOperation(
            method = "getCaretPos()Lio/github/reserveword/imblocker/common/gui/Point;",
            at = @At(value = "INVOKE", target = "Lio/github/reserveword/imblocker/common/MinecraftClientUtil;"
                    + "getStringWidth(Ljava/lang/String;)I"),
            require = 0)
    private int gomacraftUtility$caret(String text, Operation<Integer> original) {
        int width = this instanceof EmojiInput.Box box
                ? Features.guard(EmojiFeatures.INPUT_IMBLOCKER, box::gomacraftUtility$caretX, -1) : -1;
        return width >= 0 ? width : original.call(text);
    }
}
