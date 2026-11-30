package gomacraft.utility.emirft.net;

import gomacraft.utility.GomacraftUtility;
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
import net.minecraft.world.item.ItemStack;

/**
 * RFTools Storage のストレージ スキャナーの在庫数の問い合わせ(画面 → サーバ)と答え(サーバ → 画面)。形は Refined Storage の
 * 側({@code emirs.net.RsStockPayloads})と同じで、channel だけを分ける。
 *
 * <p>品の鍵は品と付加のデータ(スキャナーが取り出すときの比べ方 {@code ItemStack#isSameItemSameComponents} と同じ粒)。
 * 液体は問わない(スキャナーは品の倉庫だけを数える)。どのスキャナーかは送らない(サーバがその人の今の画面から決める)。
 */
public final class RftStockPayloads {
    /** 1 回の問い合わせの品の上限。 */
    public static final int MAX_KEYS = 256;

    private RftStockPayloads() {
    }

    /** 品の鍵(品と付加のデータ。record なので、表の鍵に使える)。 */
    public record Key(Item item, DataComponentPatch components) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Key> CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.ITEM), Key::item,
                DataComponentPatch.STREAM_CODEC, Key::components,
                Key::new);

        /** 品の鍵(空の品は null)。 */
        public static Key of(ItemStack stack) {
            return stack == null || stack.isEmpty() ? null : new Key(stack.getItem(), stack.getComponentsPatch());
        }

        /** 1 個の品に戻す(取り出しの通信に載せる)。 */
        public ItemStack toStack() {
            ItemStack stack = new ItemStack(item);
            stack.applyComponents(components);
            return stack;
        }
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Key>> KEYS = Key.CODEC.apply(ByteBufCodecs.list(MAX_KEYS));

    /** 画面 → サーバ: この品の在庫数とクラフト可を知りたい。 */
    public record Query(List<Key> keys) implements CustomPacketPayload {
        public static final Type<Query> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "rft_stock_query"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Query> CODEC = KEYS.map(Query::new, Query::keys);

        @Override
        public Type<Query> type() {
            return TYPE;
        }
    }

    /** 1 品の答え。 */
    public record Entry(Key key, long stored, boolean craftable) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                Key.CODEC, Entry::key,
                ByteBufCodecs.VAR_LONG, Entry::stored,
                ByteBufCodecs.BOOL, Entry::craftable,
                Entry::new);
    }

    /**
     * サーバ → 画面: 答え。{@code reachable} が偽なら、数えるスキャナーが無い(スキャナーの画面を開いておらず、スキャナーを
     * 登録したタブレットも持っていない・スキャナーのチャンクが読み込まれていない)ので、画面は数を消す。
     */
    public record Reply(boolean reachable, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Reply> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "rft_stock_reply"));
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
