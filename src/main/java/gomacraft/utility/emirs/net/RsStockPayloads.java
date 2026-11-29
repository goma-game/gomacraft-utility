package gomacraft.utility.emirs.net;

import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import gomacraft.utility.GomacraftUtility;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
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
import net.minecraft.world.level.material.Fluid;

/**
 * 格子の端末を閉じているときの Refined Storage の在庫数の問い合わせ(画面 → サーバ)と答え(サーバ → 画面)。形は AE2 の側
 * ({@code emiae.net.StockPayloads})と同じで、channel だけを分ける。
 *
 * <p>品の鍵は、この Mod が自分で書く(品か液体の 2 種だけ。種類の印 + レジストリの番号 + 成分)。Refined Storage の
 * アドオンの鍵(化学物質など)は問わない(EMI の一覧の品と液体だけを鍵にする)。
 */
public final class RsStockPayloads {
    /** 1 回の問い合わせの品の上限。 */
    public static final int MAX_KEYS = 256;

    private static final byte ITEM = 0;
    private static final byte FLUID = 1;
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM_ID = ByteBufCodecs.registry(Registries.ITEM);
    private static final StreamCodec<RegistryFriendlyByteBuf, Fluid> FLUID_ID = ByteBufCodecs.registry(Registries.FLUID);

    private RsStockPayloads() {
    }

    /** 品の鍵。⚠ 知らない種類の印を読んだら payload ごと拒む(ずれた中身を数として使わない)。 */
    public static final StreamCodec<RegistryFriendlyByteBuf, PlatformResourceKey> KEY = StreamCodec.of(
            (buf, key) -> {
                if (key instanceof ItemResource item) {
                    buf.writeByte(ITEM);
                    ITEM_ID.encode(buf, item.item());
                    DataComponentPatch.STREAM_CODEC.encode(buf, item.components());
                } else if (key instanceof FluidResource fluid) {
                    buf.writeByte(FLUID);
                    FLUID_ID.encode(buf, fluid.fluid());
                    DataComponentPatch.STREAM_CODEC.encode(buf, fluid.components());
                } else {
                    throw new EncoderException("gomacraft_utility: 品と液体のほかの Refined Storage の鍵は送らない");
                }
            },
            buf -> {
                byte type = buf.readByte();
                return switch (type) {
                    case ITEM -> new ItemResource(ITEM_ID.decode(buf), DataComponentPatch.STREAM_CODEC.decode(buf));
                    case FLUID -> new FluidResource(FLUID_ID.decode(buf), DataComponentPatch.STREAM_CODEC.decode(buf));
                    default -> throw new DecoderException("gomacraft_utility: 知らない種類の Refined Storage の鍵: " + type);
                };
            });

    private static final StreamCodec<RegistryFriendlyByteBuf, List<PlatformResourceKey>> KEYS =
            KEY.apply(ByteBufCodecs.list(MAX_KEYS));

    /** 画面 → サーバ: この品の在庫数とクラフト可を知りたい。 */
    public record Query(List<PlatformResourceKey> keys) implements CustomPacketPayload {
        public static final Type<Query> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "rs_stock_query"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Query> CODEC = KEYS.map(Query::new, Query::keys);

        @Override
        public Type<Query> type() {
            return TYPE;
        }
    }

    /** 1 品の答え。 */
    public record Entry(PlatformResourceKey key, long stored, boolean craftable) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                KEY, Entry::key,
                ByteBufCodecs.VAR_LONG, Entry::stored,
                ByteBufCodecs.BOOL, Entry::craftable,
                Entry::new);
    }

    /**
     * サーバ → 画面: 答え。{@code reachable} が偽なら、届くネットワークが無い(ワイヤレスの格子を持っていない・範囲の外・
     * 電力切れ・権限が無い)ので、画面は数を消す。
     */
    public record Reply(boolean reachable, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Reply> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "rs_stock_reply"));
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
