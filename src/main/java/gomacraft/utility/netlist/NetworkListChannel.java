package gomacraft.utility.netlist;

import gomacraft.utility.GomacraftUtility;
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
 * 端末を開いていないときの「作れるもの」(#93)のための、ネットワークの在庫の一覧の通信(仕組みごとに channel を分ける:
 * AE2 と Refined Storage。形は同じ)。品は、仕組みに依らない形(品の番号 + 成分)で送る(画面が網どうしの数を品ごとに
 * 比べるため)。
 *
 * <ul>
 *   <li>{@link Query}(画面 → サーバ): 一覧を求める。今持っている網とその印を添える。</li>
 *   <li>{@link Part}(サーバ → 画面): 中身の変わった区画の一覧の一部({@link ListParts} で分ける)。</li>
 *   <li>{@link Done}(サーバ → 画面): 締め。今つながる網と、その区画ごとの印(空なら、つながる網が無い)。</li>
 * </ul>
 *
 * <p>⚠ payload は全部 optional で登録し、送る前に相手の channel を確かめる(この Mod の無い相手もいる)。
 */
public final class NetworkListChannel {
    /**
     * 1 品: 品・成分・数({@link NetworkLists#CAP} で頭打ち)。送るのはこの 3 つだけ。
     *
     * @param itemId  品の番号(サーバの側だけ。区画を決める。読んだ側では 0)
     * @param keyHash 品と成分の印(サーバの側だけ。仕組みの鍵が控えている値を使う。読んだ側では 0)
     */
    public record Entry(Item item, DataComponentPatch components, int amount, int itemId, int keyHash) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.ITEM), Entry::item,
                DataComponentPatch.STREAM_CODEC, Entry::components,
                ByteBufCodecs.VAR_INT, Entry::amount,
                (item, components, amount) -> new Entry(item, components, amount, 0, 0));

        /** サーバの側で作る(主の糸で。品の番号はここで 1 回だけ引く)。数は頭打ちにする。 */
        public static Entry of(Item item, DataComponentPatch components, long amount, int keyHash) {
            return new Entry(item, components, (int) Math.min(amount, NetworkLists.CAP),
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(item), keyHash);
        }
    }

    /** 画面の側の品の鍵(品と成分。数は持たない)。 */
    public record ItemKey(Item item, DataComponentPatch components) {
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, NetworkListState.Held> HELD = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NetworkListState.Held::network,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(ListParts.SECTIONS)), NetworkListState.Held::sections,
            NetworkListState.Held::new);
    /** 網の数の上限の 2 倍まで読む(越えた分は {@link NetworkListState} が捨てる)。 */
    private static final StreamCodec<RegistryFriendlyByteBuf, List<NetworkListState.Held>> HELD_LIST =
            HELD.apply(ByteBufCodecs.list(NetworkListState.MAX_NETWORKS * 2));

    public record Query(Type<Query> type, List<NetworkListState.Held> held) implements CustomPacketPayload {
    }

    public record Part(Type<Part> type, int network, int section, long hash, boolean first, List<Entry> entries)
            implements CustomPacketPayload {
    }

    public record Done(Type<Done> type, List<NetworkListState.Held> networks) implements CustomPacketPayload {
    }

    public final CustomPacketPayload.Type<Query> query;
    public final CustomPacketPayload.Type<Part> part;
    public final CustomPacketPayload.Type<Done> done;
    public final StreamCodec<RegistryFriendlyByteBuf, Query> queryCodec;
    public final StreamCodec<RegistryFriendlyByteBuf, Part> partCodec;
    public final StreamCodec<RegistryFriendlyByteBuf, Done> doneCodec;

    /** @param prefix channel の名前の頭(例 {@code ae}) */
    public NetworkListChannel(String prefix) {
        query = new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, prefix + "_network_list_query"));
        part = new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, prefix + "_network_list_part"));
        done = new CustomPacketPayload.Type<>(
                ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, prefix + "_network_list_done"));
        queryCodec = HELD_LIST.map(held -> new Query(query, held), Query::held);
        partCodec = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Part::network,
                ByteBufCodecs.VAR_INT, Part::section,
                ByteBufCodecs.VAR_LONG, Part::hash,
                ByteBufCodecs.BOOL, Part::first,
                Entry.CODEC.apply(ByteBufCodecs.list(ListParts.MAX_PART_ENTRIES)), Part::entries,
                (network, section, hash, first, entries) -> new Part(part, network, section, hash, first, entries));
        doneCodec = HELD_LIST.map(networks -> new Done(done, networks), Done::networks);
    }
}
