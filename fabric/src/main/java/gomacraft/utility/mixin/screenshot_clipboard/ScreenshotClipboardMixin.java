package gomacraft.utility.mixin.screenshot_clipboard;

import gomacraft.utility.Features;
import gomacraft.utility.features.screenshot_clipboard.ScreenshotClipboard;
import gomacraft.utility.screenshot.client.ScreenshotToClipboard;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 撮ったときの知らせの受け手を包む。当て先は {@code screenshot_share.ScreenshotMixin} と同じ所(どちらが外側でも、受け手に届く
 * 知らせは同じ)。
 */
@Mixin(Screenshot.class)
public abstract class ScreenshotClipboardMixin {
    @Group(name = "gomacraft_utility$screenshot_clipboard$grab", min = 1)
    @ModifyVariable(
            method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;"
                    + "ILjava/util/function/Consumer;)V",
            at = @At("HEAD"),
            argsOnly = true,
            require = 0)
    private static Consumer<Component> gomacraftUtility$copySaved(Consumer<Component> messageConsumer) {
        return Features.guard(ScreenshotClipboard.ID, () -> ScreenshotToClipboard.wrap(messageConsumer), messageConsumer);
    }
}
