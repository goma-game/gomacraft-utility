package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join_read_guard.VanillaServerJoinReadGuard;
import gomacraft.utility.features.vanilla_server_join_send_guard.VanillaServerJoinSendGuard;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとの接続で、Mod の通信の口(custom payload)を符号にできない・読めないときに、接続を切らずに
 * 捨てる(#169。送る側は機能 {@code vanilla_server_join_send_guard}、読む側は {@code vanilla_server_join_read_guard})。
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
 *   <li>送る側: {@code vanilla_server_join} が NeoForge の断りを通した接続(印の在る接続)の、サーバへ送る通信だけ。
 *       一度符号にできなかった口は接続に覚え、その接続では以後、符号にする前に捨てる(送り直しても直らない手元の
 *       Mod の不具合で、毎回の失敗の ERROR がログを埋め、失敗を数える Mod が接続を切ることもあるため)。</li>
 *   <li>読む側: サーバから来た通信(clientbound)で、遊びの段の buffer({@code RegistryFriendlyByteBuf})が NeoForge でない
 *       接続のものだけ。⚠ 口の名前では分けないので、{@code minecraft:}・{@code c:} などの組み込みの口(Mod の物でない
 *       payload)の読み失敗も捨てる。設定の段(configuration)は buffer が接続の種類を持たないので捨てない。
 *       クライアントの中の内蔵サーバ(LAN に開いたとき)が読む serverbound の通信は捨てない。</li>
 * </ul>
 * 口の名前は並べない(並べなかった口が検査の外に黙って残るため)。失敗は隠さない: 送る側は初めの 1 通で vanilla の
 * ERROR(stack 付き)と、口ごとに 1 回の WARN を出す。読む側は口ごとに 1 回 WARN を stack 付きで出す。捨てた口の Mod の
 * 働きは、そのサーバでは動かない(Mod のサーバの側の相手と話せないだけで、入っていることはできる)。
 *
 * <p>機能の有効({@code isOn})で分ける。切った・FAILED のときは捨てず、これまでどおり切断になる(本体の
 * {@code vanilla_server_join} の絞りと違い、切っても Mod の呼び手が落ちるわけではない)。判定は例外を投げない
 * (落ちたら捨てない側 —— vanilla の扱い —— に倒す)。
 */
public final class VanillaJoinPayloadFailures {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    /** WARN を出した口(送る・読むの別を付ける)。上限を持つ。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static final int WARNED_MAX = 256;
    /**
     * この接続で符号にできなかった口。接続(channel)が切れれば消える(プロキシの中でサーバを移っても、同じ接続の間は残す)。
     * ただし使う(送る前に捨てる)のは、接続の種類が NeoForge でない間だけ。NeoForge のサーバへ移った後は、今までどおり切断で見せる。
     */
    private static final AttributeKey<Set<ResourceLocation>> FAILED_ENCODE =
            AttributeKey.valueOf("gomacraft_utility:vanilla_server_join_failed_encode");

    private VanillaJoinPayloadFailures() {
    }

    /**
     * 送る前に捨てるか(この接続で、符号にできなかったことの在る口への送信)。{@code Connection} が送る直前に問う。
     * 投げない。
     */
    public static boolean dropsBeforeEncode(Channel channel, Packet<?> packet) {
        try {
            if (!(packet instanceof ServerboundCustomPayloadPacket custom) || channel == null
                    || !Features.registry().isOn(VanillaServerJoinSendGuard.ID)
                    || !VanillaJoinOutbound.isMarked(channel)
                    // 印と失敗の記録は接続が続く間は残る。プロキシの中で NeoForge のサーバへ移った後は捨てない
                    // (NeoForge のサーバとの接続は、今までどおり切断で見せる —— skipsFailedEncode と同じ条件)
                    || channel.attr(ChannelAttributes.CONNECTION_TYPE).get() != ConnectionType.OTHER) {
                return false;
            }
            Set<ResourceLocation> failed = channel.attr(FAILED_ENCODE).get();
            return failed != null && failed.contains(custom.payload().type().id());
        } catch (RuntimeException e) {
            // 判定が落ちたら捨てない(送って、符号にできなければ vanilla の扱いへ)
            if (WARNED.size() < WARNED_MAX && WARNED.add("judge:drop")) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinSendGuard.ID + ": 送る前に捨てるかの判定が落ちた", e);
            }
            return false;
        }
    }

    /**
     * 符号にできなかった packet を、切断せずに捨ててよいか({@code PacketEncoder} が {@code isSkippable} を問う所で呼ぶ。
     * 失敗したときにだけ呼ばれる)。true なら vanilla が {@code SkipPacketException} を投げ、{@code Connection} は切らずに捨てる。
     */
    public static boolean skipsFailedEncode(Channel channel, Packet<?> packet) {
        try {
            if (!(packet instanceof ServerboundCustomPayloadPacket custom) || channel == null
                    || !Features.registry().isOn(VanillaServerJoinSendGuard.ID)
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
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinSendGuard.ID + ": NeoForge でないサーバへ送る通信の口 {} を"
                        + "符号にできなかった。切断せずに捨て、この接続ではこの口へ以後は送らない(上の ERROR が原因)", id);
            }
            return true;
        } catch (RuntimeException e) {
            // 判定が落ちたら、vanilla の扱い(切断)のまま
            if (WARNED.size() < WARNED_MAX && WARNED.add("judge:encode")) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinSendGuard.ID + ": 符号にできなかった通信を捨てるかの判定が落ちた", e);
            }
            return false;
        }
    }

    /** 読めなかった custom payload を捨ててよいか(サーバから来た、遊びの段の、NeoForge でない接続の buffer だけ)。投げない。 */
    public static boolean toleratesFailedDecode(PacketFlow flow, Object buffer) {
        try {
            return flow == PacketFlow.CLIENTBOUND
                    && buffer instanceof RegistryFriendlyByteBuf registry
                    && registry.getConnectionType().isOther()
                    && Features.registry().isOn(VanillaServerJoinReadGuard.ID);
        } catch (RuntimeException e) {
            // 判定が落ちたら捨てない(vanilla の扱いのまま)
            if (WARNED.size() < WARNED_MAX && WARNED.add("judge:decode")) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinReadGuard.ID + ": 読めなかった通信を捨てるかの判定が落ちた", e);
            }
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
            LOGGER.warn("gomacraft_utility: " + VanillaServerJoinReadGuard.ID + ": NeoForge でないサーバから来た通信の口 {} を"
                    + "読めなかった。切断せずに捨てる(この口は以後は出さない)", id, cause);
        }
        return new DiscardedPayload(id);
    }
}
