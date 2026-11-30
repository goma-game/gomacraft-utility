package gomacraft.utility.emiqio.net;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.netlist.NetworkListChannel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * QIO の画面を閉じているときの、携帯の QIO の在庫数の問い合わせ(画面 → サーバ)と答え(サーバ → 画面)(#121)。形は
 * Refined Storage の側({@code emirs.net.RsStockPayloads})と同じで、channel だけを分ける。品の鍵は品と成分だけ(QIO は品
 * だけを持つ)で、網の一覧の鍵({@link NetworkListChannel.ItemKey})を使い回す。QIO には自動クラフトが無いので、答えに
 * 「クラフト可」は無い。
 */
public final class QioStockPayloads {
    /** 1 回の問い合わせの品の上限(Refined Storage の側と同じ)。 */
    public static final int MAX_KEYS = 256;

    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM_ID = ByteBufCodecs.registry(Registries.ITEM);

    private QioStockPayloads() {
    }

    /** 品の鍵。 */
    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkListChannel.ItemKey> KEY = StreamCodec.composite(
            ITEM_ID, NetworkListChannel.ItemKey::item,
            DataComponentPatch.STREAM_CODEC, NetworkListChannel.ItemKey::components,
            NetworkListChannel.ItemKey::new);

    private static final StreamCodec<RegistryFriendlyByteBuf, List<NetworkListChannel.ItemKey>> KEYS =
            KEY.apply(ByteBufCodecs.list(MAX_KEYS));

    /** 画面 → サーバ: この品の在庫数を知りたい。 */
    public record Query(List<NetworkListChannel.ItemKey> keys) implements CustomPacketPayload {
        public static final Type<Query> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "qio_stock_query"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Query> CODEC = KEYS.map(Query::new, Query::keys);

        @Override
        public Type<Query> type() {
            return TYPE;
        }
    }

    /** 1 品の答え。 */
    public record Entry(NetworkListChannel.ItemKey key, long stored) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                KEY, Entry::key,
                ByteBufCodecs.VAR_LONG, Entry::stored,
                Entry::new);
    }

    /**
     * サーバ → 画面: 答え。{@code reachable} が偽なら、届く QIO が無い(携帯の QIO を持ち物か Curios の欄に持っていない・周波数が
     * 無い・使えない)ので、画面は数を消す。
     */
    public record Reply(boolean reachable, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Reply> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "qio_stock_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Reply::reachable,
                Entry.CODEC.apply(ByteBufCodecs.list(MAX_KEYS)), Reply::entries,
                Reply::new);

        public static Reply unreachable() {
            return new Reply(false, new ArrayList<>());
        }

        @Override
        public Type<Reply> type() {
            return TYPE;
        }
    }
}
