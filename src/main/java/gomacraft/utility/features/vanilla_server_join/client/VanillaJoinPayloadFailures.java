package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.GomacraftUtility;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとの接続で、Mod の通信の口(custom payload)を符号にできない・読めないときに、接続を切らずに
 * その 1 通だけを捨てる(#169。理由は {@code VanillaServerJoin})。
 *
 * <p>なぜ起きるか: Fabric の Mod を NeoForge で動かす層(Forgified Fabric API)は、Fabric の受け口を登録すると、NeoForge の
 * 登録に仮の codec(符号にするときも読むときも投げる)を置き、本物の codec への差し替えを {@code NetworkRegistry#getCodec}
 * の戻り値の書き換えで持つ。その書き換えが当て先の return を取り違えると(NeoForge の版で return の数がずれると)、
 * 仮の codec のまま使われる。相手が NeoForge のサーバなら、その口は開かないので送られない。相手が NeoForge でない
 * サーバで、同じ口を名乗る Mod(Servux など)を載せていると、口が開いて送ろうとし、符号にできずに切断される。
 *
 * <p>捨てる範囲(どれも満たすときだけ。ほかはこれまでどおり vanilla の扱いで切断する):
 * <ul>
 *   <li>custom payload の通信だけ。vanilla の通信の失敗は捨てない(手元とサーバの食い違いの印で、捨てると黙って壊れる)。</li>
 *   <li>相手が NeoForge でない接続だけ。NeoForge のサーバとの接続では、通信の口の取り決めが済んでいるので、失敗は Mod の
 *       不具合として今までどおり切断で見せる。</li>
 *   <li>送る側は、この機能が NeoForge の断りを通した接続(印の在る接続)だけ。</li>
 * </ul>
 * 口の名前は並べない(並べなかった口が検査の外に黙って残るため)。失敗は隠さない: 送る側は初めの 1 通で vanilla の
 * ERROR(stack 付き)と、口ごとに 1 回の WARN を出し、その接続ではその口へ以後は送らない(符号にする前に捨てる。同じ失敗を
 * 繰り返して ERROR がログを埋めないため)。読む側は口ごとに 1 回 WARN を stack 付きで出す。捨てた口の Mod の働きは、
 * そのサーバでは動かない(Mod のサーバの側の相手と話せないだけで、入っていることはできる)。
 *
 * <p>⚠ 送る側の絞り({@link VanillaJoinOutbound})と同じく、機能の有効({@code isOn})と {@code Features.guard} では
 * 分けない(入った後に機能を切った・FAILED になったときに切断へ戻すと、Mod が送るたびに切れる)。判定は例外を投げない。
 */
public final class VanillaJoinPayloadFailures {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    /** WARN を出した口(送る・読むの別を付ける)。上限を持つ。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static final int WARNED_MAX = 256;

    /**
     * この接続で符号にできなかった口。以後の送信は符号にする前に捨てる({@link VanillaJoinOutbound} の送る前の絞り)。
     * 符号にできないのは手元の Mod の側の不具合で、送り直しても直らない。毎 tick 送る Mod で、vanilla の ERROR(stack 付き)
     * がログを埋めないため。接続(channel)が切れれば消える(プロキシの中でサーバを移っても、同じ接続の間は残す)。
     */
    private static final AttributeKey<Set<ResourceLocation>> FAILED_ENCODE =
            AttributeKey.valueOf("gomacraft_utility:vanilla_server_join_failed_encode");

    private VanillaJoinPayloadFailures() {
    }

    /** この接続で、符号にできなかったことの在る口か。投げない。 */
    public static boolean hasFailedEncode(Channel channel, ResourceLocation id) {
        try {
            Set<ResourceLocation> failed = channel == null ? null : channel.attr(FAILED_ENCODE).get();
            return failed != null && failed.contains(id);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 符号にできなかった packet を、切断せずに捨ててよいか({@code PacketEncoder} が {@code isSkippable} を問う所で呼ぶ。
     * 失敗したときにだけ呼ばれる)。true なら vanilla が {@code SkipPacketException} を投げ、{@code Connection} は切らずに捨てる。
     */
    public static boolean skipsFailedEncode(Channel channel, Packet<?> packet) {
        try {
            if (!(packet instanceof ServerboundCustomPayloadPacket custom)
                    || !VanillaJoinOutbound.isMarked(channel)
                    || channel.attr(ChannelAttributes.CONNECTION_TYPE).get() != ConnectionType.OTHER) {
                return false;
            }
            ResourceLocation id = custom.payload().type().id();
            Set<ResourceLocation> failed = channel.attr(FAILED_ENCODE).get();
            if (failed == null) {
                channel.attr(FAILED_ENCODE).setIfAbsent(ConcurrentHashMap.newKeySet());
                failed = channel.attr(FAILED_ENCODE).get();
            }
            failed.add(id);
            if (WARNED.size() < WARNED_MAX && WARNED.add("encode:" + id)) {
                LOGGER.warn("gomacraft_utility: vanilla_server_join: NeoForge でないサーバへ送る通信の口 {} を符号にできなかった。"
                        + "切断せずに捨て、この接続ではこの口へ以後は送らない(上の ERROR が原因)", id);
            }
            return true;
        } catch (RuntimeException e) {
            // 判定が落ちたら、vanilla の扱い(切断)のまま
            LOGGER.warn("gomacraft_utility: vanilla_server_join: 符号にできなかった通信を捨てるかの判定が落ちた", e);
            return false;
        }
    }

    /** 読めなかった custom payload を捨ててよいか(遊びの段の、相手が NeoForge でない接続の buffer だけ)。投げない。 */
    public static boolean toleratesFailedDecode(FriendlyByteBuf buf) {
        try {
            return buf instanceof RegistryFriendlyByteBuf registry && registry.getConnectionType().isOther();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * 読めなかった custom payload の残りを読み飛ばし、捨てた payload にする(vanilla が知らない口に使う形と同じ。受けた側は
     * 何もしない)。custom payload は通信の最後の欄なので、残りは全部この payload のもの。
     */
    public static DiscardedPayload discardFailedDecode(FriendlyByteBuf buf, ResourceLocation id, RuntimeException cause) {
        buf.skipBytes(buf.readableBytes());
        if (WARNED.size() < WARNED_MAX && WARNED.add("decode:" + id)) {
            LOGGER.warn("gomacraft_utility: vanilla_server_join: NeoForge でないサーバから来た通信の口 {} を読めなかった。"
                    + "切断せずに捨てる(この口は以後は出さない)", id, cause);
        }
        return new DiscardedPayload(id);
    }
}
