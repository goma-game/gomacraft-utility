package gomacraft.utility.search.client;

import gomacraft.utility.Features;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * AE2 でない端末({@link SearchTerminal})の検索欄のダブルクリックで、端末そのものの「EMI と同期する」設定を、その場だけ
 * 反転する。AE2 の端末の {@code Ae2SearchSyncToggle} と同じ振る舞い(#116): もう一度ダブルクリックするまで、端末を
 * 閉じても保つ(ゲームを閉じれば戻る。端末の設定は変えない —— 反転は、端末が設定を読むところで mixin が読み替える)。
 * 反転して同期が入になったときだけ、検索欄の下に「EMI と同期」と少しの間だけ出す。反転しているあいだは検索欄を青で縁取る。
 *
 * <p>反転の印は端末の種類ごとに持つ(AE2 の端末の印とも別。端末ごとに同期の設定の置き場が違うので)。
 */
final class TerminalSearchSyncToggle {
    private static final long DOUBLE_CLICK_MS = 300;
    private static final long NOTICE_MS = 1500;
    /** 反転しているあいだの縁の色(青。AE2 の端末と同じ)。 */
    private static final int OUTLINE = 0xFF3C8CFF;

    private static final Map<String, TerminalSearchSyncToggle> BY_FEATURE = new ConcurrentHashMap<>();

    private final SearchTerminal terminal;
    private volatile boolean inverted;
    private long lastClick;
    private Component notice;
    private long noticeUntil;

    private TerminalSearchSyncToggle(SearchTerminal terminal) {
        this.terminal = terminal;
    }

    static void init(SearchTerminal terminal) {
        String feature = terminal.syncFeature();
        TerminalSearchSyncToggle toggle = new TerminalSearchSyncToggle(terminal);
        BY_FEATURE.put(feature, toggle);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonPressed.Pre.class,
                event -> Features.guard(feature, () -> toggle.onClick(event)));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class,
                event -> Features.guard(feature, () -> toggle.onRender(event)));
        Features.registry().onActiveChange(feature, active -> {
            if (!active) {
                toggle.reset();
            }
        });
    }

    /** その機能の端末で、同期の設定を反転しているか(mixin が読む。機能が有効でなければ偽)。 */
    static boolean inverted(String feature) {
        TerminalSearchSyncToggle toggle = BY_FEATURE.get(feature);
        return toggle != null && toggle.inverted && Features.registry().isOn(feature);
    }

    private void reset() {
        inverted = false;
        lastClick = 0;
        notice = null;
        noticeUntil = 0;
    }

    private void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }
        EditBox field = terminal.field(event.getScreen());
        if (field == null || !field.isVisible() || !field.isMouseOver(event.getMouseX(), event.getMouseY())
                || terminal.covered(event.getScreen(), event.getMouseX(), event.getMouseY())) {
            lastClick = 0;
            return;
        }
        long now = Util.getMillis();
        if (lastClick != 0 && now - lastClick <= DOUBLE_CLICK_MS) {
            lastClick = 0;
            inverted = !inverted;
            // 端末が今使う値(設定の値を、反転の印で読み替えたもの)。同期が入になったときだけ知らせる
            boolean synced = terminal.nativeSynced(event.getScreen()) != inverted;
            notice = synced ? Component.translatable("gomacraft_utility.search_sync.on") : null;
            noticeUntil = now + NOTICE_MS;
            return;
        }
        lastClick = now;
    }

    /** 反転しているあいだは検索欄を縁取り、反転した直後の知らせを検索欄の下に少しの間だけ出す。 */
    private void onRender(ScreenEvent.Render.Post event) {
        EditBox field = terminal.field(event.getScreen());
        if (field == null || !field.isVisible()) {
            return;
        }
        var g = event.getGuiGraphics();
        if (inverted) {
            g.renderOutline(field.getX() - 1, field.getY() - 1, field.getWidth() + 2, field.getHeight() + 2, OUTLINE);
        }
        Component text = notice;
        if (text == null || Util.getMillis() > noticeUntil) {
            return;
        }
        var font = Minecraft.getInstance().font;
        int width = font.width(text);
        // 欄の下に出す。右の端は欄の右に揃え、画面からはみ出さない
        int screenWidth = event.getScreen().width;
        int x = Math.max(2, Math.min(field.getX() + field.getWidth() - width, screenWidth - width - 2));
        int y = field.getY() + field.getHeight() + 3;
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        g.fill(x - 2, y - 2, x + width + 2, y + 10, 0xE0101010);
        g.drawString(font, text, x, y, 0xFF8CC0FF, false);
        g.pose().popPose();
    }
}
