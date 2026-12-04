package gomacraft.utility.features.vanilla_server_join_map_read;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとの接続で、地図の通信({@code map_item_data})を素の 5 項目の形で読み書きする(#171)。
 *
 * <p>なぜ要るか: Moonlight Lib(確かめた版: 1.21.1-3.8.3-neoforge)は {@code ClientboundMapItemDataPacket} の
 * {@code STREAM_CODEC} を、素の 5 項目の後ろに自前の欄(印の一覧・地図のデータの差分・次元・中心)を足した codec に
 * 包み替える。相手が同じ Mod を積んだ NeoForge のサーバなら書く側も同じ形で合うが、素のサーバは素の 5 項目しか
 * 書かないので、クライアントは素の分を読み切った後の欄で buffer の終わりを越えて投げ、切断される。
 *
 * <p>形: 遊びの段の通信の一覧({@code GameProtocols})へ登録される codec(ほかの Mod が包んだ後のもの)を、振り分ける
 * codec で包む。遊びの段の buffer の接続の種類が NeoForge でない({@code ConnectionType#isOther})ときだけ、公開の部品で
 * 組み直した素の codec を使い、ほかは登録される codec のまま。ほかの Mod の名前・版は見ない(当てるのは素のクラスの
 * 登録の読みなので、Mod の版が変わっても当たり方は変わらない。包む Mod が無ければ、どちらの codec も同じ形)。
 * ほかの Mod が足した欄は、素のサーバは元々送らないので、素の形で読んで失う中身は無い。内蔵サーバ(LAN に開いたとき)が NeoForge でない相手へ書くときも素の形にする
 * (相手は足された欄を読めない)。
 *
 * <p>機能の有効({@code isOn})で分け、毎回問う。切った・FAILED のときは登録される codec のまま(これまでどおり)。
 * 判定は投げない(落ちたら登録される codec の側に倒し、1 回 WARN を出す)。素の形で読んだ最初の 1 回にも WARN を
 * 1 行出す(素のサーバでほかの Mod の地図の手当てが働かないことの印)。
 */
public final class VanillaMapPacketCodec {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    /** WARN を出した場面。上限を持つ。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static final int WARNED_MAX = 16;

    private VanillaMapPacketCodec() {
    }

    /**
     * 素の 5 項目の codec(Minecraft 1.21.1 の {@code ClientboundMapItemDataPacket.STREAM_CODEC} と同じ並び)。
     * 通信の一覧の組み立て({@code GameProtocols} の初期化)の中で包むときには要らないので、初めて読み書きするときに作る。
     */
    private static final class Holder {
        static final StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> VANILLA = StreamCodec.composite(
                MapId.STREAM_CODEC, ClientboundMapItemDataPacket::mapId,
                ByteBufCodecs.BYTE, ClientboundMapItemDataPacket::scale,
                ByteBufCodecs.BOOL, ClientboundMapItemDataPacket::locked,
                MapDecoration.STREAM_CODEC.apply(ByteBufCodecs.list()).apply(ByteBufCodecs::optional),
                ClientboundMapItemDataPacket::decorations,
                MapItemSavedData.MapPatch.STREAM_CODEC, ClientboundMapItemDataPacket::colorPatch,
                ClientboundMapItemDataPacket::new);
    }

    /** 素の 5 項目の codec。 */
    public static StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> vanilla() {
        return Holder.VANILLA;
    }

    /** 登録される codec を、振り分ける codec で包む(mixin が通信の一覧への登録で {@code STREAM_CODEC} を読む所で呼ぶ)。 */
    public static StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> wrap(
            StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> installed) {
        return dispatch(installed, VanillaMapPacketCodec::vanilla, VanillaMapPacketCodec::usesVanilla);
    }

    /**
     * 振り分ける codec。{@code usesVanilla} が真の buffer は {@code vanilla} の codec、ほかは {@code installed}。
     * 素の codec は、初めて読み書きするときに要るので、使うときに引く。
     */
    static <T> StreamCodec<RegistryFriendlyByteBuf, T> dispatch(StreamCodec<RegistryFriendlyByteBuf, T> installed,
            Supplier<StreamCodec<RegistryFriendlyByteBuf, T>> vanilla, Predicate<RegistryFriendlyByteBuf> usesVanilla) {
        return new StreamCodec<>() {
            @Override
            public T decode(RegistryFriendlyByteBuf buf) {
                return (usesVanilla.test(buf) ? vanilla.get() : installed).decode(buf);
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, T value) {
                (usesVanilla.test(buf) ? vanilla.get() : installed).encode(buf, value);
            }
        };
    }

    /** 素の形で読み書きするか(NeoForge でない接続の buffer で、機能が有効)。投げない。 */
    static boolean usesVanilla(RegistryFriendlyByteBuf buf) {
        return usesVanilla(buf, () -> Features.registry().isOn(VanillaServerJoinMapRead.ID));
    }

    /** {@link #usesVanilla(RegistryFriendlyByteBuf)} の本体。機能の有効は {@code isOn} で問う(試験が差し替える)。投げない。 */
    static boolean usesVanilla(RegistryFriendlyByteBuf buf, BooleanSupplier isOn) {
        try {
            if (!buf.getConnectionType().isOther() || !isOn.getAsBoolean()) {
                return false;
            }
            if (WARNED.size() < WARNED_MAX && WARNED.add("vanilla")) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinMapRead.ID + ": NeoForge でない相手との接続で、地図の通信を"
                        + "素の形で読み書きする(ほかの Mod が地図の通信に足した欄は使わない)");
            }
            return true;
        } catch (RuntimeException e) {
            // 判定が落ちたら、登録される codec のまま(これまでどおり)
            if (WARNED.size() < WARNED_MAX && WARNED.add("judge")) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinMapRead.ID + ": 地図の通信を素の形で読み書きするかの判定が落ちた", e);
            }
            return false;
        }
    }
}
