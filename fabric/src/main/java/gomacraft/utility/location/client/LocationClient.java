package gomacraft.utility.location.client;

import com.mojang.blaze3d.platform.InputConstants;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.location.LocationFeatures;
import gomacraft.utility.location.LocationText;
import gomacraft.utility.location.MapLinks;
import gomacraft.utility.location.MapLinksPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

/**
 * クライアントの側: 送る発言に座標の値と地図のリンクを足す(署名の前なので、署名は足した後の文に付く)。キーは、今いる
 * 場所の文を入れたチャットの入力欄を開くだけで、送るのは本人が Enter を押したとき。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した。違うのは口だけ(発言の差し替え・キー・tick・通信は Fabric API。
 * キーのまとまりは 26.x の {@code KeyMapping.Category})。
 */
public final class LocationClient {
    /** 今いる場所を共有する(既定は割り当てなし)。 */
    private static final KeyMapping KEY = new KeyMapping("key.gomacraft_utility.share_location",
            InputConstants.UNKNOWN.getValue(),
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "main")));

    /** つないだサーバの地図と、それを渡した接続(主スレッドだけが触る)。⚠ 接続が違えば使わない(前のサーバの地図)。 */
    private static MapLinks links = MapLinks.NONE;
    private static ClientPacketListener owner;

    private LocationClient() {
    }

    public static void init() {
        KeyMappingHelper.registerKeyMapping(KEY);
        ClientPlayNetworking.registerGlobalReceiver(MapLinksPayload.TYPE, (payload, context) -> Features.registry()
                .guardLoaded(LocationFeatures.SHARE, () -> onLinks(payload)));
        ClientSendMessageEvents.MODIFY_CHAT.register(message -> Features.guard(LocationFeatures.SHARE,
                () -> LocationText.append(message, links(), dimension()), message));
        ClientTickEvents.END_CLIENT_TICK.register(
                mc -> Features.guard(LocationFeatures.SHARE, LocationClient::tick));
        // 止めている間に押した分は、動かし直しても開かない
        Features.registry().onActiveChange(LocationFeatures.SHARE, active -> pressed());
    }

    /** 地図の場所を受けた(止めている間も覚える —— 渡されるのは入ったときの 1 回だけ)。 */
    private static void onLinks(MapLinksPayload payload) {
        owner = Minecraft.getInstance().getConnection();
        try {
            links = MapLinks.of(payload.base(), payload.maps());
        } catch (IllegalArgumentException e) {
            links = MapLinks.NONE;
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: サーバの渡した地図の場所を使わない: {}", e.getMessage());
        }
    }

    private static MapLinks links() {
        return owner != null && owner == Minecraft.getInstance().getConnection() ? links : MapLinks.NONE;
    }

    /** 今いる次元(ワールドの外なら null)。 */
    private static String dimension() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : mc.level.dimension().identifier().toString();
    }

    private static boolean pressed() {
        boolean pressed = false;
        while (KEY.consumeClick()) {
            pressed = true;
        }
        return pressed;
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (owner != null && owner != mc.getConnection()) {
            // 替わった接続の地図は使わない。覚えも捨てる
            owner = null;
            links = MapLinks.NONE;
        }
        if (!pressed() || mc.player == null || mc.level == null || mc.gui.screen() != null) {
            return;
        }
        BlockPos pos = mc.player.blockPosition();
        String dimension = dimension();
        mc.gui.setScreen(new ChatScreen(LocationText.here(
                pos.getX(), pos.getY(), pos.getZ(), dimension, label(dimension), links()), false));
    }

    /** 次元の短い名前(バニラの 3 つ)。ほかの次元は id のまま。 */
    private static String label(String dimension) {
        return switch (dimension) {
            case "minecraft:overworld" -> name("overworld", "Overworld");
            case "minecraft:the_nether" -> name("the_nether", "Nether");
            case "minecraft:the_end" -> name("the_end", "End");
            default -> dimension;
        };
    }

    private static String name(String key, String fallback) {
        return Component.translatableWithFallback("gomacraft_utility.location." + key, fallback).getString();
    }
}
