package gomacraft.utility.search.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/**
 * 検索欄の同期の反転の縁と知らせを、AE2 の端末とほかの端末で同じ基準で描く。基準は「検索欄の見えている枠
 * ({@link SearchTerminal#frame}。AE2 は欄が自分で描く枠)の 1 つ外に縁、枠の下に知らせ」。
 */
final class SearchFrame {
    private SearchFrame() {
    }

    /** 見えている枠の 1 つ外を縁取る。 */
    static void outline(GuiGraphics g, Rect2i frame, int color) {
        g.renderOutline(frame.getX() - 1, frame.getY() - 1, frame.getWidth() + 2, frame.getHeight() + 2, color);
    }

    /** 枠の下に知らせを出す。右の端は枠の右に揃え、画面からはみ出さない。 */
    static void notice(GuiGraphics g, Rect2i frame, Component text, int screenWidth) {
        var font = Minecraft.getInstance().font;
        int width = font.width(text);
        int x = Math.max(2, Math.min(frame.getX() + frame.getWidth() - width, screenWidth - width - 2));
        int y = frame.getY() + frame.getHeight() + 3;
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        g.fill(x - 2, y - 2, x + width + 2, y + 10, 0xE0101010);
        g.drawString(font, text, x, y, 0xFF8CC0FF, false);
        g.pose().popPose();
    }
}
