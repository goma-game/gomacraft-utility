package gomacraft.utility.mixin.chat_emoji;

import java.util.List;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** チャットの行を分け直した後に、さかのぼって読んでいた所へ戻すための口(バニラの分け直しは、いちばん下へ戻す)。 */
@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("chatScrollbarPos")
    int gomacraftUtility$scroll();

    /** 分けた後の行(新しいものが先)。 */
    @Accessor("trimmedMessages")
    List<GuiMessage.Line> gomacraftUtility$lines();
}
