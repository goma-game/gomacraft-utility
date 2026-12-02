package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.GomacraftUtility;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとの接続で、送らずに捨てる物を決める(理由は {@code VanillaServerJoin})。
 *
 * <p>判定は接続ごとに、NeoForge が接続に付けた種類({@link ChannelAttributes#getConnectionType})で行う。プロキシの中で
 * サーバを移ると、設定の段のやり直しごとに NeoForge が種類を付け直すので、NeoForge のサーバへ移った後はここで何も捨てない。
 */
public final class VanillaJoinOutbound {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final String VANILLA = "minecraft";
    /** 捨てた口・物を 1 度だけログに出す(同じものを毎 tick 送る Mod で、ログを埋めない)。上限を持つ。 */
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();
    private static final int LOGGED_MAX = 256;

    private VanillaJoinOutbound() {
    }

    /** 相手が NeoForge でない(と NeoForge が決めた)接続か。種類が付く前(取り決めの前)は false。 */
    public static boolean isOtherConnection(Connection connection) {
        return ChannelAttributes.getConnectionType(connection) == ConnectionType.OTHER;
    }

    /**
     * 送らずに捨てるか。NeoForge でない接続で、(1) 取り決めで開いていない口への Mod の通信(NeoForge は例外を投げて
     * 呼び手を落とす)、(2) クリエイティブの欄へ入れる Mod の物。
     */
    public static boolean shouldDrop(ClientCommonPacketListener listener, Connection connection, Packet<?> packet) {
        if (!isOtherConnection(connection)) {
            return false;
        }
        if (packet instanceof ServerboundCustomPayloadPacket custom) {
            try {
                // NeoForge と同じ判定を使う(組み込みの口・minecraft の口・開いている口は通す)
                NetworkRegistry.checkPacket(packet, listener);
                return false;
            } catch (UnsupportedOperationException e) {
                logOnce("payload:" + custom.payload().type().id(),
                        "NeoForge でないサーバへ、開いていない通信の口 {} を送らずに捨てる", custom.payload().type().id());
                return true;
            }
        }
        if (packet instanceof ServerboundSetCreativeModeSlotPacket creative && !isVanilla(creative.itemStack())) {
            ResourceLocation item = BuiltInRegistries.ITEM.getKey(creative.itemStack().getItem());
            logOnce("creative:" + item,
                    "NeoForge でないサーバへ、クリエイティブの欄の Mod の物 {} を送らない", item);
            return true;
        }
        return false;
    }

    /** バニラの item で、Mod の data component を持たないか(相手のバニラのサーバが番号を知っている物か)。 */
    static boolean isVanilla(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (!VANILLA.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) {
            return false;
        }
        for (Map.Entry<DataComponentType<?>, ?> entry : stack.getComponentsPatch().entrySet()) {
            ResourceLocation key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(entry.getKey());
            if (key == null || !VANILLA.equals(key.getNamespace())) {
                return false;
            }
        }
        return true;
    }

    /**
     * NeoForge の断りを通したときの 1 行(どの口を持たないまま入ったか)。あわせて、このあと NeoForge がサーバへまとめて
     * 名乗る optional の口の数を出す(サーバの側の「1 人が名乗れる口」の上限 —— Paper は既定 128 —— を越えるかを見るため)。
     */
    public static void logBypass(String what, Map<ResourceLocation, Component> reasons) {
        String sample = reasons.keySet().stream().limit(8).map(ResourceLocation::toString)
                .collect(Collectors.joining(", "));
        int announced = NetworkRegistry.getCommonPlayChannels(PacketFlow.CLIENTBOUND).size();
        LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバへ入る({} を持たないまま続ける。{} 件: {}{}。"
                        + "サーバへ名乗る optional の口: {} 本)",
                what, reasons.size(), sample, reasons.size() > 8 ? ", …" : "", announced);
    }

    /** NeoForge の確かめを飛ばしたときの 1 行(当たったかどうかは問わない —— 元の確かめは当たると切断まで済ませる)。 */
    public static void logBypass(String what) {
        LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバへ入る({} を飛ばす)", what);
    }

    private static void logOnce(String key, String message, Object arg) {
        if (LOGGED.size() < LOGGED_MAX && LOGGED.add(key)) {
            LOGGER.info("gomacraft_utility: vanilla_server_join: " + message, arg);
        }
    }
}
