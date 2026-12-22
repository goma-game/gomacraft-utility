package gomacraft.utility.location;

import gomacraft.utility.GomacraftUtility;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 地図の場所(サーバ → クライアント。入ったときに 1 回)。⚠ 受ける側は {@link MapLinks#of} を通してから使う。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した(名前の型だけ 26.x の {@code Identifier} に替えた)。channel の名前と
 * 中身の形は forge 版と同じ。
 */
public record MapLinksPayload(String base, Map<String, String> maps) implements CustomPacketPayload {
    public static final Type<MapLinksPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "map_links"));
    public static final StreamCodec<ByteBuf, MapLinksPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MapLinks.MAX_BASE), MapLinksPayload::base,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.stringUtf8(MapLinks.MAX_NAME),
                    ByteBufCodecs.stringUtf8(MapLinks.MAX_NAME), MapLinks.MAX_MAPS), MapLinksPayload::maps,
            MapLinksPayload::new);

    @Override
    public Type<MapLinksPayload> type() {
        return TYPE;
    }
}
