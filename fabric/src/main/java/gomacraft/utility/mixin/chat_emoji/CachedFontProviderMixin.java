package gomacraft.utility.mixin.chat_emoji;

import gomacraft.utility.emoji.client.EmojiGlyphs;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 書体から字の絵を引く所で、絵文字の書体({@link EmojiGlyphs.EmojiFont})に絵文字の絵を返す。
 *
 * <p>機能を止めているかは見ない: この書体を持つ行は、機能が動いている間にだけ作られる。止めた直後に残っている行を、
 * 分け直すまでの間に「無い字」の四角で出さない。
 */
@Mixin(targets = "net.minecraft.client.gui.font.FontManager$CachedFontProvider")
public abstract class CachedFontProviderMixin {
    @Group(name = "gomacraft_utility$chat_emoji$glyph_source", min = 1)
    @Inject(
            method = "getGlyphSource(Lnet/minecraft/network/chat/FontDescription;)"
                    + "Lnet/minecraft/client/gui/GlyphSource;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0)
    private void gomacraftUtility$emoji(FontDescription description, CallbackInfoReturnable<GlyphSource> cir) {
        if (description instanceof EmojiGlyphs.EmojiFont emoji) {
            cir.setReturnValue(EmojiGlyphs.source(emoji));
        }
    }
}
