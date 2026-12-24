package gomacraft.utility.screenshot.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.neoforged.fml.ModList;

/** コメントの欄に付ける、絵文字の選び口と補完。使える物が無ければ、確かめの画面は選び口を出さない。 */
interface EmojiPicker {
    /** 使える選び口。無ければ null。 */
    static EmojiPicker create() {
        try {
            return ModList.get().isLoaded("emojiful") && EmojifulPicker.usable() ? new EmojifulPicker() : null;
        } catch (LinkageError changed) {
            // Emojiful の形が変わった: 選び口を出さないだけにする(打ち込めば投稿はできる)
            return null;
        }
    }

    /** 欄と、その右に置く 20x20 のボタン(左端が {@code button})に結び付ける。一覧は欄の上に開く。 */
    void attach(EditBox box, int button);

    /** ボタンの中の印を、選び口の側が描くか。 */
    boolean drawsIcon();

    /** 一覧を開く・閉じる。 */
    void toggle();

    void render(GuiGraphics graphics, Font font, int mouseX, int mouseY);

    /** 一覧の外を押したら閉じる。欄より上で受けた押しは、ほかへ渡さない(真を返す)。 */
    boolean mouseClicked(double x, double y, int button);

    boolean mouseScrolled(double x, double y, double scrollX, double scrollY);

    boolean keyPressed(int keyCode, int scanCode, int modifiers);

    boolean charTyped(char codePoint, int modifiers);
}
