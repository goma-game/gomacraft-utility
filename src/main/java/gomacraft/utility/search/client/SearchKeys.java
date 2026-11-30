package gomacraft.utility.search.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/**
 * 端末の検索のキー(AE2 の端末と、Refined Storage・Integrated Terminals・Ars Nouveau の端末で共通 —— #116)。
 * ⚠ AE2 のクラスを名前で持たない(AE2 の無い組でも、ほかの端末の F キーの機能がこのクラスを読む)。
 *
 * <p>登録はどの機能から呼ばれても 1 回だけ({@link #register})。どれか 1 つの端末の F キーの機能が有効なら、キーの設定の
 * 画面に出る(割り当ては全部の端末で共通)。キーの名前(訳のキー)は AE2 の機能だけだったころのまま(割り当てを変えた人の
 * 設定を保つ)。
 */
public final class SearchKeys {
    /** マウスの下の品の名前を検索欄へ(既定は F)。 */
    public static final KeyMapping FILL = new KeyMapping("key.gomacraft_utility.ae2_fill_search",
            KeyConflictContext.GUI, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.categories.gomacraft_utility");
    /** 既定は割り当てなし(F を EMI の検索欄の上で押せば写せる。別のキーで写したい人が割り当てる)。 */
    public static final KeyMapping COPY_EMI = new KeyMapping("key.gomacraft_utility.ae2_copy_emi_search",
            KeyConflictContext.GUI, InputConstants.UNKNOWN, "key.categories.gomacraft_utility");

    private static boolean registered;

    private SearchKeys() {
    }

    /** キーを登録する(同じ出来事で何度呼ばれても 1 回だけ —— 2 回登録すると、キーの設定の画面に 2 つ並ぶ)。 */
    static synchronized void register(RegisterKeyMappingsEvent event) {
        if (registered) {
            return;
        }
        registered = true;
        event.register(FILL);
        event.register(COPY_EMI);
    }

    /**
     * 割り当てのキーの一致。⚠ isActiveAndMatches は修飾キー「なし」の割り当てで修飾キーを押すと偽になる(Alt + F が
     * 届かない)ので、キーそのものを比べる。割り当てに修飾キー(Ctrl など)が付いていれば、それが押されているときだけ。
     */
    static boolean pressed(KeyMapping mapping, ScreenEvent.KeyPressed.Pre event) {
        if (mapping.isUnbound()
                || !mapping.getKey().equals(InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) {
            return false;
        }
        KeyModifier modifier = mapping.getKeyModifier();
        return matchesModifier(modifier, event.getModifiers(), modifier.isActive(KeyConflictContext.GUI));
    }

    /**
     * 修飾キーの一致判定。修飾キー「なし」の割り当てでは、{@code @modId} 検索用の Alt と無修飾のみを許可し、
     * Ctrl+F(EMI 検索欄フォーカス)・Shift+F・Super+F を横取りしない。
     */
    static boolean matchesModifier(KeyModifier binding, int pressedModifiers, boolean bindingActive) {
        if (binding == KeyModifier.NONE) {
            return (pressedModifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_SUPER)) == 0;
        }
        return bindingActive;
    }

    /** 割り当てたキーの文字(F なら 'f')。文字の無いキーなら 0。 */
    static char keyChar(KeyMapping key) {
        String name = key.getKey().getDisplayName().getString();
        return name.length() == 1 ? name.charAt(0) : 0;
    }

    /** 今のマウスの位置(画面の座標)。 */
    static double[] mouse() {
        Minecraft minecraft = Minecraft.getInstance();
        var window = minecraft.getWindow();
        double x = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double y = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        return new double[] {x, y};
    }
}
