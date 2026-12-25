package gomacraft.utility.mixin.chat_emoji_input;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.emoji.EmojiLine;
import gomacraft.utility.emoji.client.EmojiInput;
import gomacraft.utility.emoji.client.ImblockerCaret;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 入力欄が文を描く所と測る所を、全部 {@link EmojiLine} に通す(#221)。1 つでも漏れると、絵と、カーソル・選択・クリックの場所が
 * ずれる。
 *
 * <p>カーソルの場所と、バニラの変換中の小窓の場所は、描いた列の幅から決まるので、当てなくてよい。
 * {@link EmojiInput.Box#gomacraftUtility$showEmojis} を呼んだ欄だけに効く(看板の名前や検索の欄は、バニラのまま)。
 */
@Mixin(EditBox.class)
public abstract class EditBoxMixin implements EmojiInput.Box {
    @Shadow
    @Final
    private Font font;
    @Shadow
    private String value;
    @Shadow
    private int displayPos;
    @Shadow
    private int cursorPos;
    @Shadow
    private int highlightPos;

    @Unique
    private EmojiInput gomacraftUtility$input;

    @Shadow
    public abstract int getInnerWidth();

    @Shadow
    private void scrollTo(int position) {
        throw new AssertionError();
    }

    @Override
    public void gomacraftUtility$showEmojis() {
        gomacraftUtility$input = new EmojiInput(font);
        // もう文が入っていれば(書きかけの続き)、出し始めは文字のままの幅で決まっている。絵での幅で決め直す
        displayPos = 0;
        scrollTo(cursorPos);
        ImblockerCaret.measureAgain();
    }

    @Override
    public int gomacraftUtility$caretX() {
        EmojiLine line = gomacraftUtility$line();
        return line == null ? -1 : Mth.ceil(line.width(displayPos, cursorPos));
    }

    @Unique
    private EmojiLine gomacraftUtility$line() {
        return gomacraftUtility$input == null ? null : gomacraftUtility$input.line(value, cursorPos, highlightPos);
    }

    /** 出し始めから、欄に入る所まで(描くとき)・押された所まで(クリックとドラッグ)。 */
    @Group(name = "gomacraft_utility$chat_emoji_input$fit", min = 2)
    @WrapOperation(
            method = {
                "extractWidgetRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
                "findClickedPositionInText(Lnet/minecraft/client/input/MouseButtonEvent;)I",
            },
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;"
                    + "plainSubstrByWidth(Ljava/lang/String;I)Ljava/lang/String;"),
            require = 0)
    private String gomacraftUtility$fit(Font font, String text, int width, Operation<String> original) {
        EmojiLine line = gomacraftUtility$line();
        String fit = line == null ? null : Features.guard(EmojiFeatures.INPUT,
                () -> value.substring(displayPos, line.fit(displayPos, width)), null);
        return fit != null ? fit : original.call(font, text, width);
    }

    /** 選んだ範囲の、カーソルでない方の端。 */
    @Group(name = "gomacraft_utility$chat_emoji_input$highlight", min = 1)
    @WrapOperation(
            method = "extractWidgetRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"),
            require = 0)
    private int gomacraftUtility$highlight(Font font, String text, Operation<Integer> original) {
        return gomacraftUtility$width(font, text, displayPos, original);
    }

    /** 候補の一覧を出す場所(コマンドの候補と、絵文字の名前の候補)。 */
    @Group(name = "gomacraft_utility$chat_emoji_input$screen_x", min = 1)
    @WrapOperation(
            method = "getScreenX(I)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"),
            require = 0)
    private int gomacraftUtility$screenX(Font font, String text, Operation<Integer> original) {
        return gomacraftUtility$width(font, text, 0, original);
    }

    @Unique
    private int gomacraftUtility$width(Font font, String text, int from, Operation<Integer> original) {
        EmojiLine line = gomacraftUtility$line();
        Integer width = line == null ? null : Features.guard(EmojiFeatures.INPUT,
                () -> Mth.ceil(line.width(from, from + text.length())), null);
        return width != null ? width : original.call(font, text);
    }

    /** 描く列。⚠ {@code addFormatter} は使わない: 先に返した 1 つだけが使われ、コマンドの色分けなどが消える。 */
    @Group(name = "gomacraft_utility$chat_emoji_input$draw", min = 2)
    @ModifyReturnValue(
            method = "applyFormat(Ljava/lang/String;I)Lnet/minecraft/util/FormattedCharSequence;",
            at = @At("RETURN"),
            require = 0)
    private FormattedCharSequence gomacraftUtility$draw(FormattedCharSequence drawn, String text, int offset) {
        EmojiLine line = gomacraftUtility$line();
        return line == null ? drawn : Features.guard(EmojiFeatures.INPUT,
                () -> EmojiInput.draw(line, drawn, offset, offset + text.length()), drawn);
    }

    /** 左右の移動と 1 字の削除は、絵文字 1 つをひとまとまりにする。 */
    @Group(name = "gomacraft_utility$chat_emoji_input$step", min = 1)
    @ModifyReturnValue(method = "getCursorPos(I)I", at = @At("RETURN"), require = 0)
    private int gomacraftUtility$step(int position, int direction) {
        EmojiLine line = gomacraftUtility$line();
        return line == null ? position : Features.guard(EmojiFeatures.INPUT, () -> line.snap(position, direction > 0),
                position);
    }

    /** 長い文の横のずれ。 */
    @Group(name = "gomacraft_utility$chat_emoji_input$scroll", min = 1)
    @Inject(method = "scrollTo(I)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void gomacraftUtility$scroll(int position, CallbackInfo ci) {
        EmojiLine line = gomacraftUtility$line();
        if (line != null && Features.guard(EmojiFeatures.INPUT,
                () -> displayPos = line.scroll(displayPos, position, getInnerWidth()))) {
            ci.cancel();
        }
    }
}
