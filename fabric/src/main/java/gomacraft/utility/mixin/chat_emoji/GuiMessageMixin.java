package gomacraft.utility.mixin.chat_emoji;

import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.emoji.client.EmojiClient;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 発言を画面の行に分ける所で、分ける文の {@code :名前:} を絵に替える(覚えている発言そのものは替えない)。
 */
@Mixin(GuiMessage.class)
public abstract class GuiMessageMixin {
    @Group(name = "gomacraft_utility$chat_emoji$split_lines", min = 1)
    @ModifyArg(
            method = "splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents("
                            + "Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)"
                            + "Ljava/util/List;"),
            index = 0,
            require = 0)
    private FormattedText gomacraftUtility$withEmojis(FormattedText message) {
        return Features.guard(EmojiFeatures.CHAT, () -> EmojiClient.withEmojis(message), message);
    }
}
