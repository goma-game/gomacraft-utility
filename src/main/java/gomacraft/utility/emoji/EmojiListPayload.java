package gomacraft.utility.emoji;

import gomacraft.utility.GomacraftUtility;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 絵文字の一覧(サーバ → クライアント。入ったときに 1 回)。中身は {@link EmojiTable} の文 1 つで、サーバは解釈せずに渡し、
 * 形はクライアントが確かめる。
 *
 * <p>⚠ fabric 版と Paper 版のサーバが同じ並びで送る。並び・口の名前・上限を変えるなら同時に直す(ずれると、入った
 * クライアントが切断される)。NeoForge 版のサーバは送らない(絵文字はデータパックのレシピで渡している)。
 */
public record EmojiListPayload(String json) implements CustomPacketPayload {
    public static final Type<EmojiListPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "emoji_list"));
    public static final StreamCodec<ByteBuf, EmojiListPayload> CODEC =
            ByteBufCodecs.stringUtf8(EmojiTable.MAX_TEXT).map(EmojiListPayload::new, EmojiListPayload::json);

    @Override
    public Type<EmojiListPayload> type() {
        return TYPE;
    }
}
