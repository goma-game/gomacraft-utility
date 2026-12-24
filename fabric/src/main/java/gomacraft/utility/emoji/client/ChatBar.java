package gomacraft.utility.emoji.client;

import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

/**
 * チャットの入力欄の右のアイコンと、選び口・候補({@link EmojiPicker})。
 *
 * <p>Fabric API の画面の event だけでつなぐ(チャットの画面に mixin を当てない)。アイコンはボタンの部品にしない
 * (押すと入力欄から焦点が移り、続けて打てなくなる)。
 */
final class ChatBar {
    private static final int ICON = 10;

    private ChatBar() {
    }

    static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof ChatScreen) {
                Features.guard(EmojiFeatures.CHAT, () -> attach(screen));
            }
        });
    }

    private static void attach(Screen screen) {
        EditBox input = Screens.getWidgets(screen).stream()
                .filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElse(null);
        EmojiPicker picker = input == null ? null : EmojiPicker.create();
        if (picker == null) {
            return;
        }
        int x = screen.width - ICON - 4;
        int y = screen.height - ICON - 3;
        input.setWidth(x - 2 - input.getX());
        picker.attach(input, screen.width - 2);

        ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) ->
                Features.guard(EmojiFeatures.CHAT, () -> {
                    drawIcon(graphics, picker, x, y, mouseX, mouseY);
                    picker.render(graphics, Screens.getFont(s), mouseX, mouseY);
                }));
        ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) ->
                !Features.guard(EmojiFeatures.CHAT, () -> {
                    boolean used = picker.keyPressed(event);
                    focus(s, picker);
                    return used;
                }, false));
        ScreenKeyboardEvents.allowCharType(screen).register((s, event) ->
                !Features.guard(EmojiFeatures.CHAT, () -> picker.charTyped(event), false));
        ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                !Features.guard(EmojiFeatures.CHAT, () -> {
                    boolean icon = over(x, y, event.x(), event.y());
                    if (icon) {
                        picker.toggle();
                    }
                    boolean used = icon || picker.mouseClicked(event, false);
                    focus(s, picker);
                    return used;
                }, false));
        ScreenMouseEvents.allowMouseScroll(screen).register((s, mouseX, mouseY, scrollX, scrollY) ->
                !Features.guard(EmojiFeatures.CHAT, () -> picker.mouseScrolled(mouseX, mouseY, scrollX, scrollY), false));
    }

    /** 画面の焦点を、字の入る欄に合わせる(変換の途中の字は、画面の焦点の部品に出る)。 */
    private static void focus(Screen screen, EmojiPicker picker) {
        if (screen.getFocused() != picker.focusedBox()) {
            screen.setFocused(picker.focusedBox());
        }
    }

    private static boolean over(int x, int y, double mouseX, double mouseY) {
        return mouseX >= x - 1 && mouseX < x + ICON + 1 && mouseY >= y - 1 && mouseY < y + ICON + 1;
    }

    private static void drawIcon(GuiGraphicsExtractor graphics, EmojiPicker picker, int x, int y, int mouseX, int mouseY) {
        boolean hovered = over(x, y, mouseX, mouseY);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EmojiPicker.ICON, x, y, ICON, ICON,
                hovered || picker.isOpen() ? 0xFFFFFFFF : 0xFFA0A0A0);
        if (hovered && !picker.isOpen()) {
            graphics.setTooltipForNextFrame(
                    Component.translatableWithFallback("gomacraft_utility.emoji.open", "Emoji"), mouseX, mouseY);
        }
    }
}
