package gomacraft.utility.mixin.chat_emoji;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.PreeditEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 日本語などの変換の途中かを見るための口(途中の字の知らせは、終わると null になる)。 */
@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerAccessor {
    @Accessor("lastPreeditEvent")
    PreeditEvent gomacraftUtility$lastPreedit();
}
