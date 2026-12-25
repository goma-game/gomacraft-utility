package gomacraft.utility.screenshot.client;

import com.hrznstudio.emojiful.Constants;
import com.hrznstudio.emojiful.gui.EmojiSelectionGui;
import com.hrznstudio.emojiful.gui.EmojiSuggestionHelper;
import com.hrznstudio.emojiful.platform.Services;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

/**
 * Emojiful の選び口と補完を、コメントの欄で使う。
 *
 * <p>Emojiful の 2 つの部品は、チャットの画面を受け取り、その大きさと入力の欄だけを見る。だから、画面には出さない
 * チャットの画面({@link Host})に、こちらの欄と、欄の右上に開くような大きさを持たせて渡す。欄の中の {@code :name:} を絵に
 * するのは、Emojiful が文字の描き方に掛けている処理で、こちらは何もしない。
 *
 * <p>⚠ Emojiful の中が例外を投げたら、選び口だけを外す(投稿は続けられる)。
 */
final class EmojifulPicker implements EmojiPicker {
    /** 補い終えた形。補完の一覧は出たままになるので、このときの Enter は投稿に渡す。 */
    private static final Pattern DONE = Pattern.compile("(?:^|.*\\s):[^\\s:]+:$");

    private static final class Host extends ChatScreen {
        Host(EditBox box, int width, int height) {
            super("");
            this.input = box;
            this.width = width;
            this.height = height;
        }
    }

    private EditBox box;
    private Host host;
    private int buttonX;
    private EmojiSelectionGui selection;
    private EmojiSuggestionHelper completion;
    private boolean open;
    private boolean broken;

    /** Emojiful が絵文字を読めていて、設定で選び口を切っていないか。 */
    static boolean usable() {
        return !Constants.error && Services.CONFIG.showEmojiSelector();
    }

    private boolean guard(BooleanSupplier body) {
        if (broken) {
            return false;
        }
        try {
            return body.getAsBoolean();
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            open = false;
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID).warn(
                    "gomacraft_utility: Emojiful の選び口を使えないので、コメントの欄から外す: {}", FeatureRegistry.describe(e));
            return false;
        }
    }

    @Override
    public void attach(EditBox target, int button) {
        box = target;
        buttonX = button;
        boolean reopen = open;
        open = false;
        guard(() -> {
            // Emojiful は、一覧を開く印(12x12)を「幅 - 14」「高さ - 12」に、一覧の右端を「幅 - 10」、下端を「高さ - 16」に置く。
            // 印がボタンの中に、一覧が欄の上に来るようにする
            host = new Host(target, button + 18, target.getY() + 15);
            selection = new EmojiSelectionGui(host);
            completion = Services.CONFIG.showEmojiAutocomplete() ? new EmojiSuggestionHelper(host) : null;
            return true;
        });
        if (reopen) {
            toggle();
        }
    }

    @Override
    public void toggle() {
        guard(() -> {
            selection.toggleSelectionArea();
            open = !open;
            if (!open) {
                // 閉じた一覧の検索欄に焦点が残ると、打った字がそちらへ入る
                selection.getFieldWidget().setFocused(false);
            }
            return true;
        });
    }

    @Override
    public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        // 補完の一覧の横の位置は、カーソルの前の文の幅で決まる。長い文は欄の中で流れるので、見えている分に直す
        int before = font.width(box.getValue().substring(0, box.getCursorPosition()));
        graphics.pose().pushPose();
        graphics.pose().translate(box.getX() + 4 + Math.min(before, box.getInnerWidth()) - before, 0, 200);
        guard(() -> {
            if (completion != null) {
                completion.render(graphics);
            }
            return true;
        });
        graphics.pose().popPose();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        if (open) {
            // Emojiful の一覧の地は半分透けるので、画像の上でも見えるように下に敷く(大きさは Emojiful の一覧と同じ)
            graphics.fill(host.width - 146, host.height - 130, host.width - 10, host.height - 16, 0xD0101010);
            // Emojiful は、開くたびに違う絵文字を「開く印」としてボタンの上に描く。ボタンの絵はこちらで描くので、一覧の
            // 下端で切って見せない(閉じている間は、描くのがその印だけなので呼ばない)
            graphics.enableScissor(0, 0, graphics.guiWidth(), host.height - 15);
            guard(() -> {
                selection.mouseMoved(mouseX, mouseY);
                selection.render(graphics);
                return true;
            });
            graphics.disableScissor();
        }
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (!open) {
            return false;
        }
        boolean above = y < box.getY();
        // 欄より下は渡さない(Emojiful は、欄の右の角も「一覧を開く印」として受ける)
        if (above && guard(() -> selection.mouseClicked(x, y, button))) {
            return true;
        }
        // 開くボタンの上なら、閉じるのはそのボタンに任せる(ここで閉じると、ボタンが開き直す)
        boolean toggles = !above && y < box.getY() + box.getHeight() && x >= buttonX && x < buttonX + 20;
        if (open && !toggles) {
            toggle();
        }
        return above;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return open && guard(() -> selection.mouseScrolled(x, y, scrollX, scrollY));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (open && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            toggle();
            return true;
        }
        boolean wasOpen = open;
        if (open && guard(() -> selection.keyPressed(keyCode, scanCode, modifiers))) {
            return true;
        }
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && open && guard(() -> selection.getFieldWidget().isFocused())) {
            // 検索の Enter で投稿しない
            return true;
        }
        if (enter && wasOpen && broken) {
            // この Enter で選び口が外れた。検索のつもりの Enter かもしれないので、投稿しない(次からは投稿になる)
            return true;
        }
        if (completion == null || !box.isFocused() || (enter && DONE.matcher(box.getValue()).matches())) {
            return false;
        }
        return guard(() -> completion.keyPressed(keyCode, scanCode, modifiers));
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return open && guard(() -> selection.charTyped(codePoint, modifiers));
    }
}
