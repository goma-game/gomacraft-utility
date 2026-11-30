package gomacraft.utility.emiae.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/**
 * EMI の一覧から取り出す・作る操作のキー(AE2 の {@code emi_ae_quick_craft}・Refined Storage の {@code emi_rs_quick_craft}・
 * Integrated Terminals の {@code emi_it_quick_craft}・Ars Nouveau の {@code emi_ars_quick_take}・Mekanism の QIO の
 * {@code emi_qio_quick_take}・Occultism の {@code emi_occ_quick_take}・Create の {@code emi_create_order} で共有する
 * —— #89)。どの Mod のクラスにも依らない。
 *
 * <p>共有するのは、同じ操作に 2 つのキーがあると、操作の設定に「重なり」の印が出て、割り当て直しも 2 回要るため。どれが
 * 動くかは、開いている端末で決まる(AE2 の端末なら AE2、Refined Storage の格子なら Refined Storage、Integrated Terminals の端末なら Integrated Terminals)。キーの名前は前のまま
 * (割り当て直した人の設定を残す)。
 */
public final class QuickCraftKeys {
    /** 取り出す・作る(既定は Alt + 左クリック)。 */
    public static final KeyMapping KEY = new KeyMapping("key.gomacraft_utility.ae_quick_craft",
            KeyConflictContext.GUI, KeyModifier.ALT, InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_LEFT,
            "key.categories.gomacraft_utility");
    /** 数を決めて作る(既定は中クリック。AE2 の端末の中クリックと同じ)。 */
    public static final KeyMapping AMOUNT_KEY = new KeyMapping("key.gomacraft_utility.ae_craft_amount",
            KeyConflictContext.GUI, KeyModifier.NONE, InputConstants.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE,
            "key.categories.gomacraft_utility");

    /** 登録した event(同じ event で 2 回登録しない。2 つの機能のどちらが先に呼んでもよい)。 */
    private static RegisterKeyMappingsEvent registeredIn;

    private QuickCraftKeys() {
    }

    public static synchronized void register(RegisterKeyMappingsEvent event) {
        if (registeredIn == event) {
            return;
        }
        registeredIn = event;
        event.register(KEY);
        event.register(AMOUNT_KEY);
    }
}
