package gomacraft.utility.features.vanilla_server_join_map_read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.Test;

/**
 * NeoForge でないサーバから来た地図の通信を、素の 5 項目の形で読むこと(vanilla_server_join_map_read)。
 *
 * <p>残す理由: ここが黙って壊れると(振り分けの向きの取り違え、Minecraft の版を上げて素の並びが変わり組み直した
 * codec がずれるなど)、地図を持ったプレイヤーが NeoForge でないサーバへ入った直後に、通信の読み違いで切断され、
 * 何も赤くならない。
 *
 * <p>地図の通信のクラスは、初期化に組み込みの registry の準備(Bootstrap)が要り、試験の環境では初期化できない。
 * だから振り分けは数の codec と本物の判定({@code usesVanilla} の本体)で見て、素の並びは初期化せずに読める record の欄で見る。
 */
class VanillaMapPacketCodecTest {
    private static RegistryFriendlyByteBuf buffer(ConnectionType type) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, type);
    }

    @Test
    void otherConnectionReadsVanillaShape() {
        // ほかの Mod が足した形の真似: 素の欄の後ろに optional の欄を 1 つ読む・書く
        StreamCodec<RegistryFriendlyByteBuf, Integer> vanilla = ByteBufCodecs.VAR_INT.cast();
        StreamCodec<RegistryFriendlyByteBuf, Integer> extended = StreamCodec.composite(
                vanilla, v -> v,
                ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), v -> Optional.empty(),
                (v, extra) -> v);
        StreamCodec<RegistryFriendlyByteBuf, Integer> codec =
                VanillaMapPacketCodec.dispatch(extended, () -> vanilla,
                        buf -> VanillaMapPacketCodec.usesVanilla(buf, () -> true));

        // 素のサーバが書いた形(素の欄だけ)を、NeoForge でない接続では読み切れる
        RegistryFriendlyByteBuf fromVanilla = buffer(ConnectionType.OTHER);
        vanilla.encode(fromVanilla, 7);
        assertEquals(7, codec.decode(fromVanilla));
        assertEquals(0, fromVanilla.readableBytes());

        // NeoForge の接続は、包んだ側(足した欄を読む)のまま: 素の形だけでは足りずに投げる(これまでどおり)
        RegistryFriendlyByteBuf neoforge = buffer(ConnectionType.NEOFORGE);
        vanilla.encode(neoforge, 7);
        assertThrows(RuntimeException.class, () -> codec.decode(neoforge));

        // 機能を止めていれば、NeoForge でない接続でも包んだ側のまま(これまでどおり)
        assertFalse(VanillaMapPacketCodec.usesVanilla(buffer(ConnectionType.OTHER), () -> false));
    }

    @Test
    void vanillaPacketShapeIsTheRebuiltOne() throws ClassNotFoundException {
        // 組み直した codec の並び(VanillaMapPacketCodec.Holder)が前提にする、素の通信の欄。変わったら組み直しを見直す
        Class<?> packet = Class.forName("net.minecraft.network.protocol.game.ClientboundMapItemDataPacket", false,
                VanillaMapPacketCodecTest.class.getClassLoader());
        List<String> components = Arrays.stream(packet.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertEquals(List.of("mapId", "scale", "locked", "decorations", "colorPatch"), components);
    }
}
